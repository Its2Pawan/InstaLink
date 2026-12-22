package com.itspawan.instalink;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Preset parser for every Instagram URL format a user can paste (v1.0.5).
 *
 * Detected formats: reel, post, tv, story, story-tray, highlight, profile,
 * share, audio-page, page. Canonical form is always
 * https://www.instagram.com/<path>/ with query/fragment (igsh, utm_*, ...)
 * stripped — identity lives in the path; shortcode case is preserved,
 * username lowercased.
 *
 * Story/highlight/profile have no legitimate public playable stream without
 * login (official embed/oEmbed do not support stories). They are identified
 * here so the source can try the public page once (story) or return an
 * honest error with metadata — never a fake track. No login/cookie/DRM
 * bypass anywhere.
 *
 * Author: Its2Pawan
 */
public record InstagramUrl(String format, String username, String code, URI canonical) {

    private static final String USER = "[A-Za-z0-9._]{1,30}";
    private static final String CODE = "[A-Za-z0-9_-]+";
    private static final Pattern AUDIO =
        Pattern.compile("^/reels/audio/(\\d+)/?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern MEDIA = Pattern.compile(
        "^/(?:(" + USER + ")/)?(reel|reels|p|tv)/(" + CODE + ")(?:/embed(?:/captioned)?)?/?$",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern HIGHLIGHT = Pattern.compile(
        "^/(?:stories/highlights/(\\d+)|s/([A-Za-z0-9_=-]+))/?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern STORY = Pattern.compile(
        "^/(?:stories|story)/(" + USER + ")(?:/(\\d+))?/?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern SHARE = Pattern.compile(
        "^/share/(?:(reel|reels|p|tv)/)?(" + CODE + ")/?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern PROFILE = Pattern.compile(
        "^/(" + USER + ")(?:/(?:reels|tagged|saved|channel))?/?$");
    private static final Set<String> RESERVED = Set.of(
        "explore", "accounts", "direct", "reel", "reels", "p", "tv", "stories",
        "story", "share", "s", "audio", "about", "developer", "legal", "privacy",
        "terms", "help", "api", "graphql", "web", "static", "favicon.ico");

    public String label() { return "instagram/" + format; }

    /** True when a public page fetch is worth trying for a stream. */
    public boolean fetchable() {
        return switch (format) {
            case "reel", "post", "tv", "story", "share" -> true;
            default -> false;
        };
    }

    /** Embed kind for the public embed fallback, or null (story etc. unsupported). */
    public String embedKind() {
        return switch (format) {
            case "reel" -> "reel";
            case "post" -> "p";
            case "tv" -> "tv";
            default -> null;
        };
    }

    /** Honest pre-fetch error for non-fetchable formats, or null. */
    public String preFetchError() {
        return switch (format) {
            case "profile" -> "[" + label() + "] Ye @" + username
                + " ki profile link hai — profile me koi ek playable audio/video nahi hota. "
                + "Us reel ya post ki direct link do (instagram.com/reel/... ya instagram.com/p/...).";
            case "highlight" -> "[" + label() + "] Highlight kai stories ka collection hai, "
                + "ek playable audio nahi — bina login ke iska public stream bhi nahi milta. "
                + "Reel/post ya direct audio link do.";
            case "story-tray" -> "[" + label() + "] Ye @" + username
                + " ki story tray link hai, specific story nahi — aur stories bina login ke "
                + "public stream nahi deti. Reel/post ya direct audio link do.";
            case "audio-page" -> "[" + label() + "] Ye Instagram audio/song page hai "
                + "(kai reels ki list), ek playable track nahi. Specific reel ki link do.";
            case "page" -> "[" + label() + "] Ye Instagram media link nahi hai — "
                + "reel/post/tv ki direct link do.";
            default -> null;
        };
    }

    /** Story-specific honest error with metadata (username + story id). */
    public String storyError(String detail) {
        String who = username != null ? "@" + username + " ki story" : "Ye story";
        String id = code != null ? " (ID " + code + ")" : "";
        return "[" + label() + "] " + who + id
            + " bina login ke public stream nahi deti — story expire (24h)/private/"
            + "login-only ho sakti hai, bina login confirm nahi ho sakta."
            + (detail != null ? " (" + detail + ")" : "")
            + " Reel/post ya direct audio link do.";
    }

    public static boolean isInstagramHost(String host) {
        return host != null && (host.equals("instagram.com") || host.endsWith(".instagram.com")
            || host.equals("instagr.am") || host.endsWith(".instagr.am"));
    }

    /** Parse any Instagram URL, or null when host is not Instagram. */
    public static InstagramUrl parse(String rawUrl) {
        URI uri;
        try { uri = new URI(rawUrl.trim()); } catch (Exception e) { return null; }
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (!isInstagramHost(host)) return null;

        // l.instagram.com/?u=<target> link shim: unwrap to the real target.
        if (host.startsWith("l.") && uri.getRawQuery() != null) {
            for (String pair : uri.getRawQuery().split("&")) {
                if (pair.startsWith("u=")) {
                    String target = URLDecoder.decode(pair.substring(2), StandardCharsets.UTF_8);
                    InstagramUrl inner = parse(target);
                    if (inner != null) return inner;
                }
            }
            return new InstagramUrl("page", null, null, canon("/"));
        }

        String path = uri.getPath() == null ? "/" : uri.getPath();
        Matcher m;
        if ((m = AUDIO.matcher(path)).matches())
            return new InstagramUrl("audio-page", null, m.group(1), canon(path));
        if ((m = HIGHLIGHT.matcher(path)).matches()) {
            String id = m.group(1) != null ? m.group(1) : m.group(2);
            return new InstagramUrl("highlight", null, id,
                canon("/stories/highlights/" + id + "/"));
        }
        if ((m = STORY.matcher(path)).matches()
                && !RESERVED.contains(m.group(1).toLowerCase(Locale.ROOT))) {
            String user = m.group(1).toLowerCase(Locale.ROOT);
            String id = m.group(2);
            if (id == null)
                return new InstagramUrl("story-tray", user, null, canon("/stories/" + user + "/"));
            return new InstagramUrl("story", user, id,
                canon("/stories/" + user + "/" + id + "/"));
        }
        if ((m = SHARE.matcher(path)).matches()) {
            String kind = m.group(1) == null ? "" : m.group(1).toLowerCase(Locale.ROOT) + "/";
            return new InstagramUrl("share", null, m.group(2), canon("/share/" + kind + m.group(2) + "/"));
        }
        if ((m = MEDIA.matcher(path)).matches()
                && (m.group(1) == null
                    || !RESERVED.contains(m.group(1).toLowerCase(Locale.ROOT)))) {
            String kind = switch (m.group(2).toLowerCase(Locale.ROOT)) {
                case "reel", "reels" -> "reel";
                case "p" -> "post";
                default -> "tv";
            };
            String seg = kind.equals("post") ? "p" : kind;
            String user = m.group(1) == null ? null : m.group(1).toLowerCase(Locale.ROOT);
            return new InstagramUrl(kind, user, m.group(3),
                canon("/" + seg + "/" + m.group(3) + "/"));
        }
        if ((m = PROFILE.matcher(path)).matches()
                && validUsername(m.group(1))
                && !RESERVED.contains(m.group(1).toLowerCase(Locale.ROOT))) {
            String user = m.group(1).toLowerCase(Locale.ROOT);
            return new InstagramUrl("profile", user, null, canon("/" + user + "/"));
        }
        return new InstagramUrl("page", null, null, canon(path.endsWith("/") ? path : path + "/"));
    }

    private static boolean validUsername(String u) {
        return !u.startsWith(".") && !u.endsWith(".") && !u.contains("..");
    }

    private static URI canon(String path) {
        return URI.create("https://www.instagram.com" + path);
    }
}
