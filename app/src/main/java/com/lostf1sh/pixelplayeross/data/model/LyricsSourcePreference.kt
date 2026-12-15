package com.lostf1sh.pixelplayeross.data.model

/**
 * Preference for lyrics source priority order.
 * Determines which source to try first when fetching lyrics. Lyrics inside the audio file itself are
 * not a source: they are mostly untimed, and would keep better ones from being looked for.
 */
enum class LyricsSourcePreference(val displayName: String) {
    /** Try online API first, then local .lrc files */
    API_FIRST("Online First"),

    /** Try local .lrc files first, then API */
    LOCAL_FIRST("Local First");

    companion object {
        fun fromOrdinal(ordinal: Int): LyricsSourcePreference = entries.getOrElse(ordinal) { API_FIRST }

        fun fromName(name: String?): LyricsSourcePreference = entries.find { it.name == name } ?: API_FIRST
    }
}
