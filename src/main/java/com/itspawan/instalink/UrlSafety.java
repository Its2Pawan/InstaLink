package com.itspawan.instalink;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.Set;

/**
 * SSRF guard for user supplied URLs. Only public http(s) hosts are allowed:
 * no localhost, no private / loopback / link-local / multicast addresses and
 * no cloud metadata endpoints. Every redirect hop must pass this check again.
 *
 * Author: Its2Pawan
 */
public final class UrlSafety {

    private static final Set<String> BLOCKED_HOSTS = Set.of(
        "localhost", "metadata.google.internal", "metadata", "instance-data"
    );

    /** Hosts handled by their own dedicated Lavalink sources/plugins. */
    private static final Set<String> DELEGATED_HOSTS = Set.of(
        "youtube.com", "youtu.be", "music.youtube.com", "m.youtube.com",
        "spotify.com", "open.spotify.com", "soundcloud.com", "twitch.tv",
        "vimeo.com", "bandcamp.com", "nicovideo.jp"
    );

    private UrlSafety() {
    }

    public static boolean isDelegatedHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.ROOT);
        for (String delegated : DELEGATED_HOSTS) {
            if (h.equals(delegated) || h.endsWith("." + delegated)) return true;
        }
        return false;
    }

    /**
     * Test-only escape hatch (plugins.instalink.allowPrivateUrls).
     * Default false. Never enable on a public bot: it disables SSRF
     * protection and lets users reach your local network.
     */
    public static volatile boolean allowPrivateUrls = false;

    /**
     * @throws IllegalArgumentException if the URI is not a public http(s) URL
     */
    public static URI requirePublicHttpUrl(String raw) {
        URI uri;
        try {
            uri = new URI(raw.trim());
        } catch (Exception e) {
            throw new IllegalArgumentException("Not a valid URL");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (scheme.equals("icy")) {
            uri = URI.create("http://" + raw.trim().substring(6));
            scheme = "http";
        }
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new IllegalArgumentException("Only http/https URLs are supported");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("URL has no host");
        }
        String h = host.toLowerCase(Locale.ROOT);
        if (allowPrivateUrls) return uri;
        if (BLOCKED_HOSTS.contains(h) || h.endsWith(".local") || h.endsWith(".internal")
                || h.endsWith(".localhost")) {
            throw new IllegalArgumentException("Local/internal URLs are blocked");
        }
        // Resolve and reject non-public addresses (also catches 127.0.0.1,
        // 10/8, 172.16/12, 192.168/16, 169.254.169.254, ::1, fe80::/10 ...).
        try {
            for (InetAddress address : InetAddress.getAllByName(host)) {
                if (address.isLoopbackAddress() || address.isLinkLocalAddress()
                        || address.isSiteLocalAddress() || address.isMulticastAddress()
                        || address.isAnyLocalAddress()) {
                    throw new IllegalArgumentException("Local/private URLs are blocked");
                }
            }
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException("Host could not be resolved: " + host);
        }
        return uri;
    }
}
