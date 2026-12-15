# PixelLink for Windows

A small Windows music player written in Rust with Slint. It streams the music library of your
phone (the PixelPlayer fork) over your home Wi-Fi or Wi-Fi Direct, and looks like PixelPlayer:
Material 3 Expressive, with the colors taken from the album art of the song that's playing.

It only runs when you open it. Close the window and nothing is left running.

## What it does

- **Library:** songs, albums, artists and playlists from the phone, with search and sorting.
  The list is kept on disk, so it opens instantly and only reloads when the phone says it changed.
- **Streaming:** songs play while they download, in 256 KiB pieces fetched with HTTP range
  requests. Seeking jumps straight to the right piece.
- **Song cache with a size limit:** keep songs in memory or in a folder on disk, up to a limit you
  set (1 GB by default). Songs you don't play are removed after a number of days (30 by default),
  and songs you play a lot stay longer. When the cache is full, the least played go first.
  The next song in the queue is loaded ahead of time, so there's no gap.
- **Three ways to reach the phone,** tried in the order you choose under Devices:
  1. **Same Wi-Fi (LAN):** the last address that worked, then mDNS, then the phone's Bluetooth
     beacon, which carries its current Wi-Fi address.
  2. **Wi-Fi Direct:** connects to the phone's saved Wi-Fi Direct group while the laptop stays
     on its normal Wi-Fi (the Intel AX200 supports this).
  3. **Phone's own network (preset group):** joins the phone's fixed Wi-Fi Direct network as an
     ordinary Wi-Fi network. Most reliable, but the laptop leaves its normal Wi-Fi while it's
     connected. Off by default.
- **Remote control both ways:** the phone sees what the laptop is playing and can control it,
  and can hand off a queue ("continue on laptop"). Media keys and the Windows media overlay work.
- **Pairing:** a 6-digit code shown on the phone, typed on the laptop, once.

The wire format is in [PROTOCOL.md](PROTOCOL.md). The phone side is described in
[ANDROID_PROMPT.md](ANDROID_PROMPT.md), a prompt you can give Claude Code in the PixelPlayer repo.

## Build, test and run on Windows (PowerShell)

### 1. Install the tools, once

Open PowerShell and run these one at a time. Each one may show a Windows prompt to allow it.

```powershell
# C++ build tools and the Windows SDK that Rust needs on Windows
winget install --id Microsoft.VisualStudio.2022.BuildTools --override "--wait --passive --add Microsoft.VisualStudio.Workload.VCTools --includeRecommended"

# Rust
winget install --id Rustlang.Rustup

# Node.js, for the stand-in phone (skip if `node --version` already works)
winget install --id OpenJS.NodeJS.LTS
```

Close PowerShell and open a new one so it picks up the new tools, then check them:

```powershell
rustup default stable-msvc
rustc --version
cargo --version
node --version
```

Without winget, install the same things by hand: the Visual Studio 2022 Build Tools with the
**Desktop development with C++** workload, Rust from https://rustup.rs (keep the default
`x86_64-pc-windows-msvc` toolchain), and Node.js LTS from https://nodejs.org.

### 2. Go to the project folder

Change the path to wherever you saved the folder:

```powershell
cd "$HOME\Downloads\slint-music-player"
```

### 3. Run the tests

```powershell
cargo test
```

The first time takes several minutes, because it compiles Slint and the other libraries.
Later runs take seconds. All 8 tests should pass.

### 4. Build and run

Debug build, with a console window that shows what it's doing:

```powershell
$env:RUST_LOG = "pixellink=debug"
cargo run
```

Release build, smaller and faster, with no console window:

```powershell
cargo build --release
.\target\release\pixellink.exe
```

The release program is `target\release\pixellink.exe`. You can copy it anywhere and pin it
to Start or the taskbar to open it like any app.

Settings live in `%APPDATA%\An\PixelLink\config`, the song cache and album art in
`%LOCALAPPDATA%\An\PixelLink\cache`.

### 5. Try it with the stand-in phone

`tools\mock_phone.js` acts like the phone until the PixelPlayer side exists. It serves a folder
of music over the same protocol and needs only Node.js, no `npm install`.

Open a **second** PowerShell window in the project folder and start it on your music folder:

```powershell
cd "$HOME\Downloads\slint-music-player"
node tools\mock_phone.js "$HOME\Music"
```

If Windows Firewall asks about Node.js, allow it on private networks.

Then, in PixelLink:

1. Go to **Devices** and choose **Pair a phone**.
2. Type `127.0.0.1` in the address box and press **Connect**. The stand-in has no mDNS,
   Bluetooth or Wi-Fi Direct, so it isn't found by itself.
3. Type the 6-digit code that the stand-in prints in its window, then press **Pair**.

Your songs appear under **Songs** and **Albums**. In the stand-in's window you'll see what the
laptop is playing, and you can type `pause`, `play`, `toggle`, `next`, `previous` or `stop` and
press Enter to control the laptop like the phone would.

Good to know about the stand-in:

- It reads `mp3`, `flac`, `m4a`, `ogg` and `wav` files in the folder and all its subfolders.
  A file named `Artist - Title.mp3` gets that artist and title; the folder name is the album.
- Album art comes from a `cover.jpg`, `folder.jpg` or `cover.png` in each album folder.
- It remembers the pairing in `.pixellink-mock.json` in your user folder, so you pair once even
  if you restart it. Delete that file to pair again from scratch.
- Another port: `$env:PIXELLINK_PORT = "47824"` before starting it, then type
  `127.0.0.1:47824` in PixelLink.
- To try it from another computer on your Wi-Fi, type this laptop's address (192.168.1.10)
  instead of 127.0.0.1.

## Pair with the phone

1. On the phone, turn on sharing (Quick Settings tile or PixelPlayer's settings).
2. On the laptop, choose **Pair a phone**. The phone shows up within a few seconds if both are on
   the same Wi-Fi or Bluetooth is on. Otherwise type its address.
3. Type the code shown on the phone.

After that, opening PixelLink reconnects on its own while sharing is on.

## Windows settings that matter

- **Wi-Fi Direct and the preset group** need Windows to let desktop apps control Wi-Fi:
  Settings > Privacy & security > Location > turn on **Let desktop apps access your location**.
  PixelLink doesn't read your location; Windows just puts Wi-Fi control behind that switch.
- **Bluetooth** must be on for the beacon. Without it, discovery uses the last address and mDNS.
- The first time PixelLink runs, Windows Firewall may ask about private networks. Allow it on
  private networks so mDNS discovery answers get through. Everything else is outgoing.

## Known limits

- **Not yet run on Windows.** It compiles and type-checks for Windows, and it was run on Linux
  against the stand-in phone (pairing, library, art, playback, cache, colors, reconnect). The
  Wi-Fi Direct, preset group, Bluetooth and media key parts are Windows-only and were only
  compile-checked.
- **Formats:** MP3, FLAC, AAC/M4A, ALAC, Ogg Vorbis, WAV and AIFF. Opus, WMA and APE are skipped.
- **Wi-Fi Direct from an unpackaged app** can be refused by some Windows builds or drivers. If it
  is, use the LAN or preset group transport.
- **The preset group** drops your normal Wi-Fi while connected, so the laptop has no internet then.
- **Audio device changes** (plugging in headphones while a song plays) aren't followed until the
  next song.
- **Security:** the token travels in plain HTTP. That's fine on the encrypted Wi-Fi Direct group
  and your home Wi-Fi, not on public Wi-Fi. The phone should answer only private addresses.

## Project layout

```
src/main.rs            start-up
src/app.rs             controller: connects the UI, player, cache and phone
src/api.rs             HTTP client for PROTOCOL.md
src/events.rs          WebSocket events and remote control
src/protocol.rs        wire types
src/library.rs         library model, search, albums and artists
src/cache/             size-limited song cache (memory or disk) and the streaming reader
src/player.rs          audio playback (rodio)
src/art.rs             album art loader with its own small cache
src/color.rs           colors from album art (Material 3 tonal palettes)
src/media.rs           Windows media keys and overlay
src/transport/         LAN + mDNS, Bluetooth beacon, Wi-Fi Direct and preset group
ui/                    Slint screens and Material 3 Expressive components
tools/mock_phone.js    stand-in phone for testing (Node.js)
```

Run the tests with `cargo test`.
