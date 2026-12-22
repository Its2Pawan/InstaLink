package com.itspawan.instalink;

import java.net.URI;

/** Plain-main tests (no JUnit needed): java -cp ... com.itspawan.instalink.InstaLinkTest */
public class InstaLinkTest {

    private static int passed = 0, failed = 0;

    private static void check(String name, Object actual, Object expected) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        System.out.println((ok ? "PASS " : "FAIL ") + name
            + (ok ? "" : " expected=" + expected + " actual=" + actual));
        if (ok) passed++; else failed++;
    }

    private static void checkThrows(String name, Runnable r) {
        try {
            r.run();
            System.out.println("FAIL " + name + " (no exception)");
            failed++;
        } catch (IllegalArgumentException e) {
            System.out.println("PASS " + name + " (" + e.getMessage() + ")");
            passed++;
        }
    }

    public static void main(String[] args) {
        // --- og:audio page ---
        String og = """
            <html><head>
            <meta property="og:title" content="My Song &amp; More">
            <meta property="og:image" content="/cover.jpg">
            <meta property="og:audio" content="https://cdn.example.com/song.mp3">
            <meta property="music:duration" content="213">
            </head></html>""";
        PageMetadata m = PageMetadataExtractor.extract(og, URI.create("https://example.com/track/1"));
        check("og stream", m.streamUrl(), "https://cdn.example.com/song.mp3");
        check("og title", m.title(), "My Song & More");
        check("og artwork resolved", m.artworkUrl(), "https://example.com/cover.jpg");
        check("og duration", m.durationMs(), 213_000L);

        // --- JSON-LD page ---
        String jsonld = """
            <script type="application/ld+json">
            {"@type":"AudioObject","name":"Podcast Ep 1",
             "contentUrl":"https:\\/\\/media.example.com\\/ep1.m4a","duration":"PT32M10S"}
            </script>""";
        m = PageMetadataExtractor.extract(jsonld, URI.create("https://example.com/ep1"));
        check("jsonld stream", m.streamUrl(), "https://media.example.com/ep1.m4a");
        check("jsonld title", m.title(), "Podcast Ep 1");
        check("jsonld duration", m.durationMs(), 1_930_000L);

        // --- audio tag page, relative src ---
        String audioTag = "<title>Radio Page</title><audio controls src=\"stream/live.m3u8\"></audio>";
        m = PageMetadataExtractor.extract(audioTag, URI.create("https://radio.example.com/listen/"));
        check("audio tag stream", m.streamUrl(), "https://radio.example.com/listen/stream/live.m3u8");
        check("title tag", m.title(), "Radio Page");

        // --- no audio on page ---
        m = PageMetadataExtractor.extract("<title>Blog</title><p>hi</p>",
            URI.create("https://example.com/blog"));
        check("no stream", m.streamUrl(), null);

        // --- SSRF guard ---
        checkThrows("block localhost", () -> UrlSafety.requirePublicHttpUrl("http://localhost:2333/x.mp3"));
        checkThrows("block 127.0.0.1", () -> UrlSafety.requirePublicHttpUrl("http://127.0.0.1/x.mp3"));
        checkThrows("block private 192.168", () -> UrlSafety.requirePublicHttpUrl("http://192.168.1.1/x.mp3"));
        checkThrows("block metadata IP", () -> UrlSafety.requirePublicHttpUrl("http://169.254.169.254/latest/meta-data/"));
        checkThrows("block file scheme", () -> UrlSafety.requirePublicHttpUrl("file:///etc/passwd"));
        check("allow public", UrlSafety.requirePublicHttpUrl("https://example.com/song.mp3").getHost(),
            "example.com");
        check("icy converted", UrlSafety.requirePublicHttpUrl("icy://example.com:8000/stream").getScheme(),
            "http");

        // --- delegated hosts ---
        check("youtube delegated", UrlSafety.isDelegatedHost("www.youtube.com"), true);
        check("spotify delegated", UrlSafety.isDelegatedHost("open.spotify.com"), true);
        check("example not delegated", UrlSafety.isDelegatedHost("cdn.example.com"), false);

        // --- URL format self-identification ---
        String[][] formats = {
            {"https://www.instagram.com/reel/ABC123/", "instagram/reel"},
            {"https://www.instagram.com/p/ABC123/", "instagram/post"},
            {"https://www.instagram.com/stories/user/123/", "instagram/story"},
            {"https://www.instagram.com/stories/highlights/123/", "instagram/highlight"},
            {"https://www.instagram.com/tv/ABC123/", "instagram/tv"},
            {"https://www.facebook.com/watch?v=123", "facebook/video"},
            {"https://www.facebook.com/reel/123", "facebook/reel"},
            {"https://fb.watch/abc/", "facebook/video"},
            {"https://www.tiktok.com/@user/video/123", "tiktok/video"},
            {"https://vm.tiktok.com/abc/", "tiktok/short-link"},
            {"https://x.com/user/status/123", "x/status"},
            {"https://twitter.com/user/status/123", "x/status"},
            {"https://www.reddit.com/r/music/comments/abc/title/", "reddit/post"},
            {"https://www.dailymotion.com/video/x123", "dailymotion/video"},
            {"https://dai.ly/x123", "dailymotion/video"},
            {"https://soundcloud.com/user/track", "soundcloud/track"},
            {"https://artist.bandcamp.com/track/song", "bandcamp/track"},
            {"https://www.twitch.tv/user/clip/abc", "twitch/clip"},
            {"https://vimeo.com/123", "vimeo/video"},
            {"https://example.com/song.mp3", "direct/audio-file"},
            {"https://example.com/live.m3u8", "hls/hls-stream"},
            {"icy://radio.example.com:8000/stream", "radio/icy-stream"},
            {"https://example.com/blog/post", "web/webpage"},
        };
        for (String[] f : formats) check("format " + f[0], UrlFormat.detect(f[0]).label(), f[1]);
        check("youtube delegated flag", UrlFormat.detect("https://youtu.be/abc").delegatedToNativeSource(), true);
        check("instagram not delegated", UrlFormat.detect("https://www.instagram.com/reel/ABC/").delegatedToNativeSource(), false);


        // --- v1.0.2 extractor fixes ---
        m = PageMetadataExtractor.extract(
            "{\"video_url\":\"https:\\/\\/cdn.example.com\\/v.mp4?oh=a\\u0026oe=b\"}",
            URI.create("https://www.instagram.com/reel/ABC/"));
        check("video_url json + u0026", m.streamUrl(), "https://cdn.example.com/v.mp4?oh=a&oe=b");
        m = PageMetadataExtractor.extract(
            "{\"video_versions\":[{\"url\":\"https:\\/\\/cdn.example.com\\/x.mp4\"}]}",
            URI.create("https://example.com/p"));
        check("video_versions json", m.streamUrl(), "https://cdn.example.com/x.mp4");
        m = PageMetadataExtractor.extract(
            "<meta property=\"og:video\" content=\"https://cdn.example.com/v.mp4\">"
            + "<meta property=\"og:audio:secure_url\" content=\"https://cdn.example.com/a.mp3\">",
            URI.create("https://example.com/p"));
        check("audio secure wins over video", m.streamUrl(), "https://cdn.example.com/a.mp3");
        m = PageMetadataExtractor.extract(
            "<meta content='https://cdn.example.com/v.mp4?x=1&amp;y=2' property='og:video:secure_url'>",
            URI.create("https://example.com/p"));
        check("content-first single-quote og:video", m.streamUrl(), "https://cdn.example.com/v.mp4?x=1&y=2");
        m = PageMetadataExtractor.extract(
            "<video data-src=\"https://cdn.example.com/fake.mp3\" src=\"https://cdn.example.com/real.mp4\"></video>",
            URI.create("https://example.com/p"));
        check("video tag mp4, data-src ignored", m.streamUrl(), "https://cdn.example.com/real.mp4");
        m = PageMetadataExtractor.extract(
            "<meta property=\"og:title\" content=\"Fish &amp;amp; Chips &#8217;\">"
            + "<meta property=\"og:audio\" content=\"https://cdn.example.com/a.mp3\">",
            URI.create("https://example.com/p"));
        check("entity decode once", m.title(), "Fish &amp; Chips \u2019");
        m = PageMetadataExtractor.extract(
            "<meta property=\"og:title\" content=\"The OG on Instagram\">"
            + "<meta property=\"og:image\" content=\"https://cdn.example.com/t.jpg\">",
            URI.create("https://www.instagram.com/reel/DhNsMavMKDQ/"));
        check("ig public shell no stream (honest)", m.streamUrl(), null);
        check("ig title still found", m.title(), "The OG on Instagram");

        // --- v1.0.4 ---
        m = PageMetadataExtractor.extract(
            "<meta property=\"og:title\" content=\"The OG (@sarcastic_battubhai) \u2022 Instagram reel\">"
            + "<meta property=\"og:video\" content=\"https://cdn.example.com/v.mp4\">",
            URI.create("https://www.instagram.com/reel/DhNsMavMKDQ/"));
        check("ig author from og:title", m.author(), "sarcastic_battubhai");
        m = PageMetadataExtractor.extract(
            "<meta property=\"og:video:duration\" content=\"0\">"
            + "<meta property=\"og:video\" content=\"https://cdn.example.com/v.mp4\">",
            URI.create("https://example.com/p"));
        check("zero duration rejected", m.durationMs(), null);
        m = PageMetadataExtractor.extract(
            "{\"video_url\":\"blob:https://example.com/abc\"}",
            URI.create("https://example.com/p"));
        check("blob video_url rejected", m.streamUrl(), null);


        // --- v1.0.5 Instagram preset formats + canonical ---
        String[][] igFormats = {
            {"https://www.instagram.com/reel/ABC123/?igsh=xyz&utm_source=ig_web_copy_link", "instagram/reel", "https://www.instagram.com/reel/ABC123/"},
            {"https://www.instagram.com/reels/ABC123/", "instagram/reel", "https://www.instagram.com/reel/ABC123/"},
            {"https://instagram.com/p/ABC123", "instagram/post", "https://www.instagram.com/p/ABC123/"},
            {"https://m.instagram.com/tv/ABC123/?igsh=x", "instagram/tv", "https://www.instagram.com/tv/ABC123/"},
            {"https://www.instagram.com/stories/gtaravji/4057582939099499042?utm_source=ig_story_item_share&knvt=MWVp", "instagram/story", "https://www.instagram.com/stories/gtaravji/4057582939099499042/"},
            {"https://www.instagram.com/story/gtaravji/4057582939099499042/", "instagram/story", "https://www.instagram.com/stories/gtaravji/4057582939099499042/"},
            {"https://www.instagram.com/stories/lucky_bhai_2_30/", "instagram/story-tray", "https://www.instagram.com/stories/lucky_bhai_2_30/"},
            {"https://www.instagram.com/stories/highlights/179123456/", "instagram/highlight", "https://www.instagram.com/stories/highlights/179123456/"},
            {"https://www.instagram.com/s/aGlnaGxpZ2h0/", "instagram/highlight", "https://www.instagram.com/stories/highlights/aGlnaGxpZ2h0/"},
            {"https://www.instagram.com/its2pawan/", "instagram/profile", "https://www.instagram.com/its2pawan/"},
            {"https://www.instagram.com/Its2Pawan/reels/", "instagram/profile", "https://www.instagram.com/its2pawan/"},
            {"https://www.instagram.com/share/reel/ABC123/?igsh=x", "instagram/share", "https://www.instagram.com/share/reel/ABC123/"},
            {"https://www.instagram.com/share/ABC123/", "instagram/share", "https://www.instagram.com/share/ABC123/"},
            {"https://www.instagram.com/its2pawan/reel/ABC123/", "instagram/reel", "https://www.instagram.com/reel/ABC123/"},
            {"https://www.instagram.com/its2pawan/p/ABC123/", "instagram/post", "https://www.instagram.com/p/ABC123/"},
            {"https://instagr.am/p/ABC123/", "instagram/post", "https://www.instagram.com/p/ABC123/"},
            {"https://www.instagram.com/reels/audio/123456/", "instagram/audio-page", "https://www.instagram.com/reels/audio/123456/"},
            {"https://www.instagram.com/explore/", "instagram/page", "https://www.instagram.com/explore/"},
            {"https://www.instagram.com/reel/", "instagram/page", "https://www.instagram.com/reel/"},
            {"https://l.instagram.com/?u=https%3A%2F%2Fwww.instagram.com%2Freel%2FABC123%2F%3Figsh%3Dx&e=abc", "instagram/reel", "https://www.instagram.com/reel/ABC123/"},
        };
        for (String[] f : igFormats) {
            check("ig format " + f[0], UrlFormat.detect(f[0]).label(), f[1]);
            check("ig canonical " + f[0], InstagramUrl.parse(f[0]).canonical().toString(), f[2]);
        }
        InstagramUrl story = InstagramUrl.parse(
            "https://www.instagram.com/stories/gtaravji/4057582939099499042?utm_source=x");
        check("story username", story.username(), "gtaravji");
        check("story id", story.code(), "4057582939099499042");
        check("story fetchable", story.fetchable(), true);
        check("story no embed", story.embedKind(), null);
        check("story error names user+id",
            story.storyError("HTTP 404").contains("@gtaravji")
                && story.storyError("HTTP 404").contains("4057582939099499042"), true);
        check("profile not fetchable",
            InstagramUrl.parse("https://www.instagram.com/its2pawan/").fetchable(), false);
        check("profile error honest",
            InstagramUrl.parse("https://www.instagram.com/its2pawan/")
                .preFetchError().contains("@its2pawan"), true);
        check("highlight not fetchable",
            InstagramUrl.parse("https://www.instagram.com/stories/highlights/123/").fetchable(), false);
        check("lookalike host not ig", InstagramUrl.parse("https://instagram.com.evil.com/reel/ABC/"), null);
        check("non-ig canonical untouched",
            InstaLinkSourceManager.canonical(URI.create("https://www.facebook.com/watch?v=123"),
                UrlFormat.detect("https://www.facebook.com/watch?v=123")).toString(),
            "https://www.facebook.com/watch?v=123");

        System.out.println("\n" + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
