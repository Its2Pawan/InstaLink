package com.itspawan.instalink;

import java.net.URI;
import java.util.Locale;

/**
 * Self-identification of any URL a user pastes (default query = only URL).
 * Detects platform + format from the URL pattern alone, e.g.
 * Instagram reel/post/story/tv/highlight, Facebook video/reel/watch,
 * TikTok video, X status, Reddit post, Dailymotion video, direct audio,
 * HLS, radio, generic webpage.
 *
 * Author: Its2Pawan
 */
public record UrlFormat(String platform, String format, boolean delegatedToNativeSource) {

    public String label() {
        return platform + "/" + format;
    }

    public static UrlFormat detect(String rawUrl) {
        URI uri;
        try {
            uri = new URI(rawUrl.trim());
        } catch (Exception e) {
            return new UrlFormat("unknown", "invalid", false);
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.ROOT);

        if (scheme.equals("icy")) return new UrlFormat("radio", "icy-stream", false);
        if (path.endsWith(".m3u8")) return new UrlFormat("hls", "hls-stream", false);
        if (path.endsWith(".m3u") || path.endsWith(".pls"))
            return new UrlFormat("playlist", "playlist", false);
        if (PageMetadataExtractor.looksLikeAudio(rawUrl))
            return new UrlFormat("direct", "audio-file", false);

        if (hostEquals(host, "instagram.com")) {
            if (path.startsWith("/reel/") || path.startsWith("/reels/"))
                return new UrlFormat("instagram", "reel", false);
            if (path.startsWith("/p/")) return new UrlFormat("instagram", "post", false);
            if (path.startsWith("/stories/highlights/") || path.contains("/highlights/"))
                return new UrlFormat("instagram", "highlight", false);
            if (path.startsWith("/stories/")) return new UrlFormat("instagram", "story", false);
            if (path.startsWith("/tv/")) return new UrlFormat("instagram", "tv", false);
            return new UrlFormat("instagram", "page", false);
        }
        if (hostEquals(host, "facebook.com") || hostEquals(host, "fb.watch")
                || hostEquals(host, "fb.com")) {
            if (path.contains("/reel/") || path.contains("/reels/"))
                return new UrlFormat("facebook", "reel", false);
            if (path.contains("/videos/") || path.startsWith("/watch")
                    || hostEquals(host, "fb.watch"))
                return new UrlFormat("facebook", "video", false);
            if (path.contains("/stories/")) return new UrlFormat("facebook", "story", false);
            return new UrlFormat("facebook", "page", false);
        }
        if (hostEquals(host, "tiktok.com")) {
            if (path.contains("/video/")) return new UrlFormat("tiktok", "video", false);
            if (host.startsWith("vm.") || host.startsWith("vt."))
                return new UrlFormat("tiktok", "short-link", false);
            return new UrlFormat("tiktok", "page", false);
        }
        if (hostEquals(host, "x.com") || hostEquals(host, "twitter.com")) {
            if (path.contains("/status/")) return new UrlFormat("x", "status", false);
            return new UrlFormat("x", "page", false);
        }
        if (hostEquals(host, "reddit.com") || hostEquals(host, "redd.it")) {
            if (path.contains("/comments/") || hostEquals(host, "redd.it"))
                return new UrlFormat("reddit", "post", false);
            return new UrlFormat("reddit", "page", false);
        }
        if (hostEquals(host, "dailymotion.com") || hostEquals(host, "dai.ly")) {
            if (path.startsWith("/video/") || hostEquals(host, "dai.ly"))
                return new UrlFormat("dailymotion", "video", false);
            return new UrlFormat("dailymotion", "page", false);
        }
        // Platforms with a better native Lavalink/Lavaplayer source:
        // identified here, then delegated (return null in loadItem).
        if (hostEquals(host, "youtube.com") || hostEquals(host, "youtu.be"))
            return new UrlFormat("youtube", path.contains("/shorts/") ? "short" : "video", true);
        if (hostEquals(host, "spotify.com"))
            return new UrlFormat("spotify", "track", true);
        if (hostEquals(host, "soundcloud.com"))
            return new UrlFormat("soundcloud", "track", true);
        if (hostEquals(host, "twitch.tv"))
            return new UrlFormat("twitch", path.contains("/clip/") ? "clip" : "stream", true);
        if (hostEquals(host, "vimeo.com"))
            return new UrlFormat("vimeo", "video", true);
        if (hostEquals(host, "bandcamp.com"))
            return new UrlFormat("bandcamp", "track", true);
        if (hostEquals(host, "nicovideo.jp"))
            return new UrlFormat("niconico", "video", true);

        return new UrlFormat("web", "webpage", false);
    }

    private static boolean hostEquals(String host, String domain) {
        return host.equals(domain) || host.endsWith("." + domain);
    }
}
