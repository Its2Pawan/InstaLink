package com.itspawan.instalink;

/**
 * Metadata extracted from a web page or response headers.
 * Any field may be null when the page does not provide it.
 *
 * Author: Its2Pawan
 */
public record PageMetadata(String streamUrl, String title, String author,
                           String artworkUrl, Long durationMs) {

    public static PageMetadata empty() {
        return new PageMetadata(null, null, null, null, null);
    }

    public PageMetadata withStreamUrl(String url) {
        return new PageMetadata(url, title, author, artworkUrl, durationMs);
    }
}
