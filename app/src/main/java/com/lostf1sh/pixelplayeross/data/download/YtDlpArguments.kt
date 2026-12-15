package com.lostf1sh.pixelplayeross.data.download

import java.io.File

/** Builds the yt-dlp command line for one track. */
internal object YtDlpArguments {

    /** Every file of a download shares this stem inside its own work directory. */
    const val FILE_STEM = "media"

    /** Options as (name, value) pairs; a null value is a bare flag. */
    fun build(preset: LinkAudioPreset, workDir: File): List<Pair<String, String?>> = buildList {
        add("--format" to formatSelector(preset))
        add("--extract-audio" to null)
        add("--audio-format" to preset.format.extension)
        preset.bitrateKbps?.let { kbps ->
            add("--audio-quality" to "${kbps}K")
            // When the stream already has the wanted codec yt-dlp copies it and ignores the
            // quality. These come last on ffmpeg's command line, so they override the copy.
            add("--postprocessor-args" to "ExtractAudio:-c:a ${encoder(preset.format)} -b:a ${kbps}k")
        }

        // One link is one track: a video opened from a playlist must not pull in the playlist.
        add("--no-playlist" to null)
        add("--playlist-items" to "1")
        add("--match-filters" to "!is_live & live_status!=is_upcoming")

        // The tags and cover are written by LinkAudioTagger, from these two side files.
        add("--write-info-json" to null)
        add("--write-thumbnail" to null)

        add("--newline" to null)
        add("--no-mtime" to null)
        add("--retries" to "5")
        add("--fragment-retries" to "5")
        add("--socket-timeout" to "30")
        add("--output" to "${workDir.absolutePath}/$FILE_STEM.%(ext)s")
    }

    private fun formatSelector(preset: LinkAudioPreset): String = when {
        preset.bitrateKbps != null -> "bestaudio/best"
        preset.format == LinkAudioFormat.OPUS -> "bestaudio[acodec^=opus]/bestaudio/best"
        else -> "bestaudio[acodec^=mp4a]/bestaudio/best"
    }

    private fun encoder(format: LinkAudioFormat): String = when (format) {
        LinkAudioFormat.OPUS -> "libopus"
        LinkAudioFormat.AAC -> "aac"
        LinkAudioFormat.MP3 -> "libmp3lame"
    }
}
