package com.lostf1sh.pixelplayeross.data.download

import android.content.Context
import androidx.core.content.edit
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber

/** Files yt-dlp left in the work directory. */
internal class FetchedAudio(val audio: File, val thumbnail: File?, val info: JSONObject)

/**
 * Runs the bundled yt-dlp, which brings its own Python, FFmpeg and JavaScript engine.
 *
 * Sites change often enough that a yt-dlp older than a few months stops working, so it updates
 * itself from its own GitHub releases: at most once a day, and again when a download fails.
 */
@Singleton
internal class YtDlpEngine @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    /** One download at a time: several Pythons and FFmpegs side by side are a lot to ask of a phone. */
    private val mutex = Mutex()

    /**
     * Held by questions, which are short and don't wait for a download. An update holds this one and
     * [mutex], as it replaces the program file that a running copy still loads modules from.
     */
    private val queryMutex = Mutex()
    private val state by lazy { context.getSharedPreferences("yt_dlp_engine", Context.MODE_PRIVATE) }

    suspend fun fetchAudio(
        link: SharedLink,
        preset: LinkAudioPreset,
        workDir: File,
        onProgress: (percent: Int) -> Unit
    ): FetchedAudio = mutex.withLock {
        withContext(Dispatchers.IO) {
            YoutubeDL.init(context)
            FFmpeg.init(context)
            queryMutex.withLock { updateIfOlderThan(UPDATE_INTERVAL_MS) }

            try {
                run(link, preset, workDir, onProgress)
            } catch (error: YoutubeDLException) {
                if (!queryMutex.withLock { updateIfOlderThan(RETRY_UPDATE_INTERVAL_MS) }) throw error
                Timber.tag(TAG).i(error, "Retrying with the updated yt-dlp")
                run(link, preset, workDir, onProgress)
            }
        }
    }

    /** Asks yt-dlp about [target] without downloading it, and returns what it prints. */
    suspend fun query(target: String, options: List<Pair<String, String?>>): String = queryMutex.withLock {
        withContext(Dispatchers.IO) {
            YoutubeDL.init(context)
            // Not worth waiting for: a download that is running has seen to it already.
            if (mutex.tryLock()) {
                try {
                    updateIfOlderThan(UPDATE_INTERVAL_MS)
                } finally {
                    mutex.unlock()
                }
            }
            val request = YoutubeDLRequest(target)
            options.forEach { (name, value) ->
                if (value == null) request.addOption(name) else request.addOption(name, value)
            }
            execute(request, processId = "query-${UUID.randomUUID()}") {}
        }
    }

    private suspend fun execute(
        request: YoutubeDLRequest,
        processId: String,
        onProgress: (percent: Int) -> Unit
    ): String = try {
        // Cancelling interrupts the wait, and the process is then stopped below.
        runInterruptible {
            YoutubeDL.execute(request, processId) { percent, _, _ ->
                percent.toInt().takeIf { it in 0..100 }?.let(onProgress)
            }.out
        }
    } catch (cancelled: CancellationException) {
        YoutubeDL.destroyProcessById(processId)
        throw cancelled
    } catch (stopped: YoutubeDL.CanceledException) {
        throw CancellationException("yt-dlp was stopped", stopped)
    }

    private suspend fun run(
        link: SharedLink,
        preset: LinkAudioPreset,
        workDir: File,
        onProgress: (percent: Int) -> Unit
    ): FetchedAudio {
        workDir.deleteRecursively()
        if (!workDir.mkdirs()) throw IOException("Could not create $workDir")

        val request = YoutubeDLRequest(link.url)
        YtDlpArguments.build(preset, workDir).forEach { (name, value) ->
            if (value == null) request.addOption(name) else request.addOption(name, value)
        }

        execute(request, processId = workDir.name, onProgress)

        val files = workDir.listFiles().orEmpty()
        val audio = files.firstOrNull { it.extension == preset.format.extension && it.length() > 0L }
            ?: throw IOException("yt-dlp produced no audio file")
        val info = files.firstOrNull { it.name.endsWith(".info.json") }
            ?.let { runCatching { JSONObject(it.readText()) }.getOrNull() }
            ?: JSONObject()
        val thumbnail = files.firstOrNull { it.extension.lowercase() in THUMBNAIL_EXTENSIONS }
        return FetchedAudio(audio, thumbnail, info)
    }

    /**
     * Runs the bundled FFmpeg with [arguments], output file last.
     *
     * @param onPosition how far into the output it has got, in milliseconds.
     */
    suspend fun runFfmpeg(arguments: List<String>, onPosition: (Long) -> Unit) = withContext(Dispatchers.IO) {
        YoutubeDL.init(context)
        FFmpeg.init(context)
        val packages = File(context.noBackupFilesDir, "${YoutubeDL.baseName}/packages")
        val process = ProcessBuilder(
            listOf(File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so").path) +
                listOf("-nostdin", "-hide_banner", "-loglevel", "error", "-progress", "pipe:1", "-y") +
                arguments
        ).redirectErrorStream(true).apply {
            // FFmpeg's own libraries, and the ones it shares with Python.
            environment()["LD_LIBRARY_PATH"] = "$packages/python/usr/lib:$packages/ffmpeg/usr/lib"
            environment()["TMPDIR"] = context.cacheDir.path
        }.start()

        val log = StringBuilder()
        try {
            runInterruptible {
                process.inputStream.bufferedReader().forEachLine { line ->
                    when {
                        line.startsWith("out_time_us=") ->
                            line.substringAfter('=').toLongOrNull()?.let { onPosition(it / 1000) }
                        '=' !in line -> log.appendLine(line)
                    }
                }
                if (process.waitFor() != 0) throw IOException("FFmpeg failed: $log")
            }
        } finally {
            process.destroy()
        }
    }

    /** Returns whether a newer yt-dlp was installed. Failing to update never fails a download. */
    private fun updateIfOlderThan(maxAgeMs: Long): Boolean {
        val age = System.currentTimeMillis() - state.getLong(KEY_LAST_UPDATE_CHECK, 0L)
        if (age in 0 until maxAgeMs) return false
        return try {
            val status = YoutubeDL.updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
            state.edit { putLong(KEY_LAST_UPDATE_CHECK, System.currentTimeMillis()) }
            Timber.tag(TAG).i("yt-dlp update: %s, now %s", status, YoutubeDL.versionName(context))
            status == YoutubeDL.UpdateStatus.DONE
        } catch (error: Exception) {
            Timber.tag(TAG).w(error, "Could not update yt-dlp")
            false
        }
    }

    private companion object {
        const val TAG = "YtDlpEngine"
        const val KEY_LAST_UPDATE_CHECK = "last_update_check"
        val UPDATE_INTERVAL_MS = TimeUnit.DAYS.toMillis(1)
        val RETRY_UPDATE_INTERVAL_MS = TimeUnit.MINUTES.toMillis(10)
        val THUMBNAIL_EXTENSIONS = setOf("webp", "jpg", "jpeg", "png")
    }
}
