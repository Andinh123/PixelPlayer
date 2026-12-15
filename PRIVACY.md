# Privacy Policy

PixelPlayerOSS is local-first and does not include analytics, advertising SDKs, Firebase, Crashlytics, or Google Play Services runtime dependencies.

## Data Stored On Device

The app stores music library metadata, playlists, favorites, lyrics, preferences, playback state, artwork cache, and optional backup/restore data on the device.

## Network Access

Network features are optional and user-controlled:

- Sharing or pasting a link downloads its audio with yt-dlp, which contacts the linked site as a web browser would. Before doing so, at most once a day, the app asks GitHub for a newer yt-dlp and installs it for its own use.
- Searching YouTube in the Search tab sends the search text to YouTube through yt-dlp, only when Search is pressed. Thumbnails of the results, and the sound of those that are listened to, are loaded from YouTube as well.
- MusicBrainz lookup runs for downloaded tracks (on by default, can be switched off) and when the user requests enrichment for a track. The app sends that track's title and, when available, artist, album, and duration to the public MusicBrainz search API.
- Online lyric lookup is on by default and runs when a track has no lyrics of its own. The app sends the track's title and artist to LRCLIB, and when LRCLIB has no timed lyrics, to NetEase Cloud Music, KuGou (both in China) and lyrics.ovh. It can be switched off.
- Deezer artist artwork lookup is used only when online artist images are enabled.
- "Find cover online" sends the search text to Deezer and Apple's iTunes Search, only when the user opens it.
- ListenBrainz scrobbling is optional and disabled by default. It activates only after the user connects a ListenBrainz account with their own user token. While connected, the app submits listening activity (track title, artist, album, duration, listen timestamps, and MusicBrainz identifiers when available) to the configured ListenBrainz server — listenbrainz.org by default, or a user-supplied custom URL for self-hosted ListenBrainz-compatible servers such as Maloja. Disconnecting stops submissions and deletes any queued listens. Last.fm is not supported.

Preferences are stored locally. The app does not sell or share user data.

## Files And Media

PixelPlayerOSS requests media/file permissions to scan and play local music, read artwork, edit metadata, and export/import user backups. Downloaded audio is saved to the device's `Music/PixelPlayer` folder.

## Crash Reports

The app keeps crash logs locally for troubleshooting. It does not automatically upload crash reports.

## Contact

Open a GitHub issue for privacy questions that do not contain sensitive personal data.
