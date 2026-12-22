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
        "<meta\\s+[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR = Pattern.compile(
        "(\\w[\\w:-]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')", Pattern.CASE_INSENSITIVE);
    private static final Pattern TITLE_TAG = Pattern.compile(
        "<title[^>]*>(.*?)</title>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern AUDIO_TAG = Pattern.compile(
        "<(?:audio|video|source)\\s+[^>]*?src\\s*=\\s*(?:\"([^\"]+)\"|'([^']+)')",
        Pattern.CASE_INSENSITIVE);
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

        Matcher meta = META_TAG.matcher(html);
        while (meta.find()) {
            String tag = meta.group();
            String key = attr(tag, "property");
            if (key == null) key = attr(tag, "name");
            String content = attr(tag, "content");
            if (key == null || content == null || content.isBlank()) continue;
            switch (key.toLowerCase()) {
                case "og:audio", "og:audio:url", "og:audio:secure_url",
                     "twitter:player:stream", "og:video", "og:video:url",
                     "og:video:secure_url" -> {
                    if (stream == null) stream = content;
                }
                case "og:title", "twitter:title" -> {
                    if (title == null) title = content;
                }
                case "og:image", "og:image:url", "twitter:image" -> {
                    if (artwork == null) artwork = content;
                }
                case "music:musician", "author", "article:author" -> {
                    if (author == null && !content.startsWith("http")) author = content;
                }
                case "music:duration", "og:audio:duration" -> {
                    if (durationMs == null) durationMs = parseSeconds(content);
                }
                default -> { }
            }
        }

        if (stream == null) {
            Matcher m = JSONLD_CONTENT_URL.matcher(html);
            if (m.find()) stream = unescapeJson(m.group(1));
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
                String candidate = m.group(1) != null ? m.group(1) : m.group(2);
                if (candidate != null && looksLikeAudio(candidate)) {
                    stream = candidate;
                    break;
                }
            }
        }
        if (title == null) {
            Matcher m = TITLE_TAG.matcher(html);
            if (m.find()) title = clean(m.group(1));
        }

        return new PageMetadata(
            resolve(pageUrl, stream), clean(title), clean(author),
            resolve(pageUrl, artwork), durationMs);
    }

    public static boolean looksLikeAudio(String url) {
        String u = url.toLowerCase();
        int q = u.indexOf('?');
        if (q >= 0) u = u.substring(0, q);
        return u.endsWith(".mp3") || u.endsWith(".ogg") || u.endsWith(".oga")
            || u.endsWith(".opus") || u.endsWith(".wav") || u.endsWith(".flac")
            || u.endsWith(".m4a") || u.endsWith(".aac") || u.endsWith(".m3u8")
            || u.endsWith(".pls") || u.endsWith(".m3u");
    }

    static String resolve(URI base, String value) {
        if (value == null || value.isBlank()) return null;
        String v = decodeEntities(value.trim());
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
                return decodeEntities(m.group(2) != null ? m.group(2) : m.group(3));
            }
        }
        return null;
    }

    static String clean(String value) {
        if (value == null) return null;
        String v = decodeEntities(value).replaceAll("\\s+", " ").trim();
        return v.isEmpty() ? null : v;
    }

    static String decodeEntities(String value) {
        if (value == null) return null;
        return value.replace("&amp;", "&").replace("&quot;", "\"")
            .replace("&#39;", "'").replace("&apos;", "'")
            .replace("&lt;", "<").replace("&gt;", ">");
    }

    private static String unescapeJson(String value) {
        return value.replace("\\/", "/").replace("\\\"", "\"").replace("\\\\", "\\");
    }

    private static Long parseSeconds(String value) {
        try {
            return Math.round(Double.parseDouble(value.trim()) * 1000.0);
        } catch (NumberFormatException e) {
            return null;
        }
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
