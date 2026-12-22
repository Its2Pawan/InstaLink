package com.itspawan.instalink;

import com.sedmelluq.discord.lavaplayer.container.MediaContainerDescriptor;
import com.sedmelluq.discord.lavaplayer.source.AudioSourceManager;
import com.sedmelluq.discord.lavaplayer.tools.Units;
import com.sedmelluq.discord.lavaplayer.tools.io.HttpInterface;
import com.sedmelluq.discord.lavaplayer.tools.io.PersistentHttpStream;
import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.sedmelluq.discord.lavaplayer.track.AudioTrackInfo;
import com.sedmelluq.discord.lavaplayer.track.DelegatedAudioTrack;
import com.sedmelluq.discord.lavaplayer.track.InternalAudioTrack;
import com.sedmelluq.discord.lavaplayer.track.playback.LocalAudioTrackExecutor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;

/**
 * A track whose audio comes from a direct stream URL resolved by InstaLink.
 * trackInfo.identifier is the final stream URL (what actually plays);
 * trackInfo.uri keeps the original page URL the user pasted.
 * Seeking uses HTTP range requests via PersistentHttpStream when the
 * server supports them.
 *
 * Author: Its2Pawan
 */
public class InstaLinkTrack extends DelegatedAudioTrack {

    private static final Logger log = LoggerFactory.getLogger(InstaLinkTrack.class);

    private final MediaContainerDescriptor containerDescriptor;
    private final InstaLinkSourceManager sourceManager;

    public InstaLinkTrack(AudioTrackInfo trackInfo,
                         MediaContainerDescriptor containerDescriptor,
                         InstaLinkSourceManager sourceManager) {
        super(normalize(trackInfo));
        this.containerDescriptor = java.util.Objects.requireNonNull(
            containerDescriptor, "containerDescriptor");
        this.sourceManager = java.util.Objects.requireNonNull(
            sourceManager, "sourceManager");
    }

    /**
     * Lavaplayer encodeTrack writeUTFs title/author/identifier directly:
     * null there NPEs at encode time (live v1.0.2 bug: author fallback
     * "Unknown artist" was filtered out upstream, leaving null).
     * uri/artworkUrl/isrc are writeNullableText, so null stays null.
     */
    static AudioTrackInfo normalize(AudioTrackInfo info) {
        if (info == null) throw new IllegalArgumentException("trackInfo is null");
        String identifier = blankToNull(info.identifier);
        if (identifier == null) {
            throw new IllegalArgumentException("track identifier is blank");
        }
        String title = truncate(blankToNull(info.title));
        String author = truncate(blankToNull(info.author));
        String uri = blankToNull(info.uri);
        if (title != null && author != null && uri != null
                && identifier.equals(info.identifier)) {
            return info;
        }
        return new AudioTrackInfo(
            title != null ? title : "Unknown title",
            author != null ? author : "Unknown artist",
            info.length,
            identifier,
            info.isStream,
            uri != null ? uri : identifier,
            blankToNull(info.artworkUrl),
            blankToNull(info.isrc));
    }

    /** writeUTF has a 64KB limit; cap display fields (never identifier). */
    private static String truncate(String v) {
        return v == null || v.length() <= 200 ? v : v.substring(0, 200);
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    public MediaContainerDescriptor getContainerDescriptor() {
        return containerDescriptor;
    }

    @Override
    public void process(LocalAudioTrackExecutor localExecutor) throws Exception {
        // Re-check SSRF safety at play time: DNS may have changed since load.
        URI streamUrl = UrlSafety.requirePublicHttpUrl(trackInfo.identifier);
        try (HttpInterface httpInterface = sourceManager.getHttpInterface()) {
            // Never log the signed query string of a CDN stream URL.
            log.debug("InstaLink starting stream: {}://{}{}",
                streamUrl.getScheme(), streamUrl.getHost(), streamUrl.getPath());
            try (PersistentHttpStream inputStream = new PersistentHttpStream(
                    httpInterface, streamUrl, Units.CONTENT_LENGTH_UNKNOWN)) {
                int status = inputStream.checkStatusCode();
                if (status < 200 || status >= 300) {
                    throw new com.sedmelluq.discord.lavaplayer.tools.FriendlyException(
                        "Stream link expired or blocked (HTTP " + status
                            + ") — link dobara play karo, fresh stream milega.",
                        com.sedmelluq.discord.lavaplayer.tools.FriendlyException.Severity.COMMON,
                        null);
                }
                processDelegate(
                    (InternalAudioTrack) containerDescriptor.createTrack(trackInfo, inputStream),
                    localExecutor);
            }
        }
    }

    @Override
    protected AudioTrack makeShallowClone() {
        return new InstaLinkTrack(trackInfo, containerDescriptor, sourceManager);
    }

    @Override
    public AudioSourceManager getSourceManager() {
        return sourceManager;
    }
}
