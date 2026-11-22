package com.example.anime.offline;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Offline access requires a complete download whose local media still exists. */
public final class OfflineAccessPolicy {
    private OfflineAccessPolicy() {}

    public static boolean canPlay(int state, boolean owned, boolean filesPresent) {
        return state == 3 /* Download.STATE_COMPLETED */ && owned && filesPresent;
    }

    public static boolean openDownloads(boolean online, boolean hasPlayableDownload) {
        return !online && hasPlayableDownload;
    }

    public static boolean supportedUrl(String value) {
        try {
            URI uri = new URI(value);
            if (!("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null || uri.getUserInfo() != null) return false;
            String path = uri.getPath().toLowerCase(java.util.Locale.ROOT);
            return path.endsWith(".mp4") || path.endsWith(".webm") || path.endsWith(".m3u8")
                    || path.contains("/m3u8/") || path.contains("/hls/")
                    || ("pixeldrain.com".equalsIgnoreCase(uri.getHost()) && path.startsWith("/api/file/"));
        } catch (Exception ignored) { return false; }
    }

    public static String id(String owner, String episode, String language, int height) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(
                    (owner + "\n" + episode + "\n" + language + "\n" + height).getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder();
            for (byte b : digest) result.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
            return result.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
}
