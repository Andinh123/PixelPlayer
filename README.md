
<p align="center">
  <img src="assets/PixelPlayerOSS.svg" alt="App Icon" height="250"/>
</p>

<p align="center">
  <a href="https://github.com/PixelPlayerHQ/PixelPlayerOSS/releases/latest">
    <img src="https://img.shields.io/github/v/release/PixelPlayerHQ/PixelPlayerOSS?include_prereleases&logo=github&style=for-the-badge&label=Latest%20Release" alt="Latest release">
  </a>
  <a href="https://f-droid.org/packages/com.lostf1sh.pixelplayeross/">
    <img src="https://img.shields.io/f-droid/v/com.lostf1sh.pixelplayeross?logo=fdroid&style=for-the-badge&label=F-Droid" alt="F-Droid version">
  </a>
  <a href="https://github.com/PixelPlayerHQ/PixelPlayerOSS/releases">
    <img src="https://img.shields.io/github/downloads/PixelPlayerHQ/PixelPlayerOSS/total?logo=github&style=for-the-badge" alt="Total downloads">
  </a>
  <a href="https://github.com/sponsors/lostf1sh">
    <img src="https://img.shields.io/badge/Sponsor-GitHub%20Sponsors-EA4AAA?style=for-the-badge&logo=githubsponsors&logoColor=white" alt="Sponsor on GitHub Sponsors">
  </a>
  <img src="https://img.shields.io/badge/Android-11%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 11+">
  <img src="https://img.shields.io/badge/License-GPLv3-blue?style=for-the-badge" alt="GPLv3 license">
</p>

<p align="center">
  <img src="assets/screenshot1.jpeg" alt="PixelPlayerOSS home screen" width="205"/>
  <img src="assets/screenshot2.jpeg" alt="PixelPlayerOSS now playing screen" width="205"/>
  <img src="assets/screenshot3.jpeg" alt="PixelPlayerOSS library screen" width="205"/>
  <img src="assets/screenshot4.jpeg" alt="PixelPlayerOSS lyrics screen" width="205"/>
</p>

## About this copy

This is a modified, personal build of [PixelPlayerOSS](https://github.com/PixelPlayerHQ/PixelPlayerOSS), changed in December 2026. It is not an official release. What differs from upstream:

- Package name `com.pixelplayer.personal`, so it installs next to the published app.
- Links shared from YouTube and other sites are downloaded with yt-dlp as Opus, AAC or MP3, tagged, and saved to `Music/PixelPlayer`.
- The Search tab also finds videos on YouTube, to listen to their sound or download them.
- A text file with one link on each line can be imported, from Downloads, the Library's import button or by sharing it. Format and quality are chosen once for the whole list, and the first link ends up on top.
- When YouTube limits downloads, the songs wait: one is tried after 30 minutes, then less and less often, and the rest follow once it works.
- The Library's songs can be dragged into an order of your own, with the Custom sort.
- Songs can be trimmed, cut and merged; every edit is saved as a new file.
- Song lists exported as CSV (Exportify's format) import as playlists. Songs not on the device take their place once they are.
- Navidrome/Subsonic and Jellyfin support is removed.
- Lyrics LRCLIB doesn't have, or only has untimed, are also looked for on NetEase, KuGou and lyrics.ovh.
- Album covers can be searched on Deezer and iTunes from a song's edit screen.
- No side menu, and no in-app changelog.
- LRCLIB lyrics are on by default, and downloads are matched with MusicBrainz by default.
- No bundled fonts; the interface uses the device's own.
- No in-app updater, as it could only offer upstream's builds.

## What It Is

PixelPlayerOSS is an Android music player maintained by [@lostf1sh](https://github.com/lostf1sh). It focuses on local playback, expressive Material 3 UI, and user-controlled online lookups.

## Why This Exists

PixelPlayerOSS keeps the player FOSS-oriented and removes integrations that are not part of that direction.

Removed integrations include Telegram, NetEase, QQ Music, Google Drive, Gemini, Cast, Wear OS, Play Store billing, Firebase, Crashlytics, and Google Play Services runtime dependencies.

## Features

| Area | Highlights |
| --- | --- |
| Playback | Media3 playback engine, FFmpeg support, gapless playback, crossfade, custom transitions, queue controls, shuffle, repeat, sleep timer, external file playback |
| Library | Local scanning for MP3, FLAC, AAC, OGG, WAV, M4A, albums, artists, genres, folders, favorites, playlists, stats, metadata editing |
| Downloads | Audio from shared links as Opus, AAC or MP3 in four qualities, with tags and cover art |
| Lyrics | Embedded lyrics, local `.lrc` files, lyrics import/editing, LRCLIB lookup |
| Artwork | Local artwork, album-art palette extraction, optional Deezer artist image lookup |
| Metadata | MusicBrainz matching for recording, release, and artist identifiers: automatic for downloads, on demand for other tracks |
| UI | Jetpack Compose, Material 3, dynamic color, light/dark themes, Glance widgets, animated player surfaces |
| Backup | Preferences, playlists, favorites, lyrics, stats, and app state backup/restore |

## Online Services

PixelPlayerOSS separates offline playback from network lookups.

| Service | Purpose | Default |
| --- | --- | --- |
| The shared link's own site | Fetch the audio with yt-dlp | Only when you share or paste a link |
| GitHub | Keep yt-dlp up to date, at most once a day | Only when downloading |
| MusicBrainz | Match downloads, and other tracks on demand | On for downloads |
| LRCLIB | Search online lyrics when local or embedded lyrics are missing | On |
| NetEase, KuGou, lyrics.ovh | Lyrics LRCLIB doesn't have, or only has untimed | On |
| Deezer | Fetch missing artist artwork and cache it locally | Off |
| Deezer, iTunes | Album covers | Only when you search for one |

All of these can be changed under `Settings > Music Management > Optional online services`.

## Requirements

| Requirement | Version |
| --- | --- |
| Android | 11 or newer, API 30+ |
| JDK | 21 |
| Android SDK | compile/target 37 |

## Build From Source

Clone the repository:

```sh
git clone https://github.com/PixelPlayerHQ/PixelPlayerOSS.git
cd PixelPlayerOSS
```

Build the debug APK:

```sh
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :app:assembleDebug
```

Build one universal debug APK for local installation:

```sh
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :app:assembleDebug -Ppixelplayer.enableAbiSplits=false
```

Build a universal unsigned release APK suitable for F-Droid verification:

```sh
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :app:assembleRelease -Ppixelplayer.enableAbiSplits=false -Ppixelplayer.disableReleaseSigning=true
```

Run unit tests:

```sh
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :app:testDebugUnitTest
```

Generate the baseline profile with a connected device or emulator:

```sh
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :baselineprofile:generateBaselineProfile
```

## Download

PixelPlayerOSS is available on F-Droid:

<a href="https://f-droid.org/packages/com.lostf1sh.pixelplayeross/">
  <img src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png" alt="Get it on F-Droid" height="80">
</a>

GitHub releases are available at:

```text
https://github.com/PixelPlayerHQ/PixelPlayerOSS/releases
```

Obtainium app id:

```text
com.lostf1sh.pixelplayeross
```

Public releases are planned on a regular weekly cadence when `main` passes the release checklist.

F-Droid listing metadata lives in `fastlane/metadata/android/en-US`; build/release notes for F-Droid are in [docs/FDROID.md](docs/FDROID.md).

> Note: F-Droid builds and signs its own APKs from source, so they may lag behind GitHub releases while the new version works through the F-Droid build cycle. F-Droid and GitHub APK signatures differ — switching between the two requires an uninstall/reinstall.

### Alpha builds

Every merge into `main` automatically publishes a pre-release tagged like `v0.3.0-alpha.N` on the [releases page](https://github.com/PixelPlayerHQ/PixelPlayerOSS/releases). These are cutting-edge builds for testing new changes before they reach a stable release — expect rough edges.

To install one, download the APK for your device from the release assets and sideload it: `arm64-v8a` fits most modern devices, `armeabi-v7a` is for older 32-bit ones.

Alpha builds are signed with a dedicated CI key, so they update over each other, but switching between alpha and a stable or F-Droid install requires an uninstall/reinstall. In Obtainium, enable "Include prereleases" to get alphas automatically.

## Support

If PixelPlayerOSS is useful to you, you can support ongoing development through [GitHub Sponsors](https://github.com/sponsors/lostf1sh).

## Project Structure

```text
app/src/main/java/com/lostf1sh/pixelplayeross/
- data/             Room, repositories, preferences, services, workers
- di/               Hilt modules and qualifiers
- presentation/     Compose screens, components, navigation, ViewModels
- ui/               Theme and Glance widgets
- utils/            Shared utilities

baselineprofile/      Macrobenchmark and baseline profile generation
```

## Tech Stack

| Area | Technology |
| --- | --- |
| Language | Kotlin |
| UI | Jetpack Compose |
| Design | Material 3 |
| Playback | AndroidX Media3, ExoPlayer, FFmpeg |
| Database | Room |
| Dependency Injection | Hilt |
| Preferences | DataStore |
| Background Work | WorkManager |
| Networking | Retrofit, OkHttp |
| Images | Coil |
| Metadata | TagLib |

## Contributing

Contributions are welcome. Open an issue or pull request with a focused change and include test/build results when possible.

Useful local checks:

```sh
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :app:compileDebugKotlin
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :app:lintDebug
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :app:testDebugUnitTest
```

Release process: [docs/RELEASE.md](docs/RELEASE.md)

F-Droid notes: [docs/FDROID.md](docs/FDROID.md)

Privacy policy: [PRIVACY.md](PRIVACY.md)

Security policy: [SECURITY.md](SECURITY.md)

## License

PixelPlayerOSS is licensed under the [GNU General Public License v3.0](LICENSE) (`SPDX-License-Identifier: GPL-3.0-or-later`).

```
PixelPlayerOSS
Copyright (C) 2026 Theo Vilardo

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program.  If not, see <https://www.gnu.org/licenses/>.
```

Distributed APKs include third-party components under their own licenses. In particular, the optional FFmpeg decoder dependency `org.jellyfin.media3:media3-ffmpeg-decoder` is GPL-3.0; see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

<p align="center">
  Maintained by <a href="https://github.com/lostf1sh">lostf1sh</a>
</p>
<p align="center">
  Logo designed by <a href="https://github.com/NPSummers">Aureal</a>.
</p>
