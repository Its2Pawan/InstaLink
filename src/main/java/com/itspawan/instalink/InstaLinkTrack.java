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
        super(trackInfo);
        this.containerDescriptor = containerDescriptor;
        this.sourceManager = sourceManager;
    }

    public MediaContainerDescriptor getContainerDescriptor() {
        return containerDescriptor;
    }

    @Override
    public void process(LocalAudioTrackExecutor localExecutor) throws Exception {
        // Re-check SSRF safety at play time: DNS may have changed since load.
        URI streamUrl = UrlSafety.requirePublicHttpUrl(trackInfo.identifier);
        try (HttpInterface httpInterface = sourceManager.getHttpInterface()) {
            log.debug("InstaLink starting stream: {}", streamUrl);
            try (PersistentHttpStream inputStream = new PersistentHttpStream(
                    httpInterface, streamUrl, Units.CONTENT_LENGTH_UNKNOWN)) {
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
