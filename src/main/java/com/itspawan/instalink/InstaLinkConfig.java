package com.itspawan.instalink;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Service;

/**
 * InstaLink settings from Lavalink's application.yml:
 *
 * <pre>
 * plugins:
 *   instalink:
 *     enabled: true
 *     user-agent: "InstaLink/1.0.4 (Its2Pawan)"
 *     allow-hls: true
 *     allow-web-pages: true
 *     max-redirects: 5
 *     timeout-ms: 10000
 *     allow-private-urls: false   # TEST ONLY, never on a public bot
 * </pre>
 *
 * Author: Its2Pawan
 */
@Service
@ConfigurationProperties(prefix = "plugins.instalink")
public class InstaLinkConfig {

    public boolean enabled = true;
    public String userAgent = "InstaLink/1.0.4 (Its2Pawan; Lavalink plugin)";
    public boolean allowHls = true;
    public boolean allowWebPages = true;
    public int maxRedirects = 5;
    public int timeoutMs = 10_000;
    public boolean allowPrivateUrls = false;
    public boolean instagramEmbedFallback = true;

    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public void setUserAgent(String userAgent) { this.userAgent = userAgent; }
    public void setAllowHls(boolean allowHls) { this.allowHls = allowHls; }
    public void setAllowWebPages(boolean allowWebPages) { this.allowWebPages = allowWebPages; }
    public void setMaxRedirects(int maxRedirects) {
        this.maxRedirects = Math.max(0, Math.min(maxRedirects, 10));
    }
    public void setTimeoutMs(int timeoutMs) {
        this.timeoutMs = Math.max(1000, Math.min(timeoutMs, 60_000));
    }
    public void setInstagramEmbedFallback(boolean v) { this.instagramEmbedFallback = v; }
    public void setAllowPrivateUrls(boolean allowPrivateUrls) {
        this.allowPrivateUrls = allowPrivateUrls;
        UrlSafety.allowPrivateUrls = allowPrivateUrls;
    }
}
