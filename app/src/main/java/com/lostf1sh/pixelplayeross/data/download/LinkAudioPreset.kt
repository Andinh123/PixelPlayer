package com.lostf1sh.pixelplayeross.data.download

import androidx.annotation.StringRes
import com.lostf1sh.pixelplayeross.R

/** Container and codec a downloaded link is saved as. */
enum class LinkAudioFormat(
    val storageKey: String,
    /** File extension, which is also the name yt-dlp knows the format by. */
    val extension: String,
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int,
) {
    OPUS("opus", "opus", R.string.link_download_format_opus, R.string.link_download_format_opus_desc),
    AAC("aac", "m4a", R.string.link_download_format_aac, R.string.link_download_format_aac_desc),
    MP3("mp3", "mp3", R.string.link_download_format_mp3, R.string.link_download_format_mp3_desc);

    companion object {
        val DEFAULT = OPUS

        fun fromStorageKey(key: String?): LinkAudioFormat =
            entries.firstOrNull { it.storageKey == key } ?: DEFAULT
    }
}

/** Quality preset. What it means in kbps depends on the format, see [bitrateKbps]. */
enum class LinkAudioQuality(val storageKey: String, @StringRes val labelRes: Int) {
    BEST("best", R.string.link_download_quality_best),
    HIGH("high", R.string.link_download_quality_high),
    MEDIUM("medium", R.string.link_download_quality_medium),
    LOW("low", R.string.link_download_quality_low);

    companion object {
        val DEFAULT = BEST

        fun fromStorageKey(key: String?): LinkAudioQuality =
            entries.firstOrNull { it.storageKey == key } ?: DEFAULT
    }
}

data class LinkAudioPreset(
    val format: LinkAudioFormat = LinkAudioFormat.DEFAULT,
    val quality: LinkAudioQuality = LinkAudioQuality.DEFAULT,
) {
    /**
     * Target bitrate, or null to keep the site's own stream untouched.
     *
     * YouTube serves Opus and AAC itself (about 130-160 and 128 kbps), so the best those formats
     * can be is a straight copy: re-encoding at a higher number only makes the file bigger. No
     * site serves MP3, so that one is always encoded.
     */
    val bitrateKbps: Int?
        get() = when (format) {
            LinkAudioFormat.OPUS -> when (quality) {
                LinkAudioQuality.BEST -> null
                LinkAudioQuality.HIGH -> 128
                LinkAudioQuality.MEDIUM -> 96
                LinkAudioQuality.LOW -> 64
            }
            LinkAudioFormat.AAC -> when (quality) {
                LinkAudioQuality.BEST -> null
                LinkAudioQuality.HIGH -> 192
                LinkAudioQuality.MEDIUM -> 128
                LinkAudioQuality.LOW -> 96
            }
            LinkAudioFormat.MP3 -> when (quality) {
                LinkAudioQuality.BEST -> 320
                LinkAudioQuality.HIGH -> 256
                LinkAudioQuality.MEDIUM -> 192
                LinkAudioQuality.LOW -> 128
            }
        }
}
