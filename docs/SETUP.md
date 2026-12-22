# InstaLink Setup Guide

Step-by-step setup for the **InstaLink** Lavalink plugin by **Its2Pawan**
(version 1.0.4). For the feature list and supported URL formats, see the
[README](../README.md). A complete config you can copy is in
[application.yml.example](../application.yml.example).

## 1. Requirements

- Lavalink **4.x** server, already running (or ready to run)
- Java **17 or 21**
- A Discord bot connected to Lavalink (Kazagumo/Shoukaku, Wavelink, …)
- Internet access on first start if installing via JitPack

## 2. Choose ONE install method

Do not use both methods at the same time — the plugin may load twice.

### Method A — JitPack dependency (recommended)

1. Open <https://jitpack.io/#Its2Pawan/InstaLink> and confirm **v1.0.4**
   shows **Status: ok**. If it does not, click **Get it** to trigger the
   build and wait until it shows **ok** before continuing.

   > Skipping this step is the #1 setup mistake: if the JitPack build does
   > not exist yet, Lavalink crashes on startup trying to download a JAR
   > that is not there.

2. Open your Lavalink `application.yml` and add InstaLink to the
   `lavalink.plugins` list:

   ```yaml
   lavalink:
     plugins:
       - dependency: "com.github.Its2Pawan:InstaLink:v1.0.4"
         repository: "https://jitpack.io"
   ```

   If you already have other plugins, add it as another list item:

   ```yaml
   lavalink:
     plugins:
       - dependency: "com.github.Someone:OtherPlugin:1.0.0"
         repository: "https://jitpack.io"
       - dependency: "com.github.Its2Pawan:InstaLink:v1.0.4"
         repository: "https://jitpack.io"
   ```

   Never create a second `lavalink:` key — merge into the existing section.

3. Continue to step 3 (plugin settings), then restart Lavalink.

### Method B — JAR file in `plugins/`

1. Download `InstaLink.jar` from
   <https://github.com/Its2Pawan/InstaLink/releases> (v1.0.4).
2. Place it in the `plugins/` folder next to your Lavalink JAR:

   ```text
   Lavalink/
   ├── Lavalink.jar
   ├── application.yml
   └── plugins/
       └── InstaLink.jar
   ```

3. Delete any older InstaLink JARs in `plugins/`.
4. Do **not** add the JitPack dependency from Method A.
5. Continue to step 3, then restart Lavalink.

## 3. Plugin settings in `application.yml`

Add InstaLink's own settings as a **top-level** `plugins.instalink` section
(this is different from the `lavalink.plugins` dependency list — both are
correct and both may exist):

```yaml
plugins:
  instalink:
    enabled: true
    user-agent: "InstaLink/1.0.4 (Its2Pawan; Lavalink plugin)"
    allow-hls: true
    allow-web-pages: true
    max-redirects: 5
    timeout-ms: 10000
    instagram-embed-fallback: true
    allow-private-urls: false
```

Every option is optional; defaults are shown above.

| Option | Default | What it does |
|---|---|---|
| `enabled` | `true` | Turns the InstaLink source on/off. |
| `user-agent` | `InstaLink/1.0.4 (Its2Pawan; Lavalink plugin)` | User-Agent used when fetching pages/streams. Keep it honest. |
| `allow-hls` | `true` | Allow HLS (`.m3u8`) streams. |
| `allow-web-pages` | `true` | Allow resolving generic webpage links. |
| `max-redirects` | `5` (0–10) | Redirect hops followed; each hop is SSRF-checked. |
| `timeout-ms` | `10000` (1000–60000) | Connect/read timeout for requests. |
| `instagram-embed-fallback` | `true` | Try Instagram's public embed page if the main page has no stream. |
| `allow-private-urls` | `false` | **Test only.** Never `true` on a public bot. |

Also keep the native sources enabled, because YouTube / Spotify /
SoundCloud / Bandcamp / Twitch / Vimeo / Niconico links are delegated to
them:

```yaml
lavalink:
  server:
    password: "change-me"
    sources:
      youtube: true
      soundcloud: true
      bandcamp: true
      twitch: true
      vimeo: true
      nico: true
      http: true
      local: false
```

A full combined example is in
[application.yml.example](../application.yml.example).

## 4. Restart and verify

Restart Lavalink completely. Then check `logs/spring.log` (or the console)
for:

```text
Loaded 'InstaLink-v1.0.4.jar' (8 classes)
InstaLink source by Its2Pawan enabled=true allowHls=true allowWebPages=true allowPrivateUrls=false
InstaLink plugin by Its2Pawan loaded — link/URL audio source ready
Lavalink is ready to accept connections.
```

If Lavalink crashes with a `FileNotFoundException` mentioning
`jitpack.io/.../InstaLink-v1.0.4.jar`, the JitPack build was not ready —
go back to Method A step 1.

## 5. Bot-side setup

### Kazagumo (Noor and other JS bots) — required

Kazagumo's built-in source allowlist does not include `instalink`, so
without this fix the bot shows metadata but plays no audio (it mirrors the
track to a YouTube search instead). Add to your Kazagumo config:

```js
const kazagumo = new Kazagumo({
  defaultSearchEngine: 'youtube',
  sourceForceResolve: ['instalink'],
  trackResolver: async function () {   // NOT an arrow function
    if (this.sourceName?.toLowerCase() !== 'instalink') return false;
    this.realUri = this.uri ?? this.realUri;
    return true;
  },
}, connector, nodes, { /* your existing Shoukaku options */ });
```

### Wavelink (Python bots)

No special config needed. Play the loaded track directly; if your bot has
an "unknown source → search fallback" branch, skip it for
`track.source == "instalink"`.

### Error messages

When a link cannot play, Lavalink returns `loadType: "error"` with a clear
reason. Show that reason to the user instead of a generic
"No results found".

## 6. Test it

In Discord, with your bot in a voice channel:

```text
+p https://example.com/song.mp3
+p https://www.instagram.com/reel/XXXXXXXXXXX/
+p https://www.tiktok.com/@user/video/1234567890
```

Or directly against the Lavalink REST API:

```http
GET /v4/loadtracks?identifier=https%3A%2F%2Fexample.com%2Fsong.mp3
Authorization: <your lavalink password>
```

A working setup returns `loadType: "track"` with
`info.sourceName: "instalink"`, title, author, length and artwork.

> Instagram note: Instagram often serves no playable stream to logged-out
> requests. If a reel/story returns an error saying so, the setup is still
> correct — that is Instagram's limitation. Test with a direct audio link
> to confirm the plugin itself works.

## 7. Updating InstaLink

1. Check the new version on <https://jitpack.io/#Its2Pawan/InstaLink> —
   wait for **Status: ok** (click **Get it** to trigger the build).
2. Update the version in `lavalink.plugins`
   (e.g. `com.github.Its2Pawan:InstaLink:v1.0.4`), **or** replace the JAR in
   `plugins/` and delete the old one.
3. Restart Lavalink.
4. Verify the new `Loaded 'InstaLink-vX.Y.Z.jar'` line in
   `logs/spring.log`.

If startup fails after an update, revert the config to the previous working
version and restart — then check the JitPack build status again.

## 8. Troubleshooting

- **Crash on startup, `FileNotFoundException` from jitpack.io** — the
  version's JitPack build does not exist yet. Trigger it, wait for
  **Status: ok**, restart. (See Method A step 1.)
- **Metadata shows, no audio; log shows `ytsearch:` right after your link**
  — Kazagumo fallback. Apply the fix in step 5.
- **"No results found" on Instagram links** — Instagram served no public
  stream (login wall / private / expired story), or your bot hides the real
  `loadType: "error"` message. Check `logs/spring.log`.
- **Hosting panel console stuck loading / Offline, buttons disabled, but
  the bot connects fine** — the panel's console websocket is broken, not
  Lavalink. Trust `logs/spring.log`, refresh the panel, and restart via the
  panel's schedule/power controls if needed. Do not reinstall the server.
- **Plugin never loads** — confirm: one install method only; dependency
  under `lavalink.plugins`; settings under top-level `plugins.instalink`;
  no duplicate YAML keys; old JARs removed; full restart done.
- **YouTube/Spotify/SoundCloud links fail** — enable those native sources
  under `lavalink.server.sources`.
