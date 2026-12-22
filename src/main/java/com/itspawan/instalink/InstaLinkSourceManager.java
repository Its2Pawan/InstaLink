package com.itspawan.instalink;

import com.sedmelluq.discord.lavaplayer.container.MediaContainerDetection;
import com.sedmelluq.discord.lavaplayer.container.MediaContainerDetectionResult;
import com.sedmelluq.discord.lavaplayer.container.MediaContainerDescriptor;
import com.sedmelluq.discord.lavaplayer.container.MediaContainerHints;
import com.sedmelluq.discord.lavaplayer.container.MediaContainerRegistry;
import com.sedmelluq.discord.lavaplayer.player.AudioPlayerManager;
import com.sedmelluq.discord.lavaplayer.source.ProbingAudioSourceManager;
import com.sedmelluq.discord.lavaplayer.tools.FriendlyException;
import com.sedmelluq.discord.lavaplayer.tools.Units;
import com.sedmelluq.discord.lavaplayer.tools.io.HttpClientTools;
import com.sedmelluq.discord.lavaplayer.tools.io.HttpInterface;
import com.sedmelluq.discord.lavaplayer.tools.io.PersistentHttpStream;
import com.sedmelluq.discord.lavaplayer.tools.io.ThreadLocalHttpInterfaceManager;
import com.sedmelluq.discord.lavaplayer.track.AudioItem;
import com.sedmelluq.discord.lavaplayer.track.AudioReference;
import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.sedmelluq.discord.lavaplayer.track.AudioTrackInfo;
import org.apache.http.client.config.RequestConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;

import static com.sedmelluq.discord.lavaplayer.tools.FriendlyException.Severity.COMMON;
import static com.sedmelluq.discord.lavaplayer.tools.FriendlyException.Severity.SUSPICIOUS;

/**
 * InstaLink — link/URL audio source for Lavalink, by Its2Pawan.
 *
 * User pastes a link in Noor (Discord) -&gt; bot sends it to Lavalink
 * loadtracks -&gt; this source resolves metadata + a playable stream:
 *   1. Direct audio files (mp3/ogg/opus/wav/flac/m4a/aac)
 *   2. HLS (.m3u8) and playlist (.m3u/.pls) streams
 *   3. Internet radio streams (icy:// or audio/* content-type, icy-name)
 *   4. Generic web pages publishing og:audio / JSON-LD / &lt;audio&gt; tags
 *
 * YouTube/Spotify/SoundCloud/etc. URLs return null so their own sources
 * handle them. No DRM/paywall/login bypass. SSRF-safe: private/local
 * addresses are blocked on the first URL and on every redirect hop.
 *
 * Registered automatically: Lavalink loads AudioSourceManager beans from
 * plugins before its built-in http source (see Lavalink docs, Plugins).
 */
@Service
public class InstaLinkSourceManager extends ProbingAudioSourceManager {

    private static final Logger log = LoggerFactory.getLogger(InstaLinkSourceManager.class);
    private static final int MAX_PAGE_BYTES = 2 * 1024 * 1024;

    private final InstaLinkConfig config;
    private final ThreadLocalHttpInterfaceManager httpInterfaceManager;
    private final HttpClient httpClient;

    public InstaLinkSourceManager(InstaLinkConfig config) {
        super(MediaContainerRegistry.DEFAULT_REGISTRY);
        this.config = config;
        RequestConfig requestConfig = RequestConfig.custom()
            .setConnectTimeout(config.timeoutMs)
            .setConnectionRequestTimeout(config.timeoutMs)
            .setSocketTimeout(config.timeoutMs)
            .build();
        this.httpInterfaceManager = new ThreadLocalHttpInterfaceManager(
            HttpClientTools.createSharedCookiesHttpBuilder()
                .setUserAgent(config.userAgent)
                .setRedirectStrategy(new HttpClientTools.NoRedirectsStrategy()),
            requestConfig);
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofMillis(config.timeoutMs))
            .followRedirects(HttpClient.Redirect.NEVER) // manual: SSRF-check each hop
            .build();
        log.info("InstaLink source by Its2Pawan enabled={} allowHls={} allowWebPages={} allowPrivateUrls={}",
            config.enabled, config.allowHls, config.allowWebPages, config.allowPrivateUrls);
    }

    @Override
    public String getSourceName() {
        return "instalink";
    }

    public HttpInterface getHttpInterface() {
        return httpInterfaceManager.getInterface();
    }

    @Override
    public AudioItem loadItem(AudioPlayerManager manager, AudioReference reference) {
        if (!config.enabled || reference == null || reference.identifier == null) return null;

        String identifier = reference.identifier.trim();
        if (identifier.toLowerCase(Locale.ROOT).startsWith("instalink:")) {
            identifier = identifier.substring("instalink:".length()).trim();
        }
        String lower = identifier.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")
                && !lower.startsWith("icy://")) {
            return null; // search terms etc. are not ours
        }

        URI uri;
        try {
            uri = UrlSafety.requirePublicHttpUrl(identifier);
        } catch (IllegalArgumentException e) {
            throw new FriendlyException(e.getMessage(), COMMON, null);
        }
        UrlFormat format = UrlFormat.detect(identifier);
        log.info("InstaLink identified URL as {} ({})", format.label(), uri.getHost());
        if (format.delegatedToNativeSource()) {
            return null; // YouTube/Spotify/SoundCloud/... native source handles it better
        }

        InstagramUrl ig = InstagramUrl.parse(identifier);
        if (ig != null && !ig.fetchable()) {
            throw new FriendlyException(ig.preFetchError(), COMMON, null);
        }
        URI fetchUri = ig != null ? ig.canonical() : uri;
        String original = ig != null ? ig.canonical().toString() : identifier;
        try {
            return resolve(fetchUri, original, PageMetadata.empty(), 0, format, false);
        } catch (FriendlyException e) {
            throw e;
        } catch (Exception e) {
            log.warn("InstaLink load failed for {}: {}", identifier, e.toString());
            throw new FriendlyException("InstaLink could not load that link.", SUSPICIOUS, e);
        }
    }

    /**
     * Follow redirects manually (SSRF-checking each hop), then dispatch on
     * content-type: audio/HLS -&gt; probe with Lavaplayer; HTML -&gt; extract
     * og:audio/JSON-LD/&lt;audio&gt; metadata and resolve the stream URL.
     */
    private AudioItem resolve(URI uri, String originalUrl, PageMetadata pageMeta, int depth, UrlFormat format, boolean embedTried)
            throws IOException, InterruptedException {
        if (depth > config.maxRedirects) {
            throw new FriendlyException("Too many redirects.", COMMON, null);
        }
        UrlSafety.requirePublicHttpUrl(uri.toString());

        HttpRequest request = HttpRequest.newBuilder(uri)
            .timeout(Duration.ofMillis(config.timeoutMs))
            .header("User-Agent", config.userAgent)
            .header("Accept", "audio/*, application/vnd.apple.mpegurl, text/html;q=0.8, */*;q=0.5")
            .header("Icy-MetaData", "1")
            .GET()
            .build();
        HttpResponse<InputStream> response =
            httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
        int status = response.statusCode();

        if (status >= 300 && status < 400) {
            String location = response.headers().firstValue("location").orElse(null);
            response.body().close();
            if (location == null) throw new FriendlyException("Redirect without location.", COMMON, null);
            URI next = uri.resolve(location);
            InstagramUrl nextIg = InstagramUrl.parse(next.toString());
            if (nextIg != null) {
                String np = next.getPath() == null ? "" : next.getPath();
                if (np.startsWith("/accounts/login")) {
                    InstagramUrl cur = InstagramUrl.parse(originalUrl);
                    if (cur != null && cur.format().equals("story"))
                        throw new FriendlyException(cur.storyError("login wall"), COMMON, null);
                    throw new FriendlyException("[" + format.label()
                        + "] Instagram login wall de raha hai — bina login ke public stream nahi milta. "
                        + "Direct audio link do.", COMMON, null);
                }
                if (!nextIg.fetchable())
                    throw new FriendlyException(nextIg.preFetchError(), COMMON, null);
                // Share links land here: re-detect final format so embed
                // fallback + error hints match the real media type.
                return resolve(nextIg.canonical(), nextIg.canonical().toString(),
                    pageMeta, depth + 1,
                    new UrlFormat("instagram", nextIg.format(), false), embedTried);
            }
            return resolve(next, originalUrl, pageMeta, depth + 1, format, embedTried);
        }
        if (status == 404 || status == 410) {
            response.body().close();
            InstagramUrl ig404 = InstagramUrl.parse(originalUrl);
            if (ig404 != null && ig404.format().equals("story"))
                throw new FriendlyException(ig404.storyError("HTTP " + status), COMMON, null);
            throw new FriendlyException("[" + format.label() + "] Link nahi mila (HTTP "
                + status + ") — delete/private/expire ho sakta hai, bina login confirm nahi ho sakta. "
                + "Public link check karo.", COMMON, null);
        }
        if (status < 200 || status >= 300) {
            response.body().close();
            if ((status == 401 || status == 403) && !embedTried) {
                AudioItem viaEmbed = tryInstagramEmbed(uri, originalUrl, pageMeta, format);
                if (viaEmbed != null) return viaEmbed;
            }
            InstagramUrl ig403 = InstagramUrl.parse(originalUrl);
            if (ig403 != null && ig403.format().equals("story"))
                throw new FriendlyException(ig403.storyError("HTTP " + status), COMMON, null);
            throw new FriendlyException("[" + format.label() + "] Platform ne HTTP " + status
                + " diya (login/private/rate-limit ho sakta hai) — public link do ya thodi der baad try karo.", COMMON, null);
        }

        String contentType = response.headers().firstValue("content-type")
            .orElse("").toLowerCase(Locale.ROOT);
        String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.ROOT);

        boolean isHls = contentType.contains("mpegurl") || path.endsWith(".m3u8");
        boolean isAudio = contentType.startsWith("audio/") || contentType.startsWith("video/mp4")
            || contentType.startsWith("video/webm")
            || contentType.contains("application/ogg")
            || PageMetadataExtractor.looksLikeAudio(uri.toString());
        boolean isHtml = contentType.contains("text/html")
            || contentType.contains("application/xhtml");

        if (isHls && !config.allowHls) {
            response.body().close();
            throw new FriendlyException("HLS streams are disabled in InstaLink config.", COMMON, null);
        }

        if (isAudio || isHls || (!isHtml && depth > 0)) {
            // Headers may already carry radio metadata.
            String icyName = response.headers().firstValue("icy-name").orElse(null);
            String disposition = response.headers().firstValue("content-disposition").orElse(null);
            response.body().close();
            PageMetadata meta = merge(pageMeta,
                new PageMetadata(null, firstNonBlank(icyName, filenameFromDisposition(disposition)),
                    null, null, null));
            return probeAndBuild(uri, originalUrl, meta, contentType);
        }

        if (isHtml) {
            if (!config.allowWebPages) {
                response.body().close();
                throw new FriendlyException("Web page links are disabled in InstaLink config.", COMMON, null);
            }
            String html = readLimited(response.body(), MAX_PAGE_BYTES);
            PageMetadata meta = merge(PageMetadataExtractor.extract(html, uri), pageMeta);
            if (meta.streamUrl() == null) {
                if (!embedTried) {
                    AudioItem viaEmbed = tryInstagramEmbed(uri, originalUrl, meta, format);
                    if (viaEmbed != null) return viaEmbed;
                }
                // Public page served metadata but no playable stream (verified
                // 2026-12-22: Instagram reel page+embed expose og:title/image
                // only, no og:video/video_url without login). Never fake a track.
                InstagramUrl igMeta = InstagramUrl.parse(originalUrl);
                if (igMeta != null && igMeta.format().equals("story")) {
                    String t = meta.title();
                    throw new FriendlyException(igMeta.storyError(
                        t != null && !t.toLowerCase(Locale.ROOT).contains("login")
                            ? "title mila: " + t : null), COMMON, null);
                }
                String noun = switch (format.format()) {
                    case "reel" -> "reel"; case "post" -> "post"; case "tv" -> "video";
                    case "story" -> "story"; default -> "link";
                };
                String hint = switch (format.platform()) {
                    case "instagram" -> "Instagram is public link ka audio stream bina login ke "
                        + "public page/embed me deta hi nahi (sirf title/thumbnail milta hai) — "
                        + "isliye ye " + noun + " Noor me nahi baj sakti. Direct audio link do.";
                    case "facebook", "tiktok", "x", "reddit", "dailymotion" ->
                        format.platform() + " ne public stream nahi diya (login/private/blocked ho sakta hai).";
                    default -> "No playable audio found on that page (no og:audio/og:video/audio tag).";
                };
                throw new FriendlyException(
                    "[" + format.label() + "] " + hint
                        + (meta.title() != null ? " Title mila: " + meta.title() : ""), COMMON, null);
            }
            URI streamUri;
            try {
                streamUri = UrlSafety.requirePublicHttpUrl(meta.streamUrl());
            } catch (IllegalArgumentException e) {
                throw new FriendlyException(e.getMessage(), COMMON, null);
            }
            if (UrlFormat.detect(meta.streamUrl()).delegatedToNativeSource())
                throw new FriendlyException("[" + format.label()
                    + "] Page ke andar doosre platform ka stream hai — original link seedha do.", COMMON, null);
            return resolve(streamUri, originalUrl, meta, depth + 1, format, embedTried);
        }

        response.body().close();
        throw new FriendlyException("That link is not audio or a web page with audio.", COMMON, null);
    }

    static URI canonical(URI uri, UrlFormat format) {
        InstagramUrl ig = InstagramUrl.parse(uri.toString());
        return ig != null ? ig.canonical() : uri;
    }

    /** Public Instagram embed page fallback (no login/cookies). Null if N/A or no stream. */
    private AudioItem tryInstagramEmbed(URI uri, String originalUrl, PageMetadata meta, UrlFormat format)
            throws IOException, InterruptedException {
        if (!config.instagramEmbedFallback || !"instagram".equals(format.platform())) return null;
        InstagramUrl ig = InstagramUrl.parse(originalUrl);
        if (ig == null) ig = InstagramUrl.parse(uri.toString());
        String kind = ig != null ? ig.embedKind() : null;
        if (kind == null || ig.code() == null) return null;
        String code = ig.code();
        URI embed = URI.create("https://www.instagram.com/" + kind + "/" + code + "/embed/");
        log.info("InstaLink trying public Instagram embed fallback for {}", format.label());
        try {
            return resolve(embed, originalUrl, meta, 0, format, true);
        } catch (FriendlyException e) {
            log.info("InstaLink embed fallback gave no stream: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Probe the stream with Lavaplayer's container registry (mp3/ogg/flac/
     * wav/m4a/HLS/playlist...) to get real duration + tag metadata, then
     * merge page metadata on top (page title/artwork win when present).
     */
    private AudioItem probeAndBuild(URI streamUri, String originalUrl,
                                    PageMetadata meta, String contentType) {
        MediaContainerDetectionResult result;
        try (HttpInterface httpInterface = getHttpInterface();
             PersistentHttpStream stream = new PersistentHttpStream(
                 httpInterface, streamUri, Units.CONTENT_LENGTH_UNKNOWN)) {
            int status = stream.checkStatusCode();
            String redirect = HttpClientTools.getRedirectLocation(
                streamUri.toString(), stream.getCurrentResponse());
            if (redirect != null) {
                URI next = streamUri.resolve(redirect);
                UrlSafety.requirePublicHttpUrl(next.toString());
                return resolve(next, originalUrl, meta, 1, UrlFormat.detect(next.toString()), true);
            }
            if (!HttpClientTools.isSuccessWithContent(status)) {
                throw new FriendlyException("Stream returned HTTP " + status + ".", COMMON, null);
            }
            MediaContainerHints hints = MediaContainerHints.from(
                contentType.isBlank()
                    ? HttpClientTools.getHeaderValue(stream.getCurrentResponse(), "Content-Type")
                    : contentType,
                null);
            result = new MediaContainerDetection(
                containerRegistry, new AudioReference(streamUri.toString(), meta.title()),
                stream, hints).detectContainer();
        } catch (FriendlyException e) {
            throw e;
        } catch (Exception e) {
            throw new FriendlyException("Connecting to the stream failed.", SUSPICIOUS, e);
        }

        if (result == null || !result.isContainerDetected()) {
            if (result != null && result.isReference()) {
                URI next = streamUri.resolve(result.getReference().identifier);
                UrlSafety.requirePublicHttpUrl(next.toString());
                try {
                    return resolve(next, originalUrl, meta, 1, UrlFormat.detect(next.toString()), true);
                } catch (Exception e) {
                    throw new FriendlyException("Playlist entry could not be loaded.", SUSPICIOUS, e);
                }
            }
            throw new FriendlyException("Unsupported audio format at that link.", COMMON, null);
        }

        AudioTrackInfo probed = result.getTrackInfo();
        // Consistent length/isStream pair (v1.0.4): probed finite duration
        // wins, page duration only as fallback; live/unknown => stream with
        // DURATION_UNKNOWN. Never length<=0 or MAX_VALUE with isStream=false
        // (clients like Kazagumo treat length 0 as not-ready and mirror to
        // ytsearch; a fake finite length corrupts progress/seek).
        boolean probedFinite = probed.length > 0
            && probed.length != Long.MAX_VALUE;
        boolean metaFinite = meta.durationMs() != null && meta.durationMs() > 0;
        boolean isStream = probed.isStream || (!probedFinite && !metaFinite);
        long length = isStream ? Long.MAX_VALUE
            : (probedFinite ? probed.length : meta.durationMs());

        // Defaults applied AFTER firstNonBlank: it rejects the Lavaplayer
        // sentinels "Unknown title"/"Unknown artist", so passing them as
        // candidates returned null -> encodeTrack writeUTF NPE (v1.0.2 bug).
        // title/author/identifier are writeUTF (null-unsafe); uri/artworkUrl/
        // isrc are writeNullableText (null-safe, keep null when unknown).
        String title = firstNonBlank(meta.title(), probed.title, titleFromUrl(streamUri));
        String author = firstNonBlank(meta.author(), probed.author);
        AudioTrackInfo info = new AudioTrackInfo(
            title != null ? title : "Unknown title",
            author != null ? author : "Unknown artist",
            length,
            streamUri.toString(),          // identifier = playable stream
            isStream,
            firstNonBlank(originalUrl, streamUri.toString()),
            firstNonBlank(meta.artworkUrl(), probed.artworkUrl),
            probed.isrc);
        return new InstaLinkTrack(info, result.getContainerDescriptor(), this);
    }

    @Override
    protected AudioTrack createTrack(AudioTrackInfo trackInfo,
                                     MediaContainerDescriptor containerDescriptor) {
        return new InstaLinkTrack(trackInfo, containerDescriptor, this);
    }

    @Override
    public boolean isTrackEncodable(AudioTrack track) {
        return true;
    }

    @Override
    public void encodeTrack(AudioTrack track, DataOutput output) throws IOException {
        encodeTrackFactory(((InstaLinkTrack) track).getContainerDescriptor(), output);
    }

    @Override
    public AudioTrack decodeTrack(AudioTrackInfo trackInfo, DataInput input) throws IOException {
        MediaContainerDescriptor descriptor = decodeTrackFactory(input);
        return descriptor == null ? null : new InstaLinkTrack(trackInfo, descriptor, this);
    }

    @Override
    public void shutdown() {
        // Nothing to shut down; http interfaces are thread-local.
    }

    // ---- helpers ----

    private static PageMetadata merge(PageMetadata primary, PageMetadata fallback) {
        return new PageMetadata(
            firstNonBlank(primary.streamUrl(), fallback.streamUrl()),
            firstNonBlank(primary.title(), fallback.title()),
            firstNonBlank(primary.author(), fallback.author()),
            firstNonBlank(primary.artworkUrl(), fallback.artworkUrl()),
            primary.durationMs() != null ? primary.durationMs() : fallback.durationMs());
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()
                    && !v.equals(MediaContainerDetection.UNKNOWN_TITLE)
                    && !v.equals(MediaContainerDetection.UNKNOWN_ARTIST)) {
                return v.trim();
            }
        }
        return null;
    }

    private static String titleFromUrl(URI uri) {
        String path = uri.getPath() == null ? "" : uri.getPath();
        String name = path.substring(path.lastIndexOf('/') + 1);
        name = URLDecoder.decode(name, StandardCharsets.UTF_8);
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        name = name.replaceAll("[-_]+", " ").trim();
        return name.isEmpty() ? uri.getHost() : name;
    }

    private static String filenameFromDisposition(String disposition) {
        if (disposition == null) return null;
        int i = disposition.toLowerCase(Locale.ROOT).indexOf("filename=");
        if (i < 0) return null;
        String name = disposition.substring(i + "filename=".length())
            .replace("\"", "").trim();
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        return name.isBlank() ? null : name;
    }

    private static String readLimited(InputStream in, int maxBytes) throws IOException {
        try (in) {
            byte[] buffer = in.readNBytes(maxBytes);
            return new String(buffer, StandardCharsets.UTF_8);
        }
    }
}
