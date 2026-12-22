package com.itspawan.instalink;

import java.net.URI;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts a playable stream URL + metadata from a generic web page using
 * only public, machine-readable markup the page itself publishes:
 * OpenGraph (og:audio / og:title / og:image), twitter:player:stream,
 * JSON-LD (AudioObject / MusicRecording contentUrl), and plain
 * &lt;audio src&gt; / &lt;source src&gt; tags.
 *
 * It does not bypass DRM, paywalls or logins, and does not scrape
 * YouTube/Spotify (those URLs are delegated to their own sources).
 *
 * Author: Its2Pawan
 */
public final class PageMetadataExtractor {

    private static final Pattern META_TAG = Pattern.compile(
        "<meta\\b(?:[^>\"']|\"[^\"]*\"|'[^']*')*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR = Pattern.compile(
        "(\\w[\\w:-]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'=<>`]+))", Pattern.CASE_INSENSITIVE);
    private static final Pattern TITLE_TAG = Pattern.compile(
        "<title[^>]*>(.*?)</title>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern AUDIO_TAG = Pattern.compile(
        "<(?:audio|video|source)\\b(?:[^>\"']|\"[^\"]*\"|'[^']*')*?\\ssrc\\s*=\\s*"
            + "(?:\"([^\"]+)\"|'([^']+)'|([^\\s\"'=<>`]+))",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern JSON_STREAM = Pattern.compile(
        "\"(?:audio_url|video_url|videoUrl|playable_url_quality_hd|playable_url"
            + "|browser_native_hd_url|browser_native_sd_url)\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])+)\"",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern VIDEO_VERSIONS_URL = Pattern.compile(
        "\"video_versions\"\\s*:\\s*\\[\\s*\\{[^}]*?\"url\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])+)\"",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern ENTITY = Pattern.compile(
        "&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z][a-zA-Z0-9]+);");
    private static final Pattern JSON_ESCAPE = Pattern.compile(
        "\\\\(?:u([0-9a-fA-F]{4})|(.))", Pattern.DOTALL);
    private static final Pattern JSONLD_CONTENT_URL = Pattern.compile(
        "\"contentUrl\"\\s*:\\s*\"([^\"]+)\"", Pattern.CASE_INSENSITIVE);
    private static final Pattern JSONLD_NAME = Pattern.compile(
        "\"(?:name|headline)\"\\s*:\\s*\"([^\"]+)\"", Pattern.CASE_INSENSITIVE);
    private static final Pattern JSONLD_DURATION = Pattern.compile(
        "\"duration\"\\s*:\\s*\"(P[^\"]+)\"", Pattern.CASE_INSENSITIVE);
    private static final Pattern ISO_DURATION = Pattern.compile(
        "P(?:(\\d+)D)?T?(?:(\\d+)H)?(?:(\\d+)M)?(?:([\\d.]+)S)?");

    private PageMetadataExtractor() {
    }

    public static PageMetadata extract(String html, URI pageUrl) {
        if (html == null || html.isBlank()) return PageMetadata.empty();

        String stream = null, title = null, author = null, artwork = null;
        Long durationMs = null;
        java.util.Map<String,String> streams = new java.util.HashMap<>();

        Matcher meta = META_TAG.matcher(html);
        while (meta.find()) {
            String tag = meta.group();
            String key = attr(tag, "property");
            if (key == null) key = attr(tag, "name");
            if (key == null) key = attr(tag, "itemprop");
            String content = attr(tag, "content");
            if (key == null || content == null || content.isBlank()) continue;
            switch (key.trim().toLowerCase(java.util.Locale.ROOT)) {
                case "og:audio", "og:audio:url", "og:audio:secure_url",
                     "twitter:player:stream", "og:video", "og:video:url",
                     "og:video:secure_url", "contenturl" -> {
                    streams.putIfAbsent(key.trim().toLowerCase(java.util.Locale.ROOT), content);
                }
                case "og:title", "twitter:title" -> {
                    if (title == null) title = content;
                }
                case "og:image", "og:image:url", "og:image:secure_url",
                     "twitter:image", "twitter:image:src" -> {
                    if (artwork == null) artwork = content;
                }
                case "music:musician", "author", "article:author" -> {
                    if (author == null && !content.startsWith("http")) author = content;
                }
                case "music:duration", "og:audio:duration", "og:video:duration", "video:duration" -> {
                    if (durationMs == null) durationMs = parseSeconds(content);
                }
                default -> { }
            }
        }

        for (String k : java.util.List.of("og:audio:secure_url","og:audio","og:audio:url",
                "twitter:player:stream","og:video:secure_url","og:video","og:video:url","contenturl")) {
            String v = streams.get(k);
            if (v != null && !v.startsWith("blob:") && !v.startsWith("data:")) { stream = v; break; }
        }
        if (stream == null) {
            Matcher m = JSONLD_CONTENT_URL.matcher(html);
            if (m.find() && usableStreamCandidate(unescapeJson(m.group(1))))
                stream = unescapeJson(m.group(1));
        }
        if (stream == null) {
            for (Pattern pat : java.util.List.of(VIDEO_VERSIONS_URL, JSON_STREAM)) {
                Matcher m = pat.matcher(html);
                if (m.find() && usableStreamCandidate(unescapeJson(m.group(1)))) {
                    stream = unescapeJson(m.group(1)); break;
                }
            }
        }
        if (stream == null && html.contains("&quot;")) {
            String decoded = decodeEntities(html);
            for (Pattern pat : java.util.List.of(VIDEO_VERSIONS_URL, JSON_STREAM)) {
                Matcher m = pat.matcher(decoded);
                if (m.find()) { stream = unescapeJson(m.group(1)); break; }
            }
        }
        if (title == null) {
            Matcher m = JSONLD_NAME.matcher(html);
            if (m.find()) title = unescapeJson(m.group(1));
        }
        if (durationMs == null) {
            Matcher m = JSONLD_DURATION.matcher(html);
            if (m.find()) durationMs = parseIsoDuration(m.group(1));
        }
        if (stream == null) {
            Matcher m = AUDIO_TAG.matcher(html);
            while (m.find()) {
                String candidate = m.group(1) != null ? m.group(1)
                    : m.group(2) != null ? m.group(2) : m.group(3);
                if (candidate != null && looksLikeMedia(candidate)) {
                    stream = candidate;
                    break;
                }
            }
        }
        if (author == null && title != null) {
            // Instagram og:title: "Name (@username) \u2022 Instagram reel"
            Matcher m = Pattern.compile("\\(@([A-Za-z0-9._]+)\\)").matcher(title);
            if (m.find()) author = m.group(1);
        }
        if (title == null) {
            Matcher m = TITLE_TAG.matcher(html);
            if (m.find()) title = clean(decodeEntities(m.group(1)));
        }

        return new PageMetadata(
            resolve(pageUrl, stream), clean(title), clean(author),
            resolve(pageUrl, artwork), durationMs);
    }

    public static boolean looksLikeAudio(String url) {
        String u = url.toLowerCase(java.util.Locale.ROOT);
        int q = u.indexOf('?'); if (q >= 0) u = u.substring(0, q);
        int f = u.indexOf('#'); if (f >= 0) u = u.substring(0, f);
        return u.endsWith(".mp3") || u.endsWith(".ogg") || u.endsWith(".oga")
            || u.endsWith(".opus") || u.endsWith(".wav") || u.endsWith(".flac")
            || u.endsWith(".m4a") || u.endsWith(".aac") || u.endsWith(".m3u8")
            || u.endsWith(".pls") || u.endsWith(".m3u");
    }
    public static boolean looksLikeMedia(String url) {
        String u = url.toLowerCase(java.util.Locale.ROOT);
        int q = u.indexOf('?'); if (q >= 0) u = u.substring(0, q);
        int f = u.indexOf('#'); if (f >= 0) u = u.substring(0, f);
        return looksLikeAudio(url) || u.endsWith(".mp4") || u.endsWith(".webm")
            || u.endsWith(".m4v") || u.endsWith(".mov");
    }

    static String resolve(URI base, String value) {
        if (value == null || value.isBlank()) return null;
        String v = value.trim(); // already decoded once at extraction
        try {
            return base.resolve(v).toString();
        } catch (Exception e) {
            return v;
        }
    }

    private static String attr(String tag, String name) {
        Matcher m = ATTR.matcher(tag);
        while (m.find()) {
            if (m.group(1).equalsIgnoreCase(name)) {
                String v = m.group(2) != null ? m.group(2)
                    : m.group(3) != null ? m.group(3) : m.group(4);
                return decodeEntities(v);
            }
        }
        return null;
    }

    static String clean(String value) {
        if (value == null) return null;
        String v = value.replaceAll("\\s+", " ").trim();
        return v.isEmpty() ? null : v;
    }

    static String decodeEntities(String value) {
        if (value == null) return null;
        Matcher m = ENTITY.matcher(value);
        StringBuilder out = new StringBuilder(value.length());
        while (m.find()) {
            String body = m.group(1); String rep;
            try {
                rep = body.startsWith("#x") || body.startsWith("#X")
                    ? Character.toString(Integer.parseInt(body.substring(2), 16))
                    : body.startsWith("#")
                    ? Character.toString(Integer.parseInt(body.substring(1)))
                    : switch (body.toLowerCase(java.util.Locale.ROOT)) {
                        case "amp" -> "&"; case "lt" -> "<"; case "gt" -> ">";
                        case "quot" -> "\""; case "apos" -> "'"; case "nbsp" -> " ";
                        case "hellip" -> "\u2026"; case "mdash" -> "\u2014";
                        case "ndash" -> "\u2013"; case "rsquo" -> "\u2019";
                        case "lsquo" -> "\u2018"; case "ldquo" -> "\u201c";
                        case "rdquo" -> "\u201d"; case "copy" -> "\u00a9";
                        default -> m.group();
                    };
            } catch (IllegalArgumentException e) { rep = m.group(); }
            m.appendReplacement(out, Matcher.quoteReplacement(rep));
        }
        return m.appendTail(out).toString();
    }

    private static String unescapeJson(String value) {
        Matcher m = JSON_ESCAPE.matcher(value);
        StringBuilder out = new StringBuilder(value.length());
        while (m.find()) {
            String rep = m.group(1) != null
                ? String.valueOf((char) Integer.parseInt(m.group(1), 16))
                : switch (m.group(2)) {
                    case "n" -> "\n"; case "t" -> "\t"; case "r" -> "\r";
                    case "b" -> "\b"; case "f" -> "\f";
                    default -> m.group(2);
                };
            m.appendReplacement(out, Matcher.quoteReplacement(rep));
        }
        return m.appendTail(out).toString();
    }

    private static Long parseSeconds(String value) {
        try {
            double s = Double.parseDouble(value.trim());
            if (!Double.isFinite(s) || s <= 0) return null;
            return Math.round(s * 1000.0);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Only http(s) or relative candidates; blob:/data:/javascript: never playable here. */
    static boolean usableStreamCandidate(String v) {
        if (v == null || v.isBlank()) return false;
        String u = v.trim().toLowerCase(java.util.Locale.ROOT);
        return !(u.startsWith("blob:") || u.startsWith("data:")
            || u.startsWith("javascript:"));
    }

    static Long parseIsoDuration(String value) {
        Matcher m = ISO_DURATION.matcher(value);
        if (!m.matches()) return null;
        long days = num(m.group(1)), hours = num(m.group(2)), minutes = num(m.group(3));
        double seconds = m.group(4) == null ? 0 : Double.parseDouble(m.group(4));
        long total = (((days * 24 + hours) * 60 + minutes) * 60_000L)
            + Math.round(seconds * 1000.0);
        return total > 0 ? total : null;
    }

    private static long num(String value) {
        return value == null ? 0 : Long.parseLong(value);
    }
}
