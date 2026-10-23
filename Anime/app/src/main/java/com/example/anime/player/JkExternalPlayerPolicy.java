package com.example.anime.player;

import java.net.URI;
import java.util.Locale;

/** Exact provider transitions observed in JKAnime; never authorize arbitrary redirects. */
final class JkExternalPlayerPolicy {
    private JkExternalPlayerPolicy() {}

    static boolean isPlayerRedirect(String currentHost, String targetUrl) {
        URI target = httpsUri(targetUrl);
        if (target == null) return false;
        String path = target.getPath();
        String origin = currentHost == null ? "" : currentHost.toLowerCase(Locale.ROOT);
        String host = target.getHost().toLowerCase(Locale.ROOT);
        if (isHost(origin, "hgcloud.to")) {
            return (isHost(host, "hanerix.com") || isHost(host, "vibuxer.com"))
                    && path.matches("/e/[A-Za-z0-9]+/?");
        }
        if (isHost(origin, "vidhidevip.com")) {
            return isHost(host, "callistanise.com") && path.matches("/embed/[A-Za-z0-9]+/?");
        }
        if (isHost(origin, "mixdrop.top") || isHost(origin, "mdbekjwqa.pw")) {
            return isHost(host, "mxdrop.click") && path.matches("/e/[A-Za-z0-9]+/?");
        }
        return false;
    }

    private static URI httpsUri(String value) {
        try {
            URI uri = new URI(value);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                    && uri.getRawUserInfo() == null && (uri.getPort() == -1 || uri.getPort() == 443)
                    && uri.getPath() != null ? uri : null;
        } catch (Exception ignored) { return null; }
    }

    private static boolean isHost(String host, String domain) {
        return host.equals(domain) || host.endsWith("." + domain);
    }
}
