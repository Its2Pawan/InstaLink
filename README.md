# InstaLink — Lavalink Plugin by Its2Pawan

Give InstaLink a **link/URL** and it identifies the platform and format by
itself, extracts metadata (title, author, duration, artwork), resolves a
playable audio stream, and returns a normal Lavalink track your Discord bot
can play. Built for the **Noor** music bot, usable by any Lavalink client.

- **Author / owner:** Its2Pawan
- **Version:** 1.0.4
- **Source name:** `instalink`
- **Package:** `com.itspawan.instalink`
- **Lavalink:** 4.x (plugin API 4.0.6)
- **Java:** 17 or 21
- **License:** MIT

> **Detailed step-by-step setup:** see [docs/SETUP.md](docs/SETUP.md).
> A complete, ready-to-copy config is in
> [application.yml.example](application.yml.example).

## How it works

```text
User sends a link in Discord (e.g. +p https://www.instagram.com/reel/...)
  -> Bot asks Lavalink: GET /v4/loadtracks?identifier=<the URL>
  -> InstaLink identifies the URL format (instagram/reel, tiktok/video, ...)
  -> It reads the page's public metadata + stream URL
     (og:audio / og:video / twitter:player:stream / JSON-LD / <audio> / <video>,
      video_url / audio_url / video_versions JSON, public embed fallback)
  -> Lavaplayer probes the stream (duration, container, tags)
  -> Lavalink returns a track with sourceName "instalink"
  -> Bot plays the encoded track in the voice channel
```

InstaLink only uses what a page **publicly publishes**. It does not bypass
logins, private accounts, DRM or paywalls, and it never steals cookies or
sessions. If a platform serves no public stream (Instagram often does this
without login), InstaLink returns an honest error explaining that — it never
returns a fake track.

## Features

- Self-identifies the platform/format from the URL alone — users paste only
  the link, no prefixes or search terms needed.
- Metadata: title, author, duration, artwork (Open Graph / JSON-LD / stream
  tags), with safe fallbacks so encoding never crashes on missing fields.
- Direct audio files, HLS (`.m3u8`), playlists (`.m3u` / `.pls`), internet
  radio (`icy://`, `audio/*` streams with icy-name metadata).
- Generic webpages that publish `og:audio`, `og:video`, JSON-LD audio/video,
  or an `<audio>` / `<video>` tag.
- Public Instagram embed fallback for reels/posts/TV (no login, no cookies).
- SSRF protection: localhost, private IPs and cloud metadata addresses are
  blocked, and every redirect hop is re-checked.
- Honest errors: `loadType: "error"` with a clear reason instead of a fake
  or empty result.

## Supported URL formats

These are identified **and played by InstaLink itself**:

| Platform | Formats | Example |
|---|---|---|
| Instagram | reel, post, story, highlight, TV | `instagram.com/reel/...`, `/p/...`, `/stories/...`, `/stories/highlights/...`, `/tv/...` |
| Facebook | video, reel, watch, story | `facebook.com/watch?v=...`, `fb.watch/...`, `/reel/...` |
| TikTok | video, short link | `tiktok.com/@user/video/...`, `vm.tiktok.com/...` |
| X / Twitter | status | `x.com/user/status/...` |
| Reddit | post | `reddit.com/r/.../comments/...`, `redd.it/...` |
| Dailymotion | video | `dailymotion.com/video/...`, `dai.ly/...` |
| Direct audio | file | `.mp3 .ogg .opus .wav .flac .m4a .aac` |
| HLS / playlist | stream | `.m3u8`, `.m3u`, `.pls` |
| Internet radio | stream | `icy://...`, direct `audio/*` stream URL |
| Generic webpage | page | any page publishing `og:audio` / `og:video` / JSON-LD / `<audio>` |

These are identified and **delegated to Lavalink's native source** (which
handles them better): YouTube, Spotify, SoundCloud, Bandcamp, Twitch, Vimeo,
Niconico. Keep those sources enabled in your `application.yml` (see below).

> **Instagram reality check:** Instagram frequently serves only a title and
> thumbnail to logged-out requests — no playable stream. In that case
> InstaLink returns a clear error. This is an Instagram limitation, not a
> plugin bug, and no legitimate plugin can fix it without login. When
> Instagram does publish a stream in the page/embed, InstaLink plays it.

## Requirements

- Lavalink **4.x** server
- Java **17 or 21**
- A Discord bot connected to Lavalink (Kazagumo/Shoukaku, Wavelink, etc.)
- Internet access on first start if you install via JitPack (Lavalink
  downloads the plugin JAR)

## Install

Use **one** method only. Installing via both JitPack and the `plugins/`
folder can load the plugin twice.

### Method 1 — JitPack dependency in `application.yml` (recommended)

Add InstaLink under `lavalink.plugins` in your Lavalink `application.yml`:

```yaml
lavalink:
  plugins:
    - dependency: "com.github.Its2Pawan:InstaLink:v1.0.4"
      repository: "https://jitpack.io"
```

If your config already has a `lavalink:` section or other plugins, merge this
entry into the existing list — do not create duplicate `lavalink:` or
`plugins:` keys. Lavalink downloads the JAR from JitPack on startup.

> ⚠️ **Before pointing your config at a new version**, open
> <https://jitpack.io/#Its2Pawan/InstaLink> and confirm that version shows
> **Status: ok**. If the JitPack build for that tag has not finished (or
> failed), the JAR does not exist yet and Lavalink will **crash on startup**
> with `FileNotFoundException: https://jitpack.io/.../InstaLink-vX.Y.Z.jar`.
> Trigger the build on JitPack first, wait for **ok**, then update the
> config and restart.

### Method 2 — JAR in the `plugins/` folder

1. Download `InstaLink.jar` from the
   [GitHub releases](https://github.com/Its2Pawan/InstaLink/releases).
2. Put it in the `plugins/` folder next to your Lavalink JAR:

   ```text
   Lavalink/
   ├── Lavalink.jar
   ├── application.yml
   └── plugins/
       └── InstaLink.jar
   ```

3. Remove any older InstaLink JARs from `plugins/`.
4. Do **not** add the JitPack dependency when using this method.

### Restart and verify

Restart Lavalink completely (a config reload is not enough). In
`logs/spring.log` / console you should see:

```text
Loaded 'InstaLink-v1.0.4.jar' (8 classes)
InstaLink source by Its2Pawan enabled=true allowHls=true allowWebPages=true allowPrivateUrls=false
InstaLink plugin by Its2Pawan loaded — link/URL audio source ready
Lavalink is ready to accept connections.
```

## Full `application.yml` example

```yaml
server:
  port: 2333
  address: 0.0.0.0

lavalink:
  server:
    password: "change-me"          # your Lavalink password — keep it secret
    sources:
      youtube: true                # delegated platforms use native sources
      soundcloud: true
      bandcamp: true
      twitch: true
      vimeo: true
      nico: true
      http: true
      local: false
  plugins:
    - dependency: "com.github.Its2Pawan:InstaLink:v1.0.4"
      repository: "https://jitpack.io"

plugins:
  instalink:
    enabled: true
    user-agent: "InstaLink/1.0.4 (Its2Pawan; Lavalink plugin)"
    allow-hls: true
    allow-web-pages: true
    max-redirects: 5
    timeout-ms: 10000
    instagram-embed-fallback: true
    allow-private-urls: false      # TEST ONLY — never true on a public bot
```

Note the two different `plugins` locations: `lavalink.plugins` is the list of
plugin dependencies Lavalink downloads, while the top-level
`plugins.instalink` section is InstaLink's own settings. Both are correct —
they are not duplicates.

### InstaLink config options (`plugins.instalink`)

| Option | Type | Default | Description |
|---|---|---|---|
| `enabled` | boolean | `true` | Turn the InstaLink source on/off. |
| `user-agent` | string | `InstaLink/1.0.4 (Its2Pawan; Lavalink plugin)` | Honest User-Agent sent when fetching pages/streams. |
| `allow-hls` | boolean | `true` | Allow HLS (`.m3u8`) streams. |
| `allow-web-pages` | boolean | `true` | Allow resolving generic webpage links. |
| `max-redirects` | int (0–10) | `5` | Maximum redirect hops followed (each hop is SSRF-checked). |
| `timeout-ms` | int (1000–60000) | `10000` | Connect/read timeout for page and stream requests. |
| `instagram-embed-fallback` | boolean | `true` | Try Instagram's public embed page when the main page has no stream. No login/cookies. |
| `allow-private-urls` | boolean | `false` | **Test only.** Allows localhost/private URLs. Never enable on a public bot (SSRF risk). |

All options are optional — the defaults work out of the box.

## Usage

Users just paste a link in your bot's play command:

```text
+p https://www.instagram.com/reel/XXXXXXXXXXX/
+p https://www.tiktok.com/@user/video/1234567890
+p https://example.com/song.mp3
+p https://example.com/radio/stream.m3u8
```

Under the hood the bot sends the URL as the loadtracks identifier:

```http
GET /v4/loadtracks?identifier=https%3A%2F%2Fwww.instagram.com%2Freel%2FXXXXXXXXXXX%2F
Authorization: <your lavalink password>
```

An optional `instalink:` prefix also works:
`identifier=instalink:https://example.com/song.mp3`

A successful response is a normal Lavalink track: `loadType: "track"`,
`info.sourceName: "instalink"`, plus `title`, `author`, `length`,
`artworkUrl` and the encoded track your client plays as usual.

If a link cannot play, Lavalink returns `loadType: "error"` with a clear
message. **Show that message to the user** instead of a generic
"No results found" — it explains exactly why (login wall, private post,
expired stream, unsupported page, …).

## Bot client setup

### Noor / Kazagumo (important — metadata shows but no audio?)

Kazagumo only directly plays sources in its hardcoded `SupportedSources`
allowlist. `instalink` is not in it, so Kazagumo treats the track as
not-ready, mirrors it to `ytsearch:<author> - <title>`, and **never plays
the encoded InstaLink track** — you see metadata but hear no audio.

Fix it in Noor's Kazagumo config:

```js
const kazagumo = new Kazagumo({
  defaultSearchEngine: 'youtube',
  sourceForceResolve: ['instalink'],   // exact sourceName, case-sensitive
  trackResolver: async function () {   // NOT an arrow function
    if (this.sourceName?.toLowerCase() !== 'instalink') return false;
    this.realUri = this.uri ?? this.realUri;
    return true; // encoded track is playable as-is; skip ytsearch
  },
}, connector, nodes, { /* your existing Shoukaku options */ });
```

Your play command stays the same. After this fix, the Lavalink log should
show the Instagram/TikTok/etc. `loadtracks` request with **no following
`ytsearch:` request**, and playback starts from the InstaLink track.

### Wavelink (Python)

Wavelink has no Kazagumo-style source allowlist/resolver, so no special
config is needed: load the URL with your normal play/search flow and play the
returned track directly. If your bot has its own "unknown source → search
fallback" branch, skip that branch when `track.source == "instalink"` and
play the loaded track as-is. Also surface `loadType: "error"` messages to
users instead of a generic no-results reply.

## Troubleshooting

| Symptom | Cause & fix |
|---|---|
| Lavalink crashes on startup: `FileNotFoundException: https://jitpack.io/.../InstaLink-vX.Y.Z.jar` | That version's JitPack build does not exist yet. Open <https://jitpack.io/#Its2Pawan/InstaLink>, trigger the build ("Get it"), wait for **Status: ok**, then restart. Until then, point the config back at the last working version. |
| Metadata/embed shows, but no audio in Discord; log shows a `ytsearch:` load right after your link | Kazagumo fallback — apply the `sourceForceResolve` + `trackResolver` fix above. |
| "No results found" for an Instagram reel/story | Instagram served no public stream (login wall / private / expired story), or your bot hides the real error. Check `logs/spring.log` for the InstaLink message and show `loadType: "error"` text to users. Stories also expire after 24 hours. |
| Panel console stuck on loading / Offline, Start/Restart disabled, but the bot still connects | Your hosting panel's console websocket is broken — the Lavalink process itself is fine. Trust `logs/spring.log` (`Lavalink is ready to accept connections.`) over the console UI, refresh the panel a few times, or restart via the panel's schedule/power API if buttons stay disabled. Do not reinstall the server for this. |
| Plugin not loading at all | Check: only one install method used; dependency is under `lavalink.plugins` (not top-level); version tag exists on JitPack with Status ok; old JARs removed from `plugins/`; full restart done. |
| YouTube/Spotify/SoundCloud link does nothing | Those are delegated to native sources — enable them under `lavalink.server.sources` in `application.yml`. |
| Updating to a new version | 1) Confirm the new tag shows **Status: ok** on JitPack. 2) Update the version in `lavalink.plugins` (or replace the JAR in `plugins/` and delete the old one). 3) Restart Lavalink. 4) Verify the `Loaded 'InstaLink-vX.Y.Z.jar'` line in `logs/spring.log`. |

## Build from source

```bash
git clone https://github.com/Its2Pawan/InstaLink.git
cd InstaLink
gradle wrapper --gradle-version 8.2   # first time only: regenerate wrapper JAR
./gradlew build                       # JAR in build/libs/
./gradlew unitTest                    # unit tests
./gradlew encodeTest                  # track encode/decode regression tests
./gradlew runLavalink                 # test server with the plugin loaded
```

Notes:

- `gradle/wrapper/gradle-wrapper.jar` is a binary and is not committed;
  the command above regenerates it. JitPack builds use `jitpack.yml`
  (SDKMAN Gradle 8.2, `gradle clean publishToMavenLocal`) and do not need
  the wrapper JAR.
- The Lavalink Gradle plugin generates the manifest
  `lavalink-plugins/InstaLink.properties` (name / version /
  path `com.itspawan.instalink`).
- The Lavalink plugin API (`dev.arbjerg.lavalink:plugin-api:4.0.6`) comes
  from Maven Central / maven.lavalink.dev — Lavalink's own 4.x API is not
  published on JitPack. JitPack is used to publish **this plugin**.

## Links

- Repository: <https://github.com/Its2Pawan/InstaLink>
- JitPack: <https://jitpack.io/#Its2Pawan/InstaLink>
- Lavalink plugin docs: <https://lavalink.dev/api/plugins>
- Lavalink: <https://github.com/lavalink-devs/Lavalink>

## License

MIT — © Its2Pawan. Only play content you have the right to play, and respect
each platform's terms of service.
