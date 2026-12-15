package com.lostf1sh.pixelplayeross.data.playlist

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.lostf1sh.pixelplayeross.data.database.MusicDao
import com.lostf1sh.pixelplayeross.data.preferences.PlaylistPreferencesRepository
import com.lostf1sh.pixelplayeross.data.worker.SyncManager
import com.lostf1sh.pixelplayeross.di.AppScope
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import timber.log.Timber

/** @property resolvedIds the library song each entry became, in list order; null while it is missing. */
@Serializable
internal data class ImportedSongList(
    val playlistId: String,
    val songs: List<ListedSong>,
    val resolvedIds: List<String?>
) {
    val missing: List<ListedSong> get() = songs.filterIndexed { index, _ -> resolvedIds[index] == null }
}

data class SongListImportResult(val playlistName: String, val found: Int, val missing: Int)

/**
 * Turns a playlist export into a playlist of the songs this device has. The songs it doesn't have
 * are remembered, and take their place in the playlist once a library scan finds them.
 */
@Singleton
class SongListImporter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val musicDao: MusicDao,
    private val playlists: PlaylistPreferencesRepository,
    private val syncManager: SyncManager,
    private val json: Json,
    @param:AppScope private val scope: CoroutineScope
) {
    private val mutex = Mutex()
    private val lists = MutableStateFlow<List<ImportedSongList>>(emptyList())
    private val started = AtomicBoolean(false)
    private val file get() = File(context.filesDir, "imported_song_lists.json")

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            mutex.withLock { lists.value = readLists() }
            syncManager.syncProgress.distinctUntilChanged().filter { !it.isRunning }.collect {
                try {
                    fillInFoundSongs()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Timber.tag(TAG).w(error, "Could not fill in imported playlists")
                }
            }
        }
    }

    fun missingSongs(playlistId: String): Flow<List<ListedSong>> =
        lists.map { all -> all.firstOrNull { it.playlistId == playlistId }?.missing.orEmpty() }.distinctUntilChanged()

    /** Null when [uri] isn't a song list this understands. */
    suspend fun import(uri: Uri): SongListImportResult? = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
            ?: throw IOException("Could not open $uri")
        val songs = SongListCsv.parse(text)?.distinct()?.takeIf { it.isNotEmpty() } ?: return@withContext null
        val name = displayName(uri).substringBeforeLast('.').replace('_', ' ').trim().ifEmpty { "Playlist" }

        mutex.withLock {
            val matcher = SongListMatcher(musicDao.getAllLocalSongSummaries())
            val resolved = songs.map(matcher::find)
            val playlist = playlists.createPlaylist(name, resolved.filterNotNull().distinct())
            save(lists.value + ImportedSongList(playlist.id, songs, resolved))
            SongListImportResult(name, found = resolved.count { it != null }, missing = resolved.count { it == null })
        }
    }

    private suspend fun fillInFoundSongs() = mutex.withLock {
        if (lists.value.isEmpty()) return@withLock
        val existing = playlists.getPlaylistsOnce().associateBy { it.id }
        val matcher = SongListMatcher(musicDao.getAllLocalSongSummaries())

        // Lists whose playlist was deleted are dropped.
        val updated = lists.value.mapNotNull { list ->
            val playlist = existing[list.playlistId] ?: return@mapNotNull null
            // A song whose file is gone is missing again, and comes back if the file does.
            val resolved = list.resolvedIds.map { id -> id?.takeIf(matcher::contains) }.toMutableList()
            var songIds = playlist.songIds
            list.songs.forEachIndexed { index, song ->
                if (resolved[index] != null) return@forEachIndexed
                val songId = matcher.find(song) ?: return@forEachIndexed
                songIds = insertInListOrder(songIds, resolved, index, songId)
                resolved[index] = songId
            }
            if (songIds != playlist.songIds) playlists.replacePlaylistSongs(playlist.id, songIds)
            list.copy(resolvedIds = resolved)
        }
        if (updated != lists.value) save(updated)
    }

    private fun save(updated: List<ImportedSongList>) {
        lists.value = updated
        val temporary = File(context.filesDir, "${file.name}.tmp")
        temporary.writeText(json.encodeToString(updated))
        if (!temporary.renameTo(file)) throw IOException("Could not save imported song lists")
    }

    private fun readLists(): List<ImportedSongList> = try {
        if (file.exists()) json.decodeFromString(file.readText()) else emptyList()
    } catch (error: Exception) {
        Timber.tag(TAG).w(error, "Could not read imported song lists")
        emptyList()
    }

    private fun displayName(uri: Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment.orEmpty().substringAfterLast('/')

    private companion object {
        const val TAG = "SongListImporter"
    }
}
