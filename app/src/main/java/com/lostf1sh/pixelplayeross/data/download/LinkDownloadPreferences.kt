package com.lostf1sh.pixelplayeross.data.download

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Singleton
class LinkDownloadPreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {
    /** The preset picked last, offered first the next time. */
    val presetFlow: Flow<LinkAudioPreset> = dataStore.data.map { preferences ->
        LinkAudioPreset(
            format = LinkAudioFormat.fromStorageKey(preferences[Keys.FORMAT]),
            quality = LinkAudioQuality.fromStorageKey(preferences[Keys.QUALITY])
        )
    }.distinctUntilChanged()

    suspend fun setPreset(preset: LinkAudioPreset) {
        dataStore.edit {
            it[Keys.FORMAT] = preset.format.storageKey
            it[Keys.QUALITY] = preset.quality.storageKey
        }
    }

    /** Whether downloads are looked up on MusicBrainz to fill in the album, year and identifiers. */
    val musicBrainzMatchFlow: Flow<Boolean> =
        dataStore.data.map { it[Keys.MUSICBRAINZ_MATCH] ?: true }.distinctUntilChanged()

    suspend fun setMusicBrainzMatch(enabled: Boolean) {
        dataStore.edit { it[Keys.MUSICBRAINZ_MATCH] = enabled }
    }

    private object Keys {
        val FORMAT = stringPreferencesKey("link_download_format")
        val QUALITY = stringPreferencesKey("link_download_quality")
        val MUSICBRAINZ_MATCH = booleanPreferencesKey("link_download_musicbrainz_match")
    }
}
