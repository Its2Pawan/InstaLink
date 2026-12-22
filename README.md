# InstaLink — Lavalink plugin by Its2Pawan

User sirf **link/URL** deta hai, InstaLink khud format pehchanta hai,
metadata (title / author / duration / artwork) nikalta hai aur audio
stream Discord par bajne ke liye Lavalink ko deta hai. Noor music bot
ke liye banaya gaya hai.

**Author / owner: Its2Pawan** · Package: `com.itspawan.instalink` ·
Source name: `instalink` · Version: 1.0.4 · Lavalink API: 4.0.6

## Kaise kaam karta hai

```
User Discord me link deta hai
  -> Noor bot Lavalink ko loadtracks(identifier = URL) bhejta hai
  -> InstaLink URL format self-identify karta hai
  -> page/stream se metadata + playable stream URL resolve karta hai
  -> Lavaplayer probe se duration/tag metadata confirm hota hai
  -> track Discord voice me bajta hai (title/author/artwork ke saath)
```

### Self-identified URL formats

| Format | Example |
|---|---|
| Instagram reel / post / story / highlight / tv | `instagram.com/reel/...`, `/p/...`, `/stories/...`, `/tv/...` |
| Facebook video / reel / watch / story | `facebook.com/watch?v=...`, `fb.watch/...` |
| TikTok video / short link | `tiktok.com/@user/video/...`, `vm.tiktok.com/...` |
| X / Twitter status | `x.com/user/status/...` |
| Reddit post | `reddit.com/r/.../comments/...` |
| Dailymotion video | `dailymotion.com/video/...`, `dai.ly/...` |
| Direct audio file | `.mp3 .ogg .opus .wav .flac .m4a .aac` |
| HLS / playlist | `.m3u8`, `.m3u`, `.pls` |
| Internet radio | `icy://...`, `audio/*` stream (icy-name metadata) |
| Generic webpage | page me `og:audio` / `og:video` / JSON-LD / `<audio>` tag ho |

YouTube / Spotify / SoundCloud / Bandcamp / Twitch / Vimeo / NicoNico
links identify hote hain lekin unke **native Lavalink source** ko
delegate ho jate hain (woh better hain).

### Limits (sach baat)

- **No login bypass, no private/DRM/paywall content, no cookie stealing.**
- Instagram/Facebook/TikTok aksar login wall dikhate hain — tab plugin
  fake track nahi banata, saaf error deta hai:
  `[instagram/reel] Instagram ne login wall dikhaya ya post private hai...`
- Sirf page ka publicly published metadata/stream
  (og:audio, og:video, twitter:player:stream, JSON-LD, audio/video tag)
  use hota hai. Ek hi fetch, honest User-Agent.
- SSRF protection: localhost / private IP / cloud metadata
  (169.254.169.254) blocked, har redirect hop par dobara check.

## Install — tareeka 1: direct JAR (sabse easy)

1. `InstaLink.jar` ko Lavalink ke `plugins/` folder me dalo.
2. `application.yml` me config add karo (neeche).
3. Lavalink restart karo. Log me aana chahiye:
   `Loaded InstaLink.jar` aur `InstaLink plugin by Its2Pawan loaded`.

## Install — tareeka 2: JitPack (GitHub par publish karke)

Official Lavalink plugin template JitPack se publish hota hai
(https://github.com/lavalink-devs/lavalink-plugin-template).
Is project ko GitHub repo `Its2Pawan/InstaLink` par push karke
release/tag banao, phir Lavalink khud download kar lega:

```yml
lavalink:
  plugins:
    - dependency: "com.github.Its2Pawan:InstaLink:1.0.4"
      repository: "https://jitpack.io"
```

> Note: Lavalink ki apni API JitPack par nahi milti (4.x builds wahan
> fail hain, verify kiya gaya) — official docs ke hisab se API
> `dev.arbjerg.lavalink:plugin-api:4.0.6` Maven Central /
> maven.lavalink.dev se aati hai, aur gradle plugin
> `dev.arbjerg.lavalink.gradle-plugin` repositories me jitpack.io
> khud add karta hai. JitPack hamare plugin ko publish karne ke liye hai.

## application.yml config

```yml
plugins:
  instalink:
    enabled: true
    user-agent: "InstaLink/1.0.4 (Its2Pawan; Lavalink plugin)"
    allow-hls: true
    allow-web-pages: true
    max-redirects: 5
    timeout-ms: 10000
    allow-private-urls: false   # TEST ONLY — public bot par kabhi true mat karna
```

## Noor bot me use

Play command me user ka URL seedha Lavalink ko do, kuch special nahi:

```
GET /v4/loadtracks?identifier=<user ka URL>
Authorization: <lavalink password>
```

Chaaho to `instalink:` prefix bhi laga sakte ho:
`identifier=instalink:https://example.com/song.mp3`

Response track info me `sourceName: "instalink"`, title, author,
length, artworkUrl milega — wahi embed me dikhao.

## Build

```bash
gradle wrapper --gradle-version 8.2   # pehle ek baar: wrapper jar regenerate
./gradlew build        # jar build/libs/ me
./gradlew runLavalink  # test server plugin ke saath
```

Note: `gradle/wrapper/gradle-wrapper.jar` binary hai, is repo me commit
nahi hai — upar wali command se ban jayega. JitPack build `jitpack.yml`
se SDKMAN Gradle 8.2 use karta hai, wrapper jar ki zaroorat nahi.

Gradle plugin (`dev.arbjerg.lavalink.gradle-plugin` 1.0.45) manifest
`lavalink-plugins/InstaLink.properties` generate karta hai
(name / version / path=com.itspawan.instalink).

## Test evidence (22 Dec 2026)

- Unit tests: **45 passed, 0 failed** (og:audio, JSON-LD, audio tag,
  SSRF blocks, 23 URL-format detections).
- Live Lavalink **4.0.6** (official Lavalink-Server jar, Java 21):
  `Loaded InstaLink.jar (8 classes)`,
  `Registered ...InstaLinkSourceManager provided from a plugin`.
- `loadtracks` direct mp3 (SoundHelix test file):
  `loadType: track`, title "SoundHelix Song 1", author "SoundHelix",
  length 372715 ms, `sourceName: "instalink"`, seekable.
- `loadtracks` Instagram reel URL: format `instagram/reel` identify
  hua, login-wall par saaf error (fake track nahi).
- HLS test stream is VM ke egress proxy ki wajah se timeout hua —
  HLS code path Lavaplayer ke built-in HLS probe par hai, real server
  par test pending.
- Discord voice playback test Noor code/token/host ke baad hoga —
  abhi claim nahi kiya gaya.

## Docs / sources

- Lavalink plugin docs: https://lavalink.dev/api/plugins
- Plugin template: https://github.com/lavalink-devs/lavalink-plugin-template
- Gradle plugin: https://github.com/lavalink-devs/lavalink-gradle-plugin
- Lavalink: https://github.com/lavalink-devs/Lavalink
- Lavaplayer: https://github.com/lavalink-devs/lavaplayer

## License

MIT — © Its2Pawan. Sirf wahi content bajao jiska tumhare paas
adhikar hai; platform ke terms ka dhyan rakho.

## Noor / Kazagumo note (v1.0.4)

Kazagumo only directly plays sources in its hardcoded `SupportedSources`
allowlist; `instalink` is not in it, so it mirrors the track to
`ytsearch:<author> - <title>` and never plays the encoded InstaLink track
(metadata shows, no audio). Fix in Noor's Kazagumo config:

```js
const kazagumo = new Kazagumo({
  defaultSearchEngine: 'youtube',
  sourceForceResolve: ['instalink'],
  trackResolver: async function () {   // not an arrow function
    if (this.sourceName?.toLowerCase() !== 'instalink') return false;
    this.realUri = this.uri ?? this.realUri;
    return true; // encoded track is playable as-is; skip ytsearch
  },
}, connector, nodes, { /* existing Shoukaku options */ });
```

Also render Lavalink `loadType: "error"` messages to the user instead of a
generic "No results found" — InstaLink errors explain exactly why a link
cannot play (e.g. Instagram serving no public stream without login).
