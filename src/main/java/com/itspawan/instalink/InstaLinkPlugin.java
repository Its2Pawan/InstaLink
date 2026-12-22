package com.itspawan.instalink;

import dev.arbjerg.lavalink.api.ISocketContext;
import dev.arbjerg.lavalink.api.PluginEventHandler;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * InstaLink plugin entry point. The actual audio source is
 * {@link InstaLinkSourceManager}, registered automatically by Lavalink
 * as an AudioSourceManager bean (Lavalink docs: Plugins).
 *
 * Author / owner: Its2Pawan (Noor music bot)
 */
@Service
public class InstaLinkPlugin extends PluginEventHandler {

    private static final Logger log = LoggerFactory.getLogger(InstaLinkPlugin.class);

    public InstaLinkPlugin() {
        log.info("InstaLink plugin by Its2Pawan loaded — link/URL audio source ready");
    }

    @Override
    public void onWebSocketOpen(@NotNull ISocketContext context, boolean resumed) {
        log.debug("InstaLink: Lavalink websocket opened (resumed={})", resumed);
    }
}
