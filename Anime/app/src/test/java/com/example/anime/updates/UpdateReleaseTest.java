package com.example.anime.updates;

import com.google.gson.JsonObject;
import okhttp3.HttpUrl;
import org.junit.Test;
import static org.junit.Assert.*;

public class UpdateReleaseTest {
    private static final String URL = "https://github.com/RonaldArc503/Otaku-Verso/releases/download/v1.0.0-build.2/otaku-verso.apk";
    private static final String HASH = "57ea0ec5575ffafe28242c3cdb852fd9b2b1f0f0b0b40f1bb62d7193538759d9";
    private UpdateRelease release(long code) { return new UpdateRelease("1.0", code, URL, 5590368, HASH, "Actualizaciones opcionales."); }

    @Test public void sameVisibleVersionUsesIncreasingInternalCode() {
        assertTrue(release(2).isNewerThan(1));
        assertFalse(release(2).isNewerThan(2));
        assertFalse(release(2).isNewerThan(3));
        assertEquals("1.0", UpdateRelease.fromJson(release(2).toJson()).version);
    }

    @Test public void officialUrlRejectsCredentialsRedirectorsOtherRepositoriesAndEncodedPaths() {
        assertTrue(UpdateRelease.isOfficialDownload(URL));
        String[] invalid = { URL.replace("https:", "http:"), URL.replace("github.com/", "github.com.evil.test/"),
                URL.replace("github.com/", "user@github.com/"), URL + "?redirect=evil", URL + "#fragment",
                URL.replace("RonaldArc503", "other"), URL.replace("/otaku-verso.apk", "/%6ftaku-verso.apk"),
                URL.replace("github.com/", "github.com:443/"), "https://github.com/RonaldArc503/Otaku-Verso/releases/latest" };
        for (String value : invalid) assertFalse(value, UpdateRelease.isOfficialDownload(value));
    }

    @Test public void firestoreRequiresTypedIntegerAndBoundedMetadata() {
        JsonObject fields = new JsonObject();
        add(fields, "version", "stringValue", "1.0");
        add(fields, "versionCode", "integerValue", "2");
        add(fields, "downloadUrl", "stringValue", URL);
        add(fields, "sizeBytes", "integerValue", "5590368");
        add(fields, "sha256", "stringValue", HASH);
        add(fields, "releaseNotes", "stringValue", "Nueva versión");
        JsonObject document = new JsonObject(); document.add("fields", fields);
        assertEquals(2, UpdateRelease.fromFirestore(document.toString()).versionCode);
        add(fields, "versionCode", "integerValue", "2.5");
        assertThrows(RuntimeException.class, () -> UpdateRelease.fromFirestore(document.toString()));
        assertThrows(IllegalArgumentException.class, () -> release(0));
        assertThrows(IllegalArgumentException.class, () -> new UpdateRelease("1.0", 2, URL, 1, HASH, ""));
        assertThrows(IllegalArgumentException.class, () -> new UpdateRelease("1.0", 2, URL, UpdateRelease.MAX_APK_BYTES + 1, HASH, ""));
        assertThrows(IllegalArgumentException.class, () -> new UpdateRelease("1.0", 2, URL, 5590368, "bad", ""));
    }

    @Test public void redirectHostsOnlyAllowGitHubAssetHttpsServers() {
        UpdateRepository.requireDownloadHost(HttpUrl.get("https://release-assets.githubusercontent.com/github-production-release-asset/abc?token=x"));
        for (String value : new String[]{"http://release-assets.githubusercontent.com/x", "https://evil.test/x",
                "https://user:pass@github.com/x", "https://github.com:8443/x", "https://github.com.evil.test/x"}) {
            assertThrows(SecurityException.class, () -> UpdateRepository.requireDownloadHost(HttpUrl.get(value)));
        }
    }

    private static void add(JsonObject fields, String name, String type, String value) {
        JsonObject field = new JsonObject(); field.addProperty(type, value); fields.add(name, field);
    }
}
