# PixelLink protocol, version 1

PixelLink lets a desktop app (the "client", here the Windows app in this repo) browse and stream
the music library of a phone running the PixelPlayer fork (the "server"). Every transport below
ends in plain IP, so HTTP and WebSocket work the same on all of them.

- Protocol version: `1`
- Default port: `47823` (TCP). The server may use another port and announce it.
- All bodies are UTF-8 JSON unless stated. Field names are `snake_case`.
- Times are milliseconds (`*_ms`) or Unix seconds (`*_at`).
- IDs are opaque strings. The client must not parse them.

## 1. Transports and discovery

The server listens on `0.0.0.0:<port>` while sharing is on, so it is reachable on every interface:
the home Wi-Fi (LAN) and the Wi-Fi Direct group interface (`p2p0`, always `192.168.49.1` on Android
when the phone is group owner).

| Transport | How the client finds the address | Notes |
|---|---|---|
| `lan` | 1) last known address, 2) mDNS `_pixellink._tcp.local.`, 3) BLE beacon `lan_ip` | Phone and laptop on the same Wi-Fi |
| `wifi_direct` | Wi-Fi Direct P2P connection to the paired phone, then `192.168.49.1:<port>` | Laptop keeps its normal Wi-Fi (uses the virtual P2P adapter) |
| `preset_group` | Laptop joins the phone's fixed group SSID as an ordinary Wi-Fi network, then `192.168.49.1:<port>` | Most reliable, but the laptop leaves its normal Wi-Fi while connected. Opt-in on the client |

The client tries transports in the user's order and uses the first that answers `GET /v1/info`
with the expected `device_id`.

### 1.1 mDNS (DNS-SD)

- Service type: `_pixellink._tcp`
- Instance name: the phone's display name
- Port: the server port
- TXT records:
  - `v=1` protocol version
  - `id=<device_id>`
  - `name=<device name>`

### 1.2 BLE beacon

While sharing is on, the phone sends a non-connectable BLE advertisement that carries only
manufacturer-specific data (no device name, so it fits the 31-byte legacy limit):

- Company ID: `0xFFFF` (reserved for testing/internal use; little-endian on air as usual)
- Payload (15 bytes, big-endian numbers):

| Offset | Size | Field |
|---|---|---|
| 0 | 2 | magic `0x50 0x4C` (`"PL"`) |
| 2 | 1 | version, `1` |
| 3 | 1 | flags: bit0 sharing on, bit1 LAN address valid, bit2 Wi-Fi Direct group up, bit3 pairing open |
| 4 | 4 | LAN IPv4 address, `0.0.0.0` when none |
| 8 | 2 | port |
| 10 | 4 | `ble_id`: first 4 bytes of SHA-256(UTF-8 `device_id`) |
| 14 | 1 | reserved, `0` |

The client matches `ble_id` against the paired phone, so it ignores other phones.
Suggested Android settings: `ADVERTISE_MODE_BALANCED` for the first 2 minutes of sharing, then
`ADVERTISE_MODE_LOW_POWER`; `ADVERTISE_TX_POWER_LOW`; not connectable.

### 1.3 Wi-Fi Direct

- The phone creates an autonomous, persistent group (Android `WifiP2pConfig.Builder` with
  `setNetworkName("DIRECT-PL-<4 chars>")`, a stored random 12+ character passphrase, and
  `enablePersistentMode(true)`), so the group SSID, passphrase and owner address stay the same
  between sessions.
- Group owner address: `192.168.49.1` (Android default).
- `wifi_direct` transport: the laptop connects with Windows' Wi-Fi Direct API to the phone's P2P
  device (matched by its Wi-Fi Direct device name). The first connection may show a system
  prompt on the phone; after that Android's persistent group lets it reconnect silently.
- `preset_group` transport: the laptop joins SSID/passphrase from the pairing response as a
  normal WPA2 network.

## 2. Authentication and pairing

Every endpoint except `GET /v1/info`, `POST /v1/pair/start` and `POST /v1/pair/confirm`
needs `Authorization: Bearer <token>`. A WebSocket client that cannot set headers may use
`?token=<token>` instead.

The server stores only SHA-256 hashes of tokens, one per paired client, with the client's
name and last-seen time, and lets the user revoke each one.

### `POST /v1/pair/start`

Request:
```json
{ "client_id": "c5f0…uuid", "client_name": "An-Laptop" }
```
Response `202`:
```json
{ "pairing_id": "p_8f2c…", "expires_in_s": 120, "code_length": 6 }
```
The phone then shows a 6-digit code (notification plus in-app dialog) together with the client
name. Only one pairing session is open at a time; a new start replaces the old one.
`pairing open` (BLE flag bit3, `/v1/info.pairing_open`) is true while a session is open.

### `POST /v1/pair/confirm`

Request:
```json
{ "pairing_id": "p_8f2c…", "client_id": "c5f0…uuid", "code": "482913" }
```
Response `200`:
```json
{
  "token": "base64url, 32 random bytes",
  "device_id": "d_1c9a…",
  "device_name": "An's Pixel",
  "ble_id": "a1b2c3d4",
  "port": 47823,
  "p2p": {
    "device_name": "An's Pixel",
    "ssid": "DIRECT-PL-x7Qa",
    "passphrase": "…",
    "go_ip": "192.168.49.1"
  }
}
```
`p2p` is `null` when the phone has no Wi-Fi Direct support.

Errors: wrong code → `403 pairing_rejected` with `"attempts_left"`; after 5 wrong codes or
expiry → `410 pairing_expired`; too many starts (more than 5 per minute) → `429 rate_limited`.

### `DELETE /v1/pair`

Auth required. Revokes the calling client's token. Response `204`.

## 3. HTTP endpoints

### `GET /v1/info` (no auth)
```json
{
  "protocol": 1,
  "min_protocol": 1,
  "app": "PixelPlayer",
  "app_version": "1.4.0-an",
  "device_id": "d_1c9a…",
  "device_name": "An's Pixel",
  "port": 47823,
  "pairing_open": false,
  "library_rev": "r_1734270000_812",
  "capabilities": ["range", "art", "playlists", "events", "remote_control"]
}
```
The client refuses servers whose `min_protocol` is higher than its own version.

### `GET /v1/library`
Summary used to decide whether the cached library is still current.
```json
{ "library_rev": "r_1734270000_812", "track_count": 2412, "playlist_count": 9 }
```
`library_rev` changes whenever any track or playlist is added, removed or edited.

### `GET /v1/library/tracks?offset=0&limit=500`
`limit` is at most 1000. Response:
```json
{
  "library_rev": "r_1734270000_812",
  "total": 2412,
  "offset": 0,
  "items": [
    {
      "id": "1042",
      "title": "Song",
      "artist": "Artist",
      "album": "Album",
      "album_id": "77",
      "album_artist": "Artist",
      "genre": "Pop",
      "track_no": 3,
      "disc_no": 1,
      "year": 2021,
      "duration_ms": 215000,
      "size": 8601234,
      "mime": "audio/mpeg",
      "bitrate": 320000,
      "sample_rate": 44100,
      "rev": "8601234-1717000000",
      "art_id": "77",
      "date_added_at": 1717000000
    }
  ]
}
```
Unknown text fields are `""`, unknown numbers are `0`. `art_id` is `""` when there is no art.
`rev` must change when the file's bytes change (size and modification time is enough).
If `library_rev` changes between pages the client restarts from `offset=0`.

### `GET /v1/playlists`
```json
{
  "library_rev": "r_1734270000_812",
  "items": [
    { "id": "pl_3", "name": "Morning", "track_ids": ["1042", "998"], "updated_at": 1734260000 }
  ]
}
```

### `GET /v1/tracks/{id}/stream` and `HEAD /v1/tracks/{id}/stream`
Serves the original file bytes (no transcoding).
- `Accept-Ranges: bytes`
- `Content-Type`: the track's MIME type
- `ETag: "<rev>"`
- `Content-Length`
- A single `Range: bytes=start-` or `bytes=start-end` gets `206` with
  `Content-Range: bytes start-end/size`. Multiple ranges are not supported: answer `200` with
  the whole file or `416`.
- A range starting at or past `size` gets `416` with `Content-Range: bytes */size`.
- No `Range` header gets `200` with the whole file.
- `If-Range: "<rev>"`: if it does not match the current rev, answer `200` with the whole file.
- The server must stream from the file (no buffering the whole file in memory) and must cope
  with the client closing the connection mid-body (seeks do that).

The client compares every response's `ETag` with the `rev` it cached; on a mismatch it drops
the cached bytes and starts over.

### `GET /v1/art/{art_id}?size=256`
Album art as JPEG (`image/jpeg`) or PNG. `size` is a hint for the longest edge; the server
picks the nearest of 256, 512 or 1024 and never upscales. `ETag` and
`Cache-Control: max-age=86400` recommended. `404 not_found` when there is no art.

## 4. WebSocket: `GET /v1/events`

Upgrade with `Authorization: Bearer <token>` (or `?token=`). Text frames only, each one JSON
object with a `type` field. The server sends WebSocket ping frames every 15 s; the client
reconnects if it hears nothing for 45 s.

### Server to client
```json
{ "type": "hello", "protocol": 1, "device_id": "d_1c9a…", "device_name": "An's Pixel", "library_rev": "r_…" }
{ "type": "library_changed", "library_rev": "r_…" }
{ "type": "sharing_stopping", "reason": "user" }
{ "type": "command", "action": "toggle" }
{ "type": "command", "action": "seek", "position_ms": 61000 }
{ "type": "command", "action": "set_volume", "volume": 0.6 }
{ "type": "command", "action": "play_tracks", "track_ids": ["1042", "998"], "start_index": 0, "position_ms": 32000 }
```
`action` is one of `play`, `pause`, `toggle`, `next`, `previous`, `seek`, `set_volume`,
`play_tracks`. `reason` is one of `user`, `idle_timeout`, `battery`, `error`.
`play_tracks` is the "continue on laptop" hand-off: the client replaces its queue and starts
at `position_ms`.

### Client to server
```json
{ "type": "hello", "protocol": 1, "client_id": "c5f0…", "client_name": "An-Laptop" }
{ "type": "state", "state": "playing", "track_id": "1042", "position_ms": 61000, "duration_ms": 215000, "volume": 0.8 }
```
`state` is one of `playing`, `paused`, `stopped`. The client sends `state` on every change and
every 10 s while playing, so the phone can show "Playing on An-Laptop" with controls that send
`command` messages back.

## 5. Errors

Every non-2xx JSON response body:
```json
{ "error": { "code": "not_found", "message": "No track 1042" } }
```

| HTTP | `code` | Meaning |
|---|---|---|
| 400 | `bad_request` | Malformed JSON, parameters or range syntax |
| 401 | `unauthorized` | Missing or unknown token: the client must pair again |
| 403 | `pairing_rejected` | Wrong pairing code; body also has `attempts_left` |
| 404 | `not_found` | Unknown track, art or playlist |
| 410 | `pairing_expired` | Pairing session expired or used up |
| 416 | `range_not_satisfiable` | Range outside the file |
| 426 | `upgrade_required` | Client protocol below `min_protocol` |
| 429 | `rate_limited` | Too many pairing attempts |
| 500 | `internal` | Server error |
| 503 | `stopping` | Sharing is being turned off |

## 6. Versioning

- `protocol` only goes up for breaking changes. New optional fields, endpoints, capabilities,
  WebSocket message types and command actions are added without a bump; both sides must ignore
  unknown fields and unknown message types.
- All paths are under `/v1/`. A breaking version adds `/v2/` next to it.

## 7. Security notes

- Tokens travel in clear HTTP. That is acceptable on the WPA2-encrypted Wi-Fi Direct group and on
  a trusted home network, not on public Wi-Fi. The server should answer only private
  addresses (RFC 1918, link-local, `192.168.49.0/24`) and reject everything else.
- The pairing code is typed by the user, so a device that can see the network cannot pair
  silently. Attempts are limited.
- No endpoint writes to the phone's files.
