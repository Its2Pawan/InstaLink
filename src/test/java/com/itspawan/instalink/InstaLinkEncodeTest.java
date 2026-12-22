package com.itspawan.instalink;

import com.sedmelluq.discord.lavaplayer.container.MediaContainerDescriptor;
import com.sedmelluq.discord.lavaplayer.container.mp3.Mp3ContainerProbe;
import com.sedmelluq.discord.lavaplayer.player.DefaultAudioPlayerManager;
import com.sedmelluq.discord.lavaplayer.tools.io.MessageInput;
import com.sedmelluq.discord.lavaplayer.tools.io.MessageOutput;
import com.sedmelluq.discord.lavaplayer.track.AudioTrackInfo;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

/**
 * Regression (live v1.0.2): Instagram reel track loaded, then Lavalink
 * encodeTrack NPE'd at DataOutputStream.writeUTF — author was null because
 * firstNonBlank rejects the "Unknown artist" sentinel used as its own
 * fallback. title/author/identifier are writeUTF (null-unsafe);
 * uri/artworkUrl/isrc are writeNullableText (null-safe).
 * Plain-main: ./gradlew encodeTest
 */
public class InstaLinkEncodeTest {

    private static int passed = 0, failed = 0;
    private static DefaultAudioPlayerManager pm;
    private static InstaLinkSourceManager sm;
    private static final String STREAM = "https://cdn.example.com/song.mp3";

    private static void check(String name, Object actual, Object expected) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        System.out.println((ok ? "PASS " : "FAIL ") + name
            + (ok ? "" : " expected=" + expected + " actual=" + actual));
        if (ok) passed++; else failed++;
    }

    private static AudioTrackInfo roundTrip(AudioTrackInfo info) throws Exception {
        InstaLinkTrack track = new InstaLinkTrack(info,
            new MediaContainerDescriptor(new Mp3ContainerProbe(), null), sm);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        MessageOutput out = new MessageOutput(baos);
        pm.encodeTrack(out, track);
        out.finish();
        return pm.decodeTrack(new MessageInput(new ByteArrayInputStream(baos.toByteArray())))
            .decodedTrack.getInfo();
    }

    private static void roundTripCase(String name, AudioTrackInfo in,
                                      String wantTitle, String wantAuthor) {
        try {
            AudioTrackInfo d = roundTrip(in);
            check(name + " title", d.title, wantTitle);
            check(name + " author", d.author, wantAuthor);
            check(name + " identifier", d.identifier, STREAM);
        } catch (Throwable e) {
            System.out.println("FAIL " + name + " threw " + e);
            failed++;
        }
    }

    public static void main(String[] args) throws Exception {
        sm = new InstaLinkSourceManager(new InstaLinkConfig());
        pm = new DefaultAudioPlayerManager();
        pm.registerSourceManager(sm);
        try {
            roundTripCase("full",
                new AudioTrackInfo("Song", "Singer", 213_000, STREAM, false,
                    STREAM, "https://cdn.example.com/c.jpg", "USRC12345678"),
                "Song", "Singer");

            AudioTrackInfo d = roundTrip(new AudioTrackInfo(
                "Song", "Singer", 0, STREAM, true, null, null, null));
            check("null artwork stays null", d.artworkUrl, null);
            check("null isrc stays null", d.isrc, null);
            check("null uri falls back to identifier", d.uri, STREAM);

            // THE regression: null title/author must not NPE in writeUTF
            roundTripCase("null title+author",
                new AudioTrackInfo(null, null, 1000, STREAM, false, STREAM, null, null),
                "Unknown title", "Unknown artist");

            roundTripCase("empty title+author",
                new AudioTrackInfo("", "  ", 1000, STREAM, false, null, "", ""),
                "Unknown title", "Unknown artist");

            try {
                new InstaLinkTrack(
                    new AudioTrackInfo("T", "A", 1, null, false, null, null, null),
                    new MediaContainerDescriptor(new Mp3ContainerProbe(), null), sm);
                System.out.println("FAIL null identifier accepted");
                failed++;
            } catch (IllegalArgumentException e) {
                System.out.println("PASS null identifier rejected");
                passed++;
            }
        } finally {
            pm.shutdown();
        }
        System.out.println("\n" + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
