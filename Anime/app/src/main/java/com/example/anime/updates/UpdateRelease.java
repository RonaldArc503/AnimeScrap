package com.example.anime.updates;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.util.Locale;

/** Validated, public release information. No account credentials are involved. */
public final class UpdateRelease {
    public static final long MAX_APK_BYTES = 200L * 1024 * 1024;
    public final String version;
    public final long versionCode;
    public final String downloadUrl;
    public final long sizeBytes;
    public final String sha256;
    public final String releaseNotes;

    public UpdateRelease(String version, long versionCode, String downloadUrl,
                         long sizeBytes, String sha256, String releaseNotes) {
        if (version == null || !version.matches("\\d+(\\.\\d+){1,3}")
                || version.length() > 40 || versionCode < 1 || versionCode > 2100000000L
                || !isOfficialDownload(downloadUrl) || sizeBytes < 1024 || sizeBytes > MAX_APK_BYTES
                || sha256 == null || !sha256.matches("[a-fA-F0-9]{64}")
                || releaseNotes == null || releaseNotes.length() > 2000) {
            throw new IllegalArgumentException("Invalid release metadata");
        }
        this.version = version;
        this.versionCode = versionCode;
        this.downloadUrl = downloadUrl;
        this.sizeBytes = sizeBytes;
        this.sha256 = sha256.toLowerCase(Locale.ROOT);
        this.releaseNotes = releaseNotes;
    }

    public boolean isNewerThan(long installedCode) { return versionCode > installedCode; }

    public static boolean isOfficialDownload(String value) {
        if (value == null || value.length() > 500) return false;
        try {
            URI uri = new URI(value);
            return "https".equals(uri.getScheme()) && "github.com".equals(uri.getHost())
                    && uri.getPort() == -1 && uri.getUserInfo() == null
                    && uri.getRawQuery() == null && uri.getRawFragment() == null
                    && uri.getRawPath().equals(uri.getPath())
                    && uri.getPath().matches("/RonaldArc503/Otaku-Verso/releases/download/[A-Za-z0-9][A-Za-z0-9._-]{0,80}/[A-Za-z0-9][A-Za-z0-9._-]{0,100}\\.apk");
        } catch (Exception ignored) { return false; }
    }

    public static UpdateRelease fromFirestore(String json) {
        JsonObject fields = JsonParser.parseString(json).getAsJsonObject().getAsJsonObject("fields");
        return new UpdateRelease(stringField(fields, "version"), integerField(fields, "versionCode"),
                stringField(fields, "downloadUrl"), integerField(fields, "sizeBytes"),
                stringField(fields, "sha256"), stringField(fields, "releaseNotes"));
    }

    private static String stringField(JsonObject fields, String name) {
        return fields.getAsJsonObject(name).get("stringValue").getAsString();
    }

    private static long integerField(JsonObject fields, String name) {
        String value = fields.getAsJsonObject(name).get("integerValue").getAsString();
        if (!value.matches("[0-9]{1,12}")) throw new IllegalArgumentException("Invalid integer");
        return Long.parseLong(value);
    }

    public String toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("version", version);
        json.addProperty("versionCode", versionCode);
        json.addProperty("downloadUrl", downloadUrl);
        json.addProperty("sizeBytes", sizeBytes);
        json.addProperty("sha256", sha256);
        json.addProperty("releaseNotes", releaseNotes);
        return json.toString();
    }

    public static UpdateRelease fromJson(String value) {
        JsonObject json = JsonParser.parseString(value).getAsJsonObject();
        return new UpdateRelease(json.get("version").getAsString(), json.get("versionCode").getAsLong(),
                json.get("downloadUrl").getAsString(), json.get("sizeBytes").getAsLong(),
                json.get("sha256").getAsString(), json.get("releaseNotes").getAsString());
    }
}
