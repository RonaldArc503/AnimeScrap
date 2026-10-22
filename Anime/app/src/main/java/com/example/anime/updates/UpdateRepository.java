package com.example.anime.updates;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

public final class UpdateRepository {
    private static final String METADATA_URL = "https://firestore.googleapis.com/v1/projects/anime-rc/databases/(default)/documents/webPublic/app";
    private final Context context;
    private volatile Call activeCall;
    private final OkHttpClient metadataClient = new OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS).readTimeout(7, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS).build();
    private final OkHttpClient downloadClient = new OkHttpClient.Builder()
            .followRedirects(false).followSslRedirects(false)
            .connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.MINUTES).build();

    public interface Progress {
        void onProgress(int percent);
        void onVerifying();
    }

    public UpdateRepository(Context context) { this.context = context.getApplicationContext(); }

    public UpdateRelease fetchLatest() throws IOException {
        Call call = metadataClient.newCall(new Request.Builder().url(METADATA_URL).build());
        activeCall = call;
        try (Response response = call.execute()) {
            ResponseBody body = response.body();
            if (!response.isSuccessful() || body == null) throw new IOException("Release unavailable");
            // Bound an untrusted response even when Content-Length is absent.
            if (body.source().request(65537) && body.source().buffer().size() > 65536) {
                throw new IOException("Release response too large");
            }
            try { return UpdateRelease.fromFirestore(body.string()); }
            catch (RuntimeException invalid) { throw new IOException("Invalid release metadata", invalid); }
        } finally { if (activeCall == call) activeCall = null; }
    }

    public void cancel() { Call call = activeCall; if (call != null) call.cancel(); }

    public long installedCode() {
        try { return code(context.getPackageManager().getPackageInfo(context.getPackageName(), 0)); }
        catch (PackageManager.NameNotFoundException impossible) { throw new IllegalStateException(impossible); }
    }

    public String installedVersion() {
        try { return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName; }
        catch (PackageManager.NameNotFoundException impossible) { return ""; }
    }

    public File download(UpdateRelease release, Progress progress) throws IOException {
        if (!release.isNewerThan(installedCode())) throw new SecurityException("The APK is not newer");
        File directory = new File(context.getCacheDir(), "updates");
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Cannot prepare update directory");
        File target = new File(directory, "otaku-" + release.versionCode + "-" + release.sha256.substring(0, 12) + ".apk");
        if (target.isFile()) {
            try { verify(target, release); return target; }
            catch (IOException | SecurityException invalid) { if (!target.delete()) throw new IOException("Cannot replace cached update"); }
        }
        File partial = new File(directory, target.getName() + ".part.apk");
        HttpUrl url = HttpUrl.get(release.downloadUrl);
        try {
            for (int redirects = 0; redirects <= 5; redirects++) {
                requireDownloadHost(url);
                Call call = downloadClient.newCall(new Request.Builder().url(url)
                        .header("Accept", "application/octet-stream").build());
                activeCall = call;
                try (Response response = call.execute()) {
                    int status = response.code();
                    if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                        String location = response.header("Location");
                        HttpUrl next = location == null ? null : url.resolve(location);
                        if (next == null || redirects == 5) throw new IOException("Invalid update redirect");
                        requireDownloadHost(next);
                        url = next;
                        continue;
                    }
                    ResponseBody body = response.body();
                    if (!response.isSuccessful() || body == null) throw new IOException("APK unavailable");
                    if (body.contentLength() != -1 && body.contentLength() != release.sizeBytes) {
                        throw new SecurityException("APK length differs from published metadata");
                    }
                    long count = 0, lastProgress = 0;
                    MessageDigest digest = sha256();
                    try (InputStream input = body.byteStream(); FileOutputStream output = new FileOutputStream(partial)) {
                        byte[] buffer = new byte[65536];
                        int read;
                        while ((read = input.read(buffer)) != -1) {
                            if (call.isCanceled() || Thread.currentThread().isInterrupted()) throw new IOException("Download cancelled");
                            count += read;
                            if (count > release.sizeBytes) throw new SecurityException("APK exceeds published length");
                            output.write(buffer, 0, read);
                            digest.update(buffer, 0, read);
                            long now = System.nanoTime();
                            if (now - lastProgress > 150000000L) {
                                progress.onProgress((int) (count * 100 / release.sizeBytes));
                                lastProgress = now;
                            }
                        }
                    }
                    if (count != release.sizeBytes || !hex(digest.digest()).equals(release.sha256)) {
                        throw new SecurityException("APK checksum differs from published metadata");
                    }
                    progress.onVerifying();
                    verify(partial, release);
                    if (!partial.renameTo(target)) throw new IOException("Cannot save verified update");
                    return target;
                } finally { if (activeCall == call) activeCall = null; }
            }
            throw new IOException("Too many update redirects");
        } finally { if (partial.exists()) partial.delete(); }
    }

    static void requireDownloadHost(HttpUrl url) {
        String host = url.host();
        if (!url.isHttps() || !url.username().isEmpty() || !url.password().isEmpty()
                || url.port() != 443 || !(host.equals("github.com")
                || host.equals("release-assets.githubusercontent.com") || host.equals("objects.githubusercontent.com")
                || host.equals("github-releases.githubusercontent.com"))) {
            throw new SecurityException("Unexpected APK host");
        }
    }

    public void verify(File apk, UpdateRelease release) throws IOException {
        if (apk.length() != release.sizeBytes) throw new SecurityException("APK size mismatch");
        MessageDigest digest = sha256();
        try (FileInputStream input = new FileInputStream(apk)) {
            byte[] buffer = new byte[65536];
            int read;
            while ((read = input.read(buffer)) != -1) digest.update(buffer, 0, read);
        }
        if (!hex(digest.digest()).equals(release.sha256)) throw new SecurityException("APK checksum mismatch");
        PackageManager manager = context.getPackageManager();
        int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo archive = manager.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
        if (archive == null || !context.getPackageName().equals(archive.packageName)
                || code(archive) != release.versionCode || !release.version.equals(archive.versionName)
                || archive.applicationInfo == null || archive.applicationInfo.minSdkVersion > Build.VERSION.SDK_INT) {
            throw new SecurityException("APK package or version mismatch");
        }
        try {
            PackageInfo installed = manager.getPackageInfo(context.getPackageName(), flags);
            Set<String> actual = certificates(archive);
            if (actual.isEmpty() || !actual.equals(certificates(installed))) throw new SecurityException("APK signing certificate mismatch");
        } catch (PackageManager.NameNotFoundException impossible) { throw new SecurityException("Installed package unavailable"); }
    }

    @SuppressWarnings("deprecation")
    private static Set<String> certificates(PackageInfo info) {
        Signature[] signatures = Build.VERSION.SDK_INT >= 28
                ? (info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners()) : info.signatures;
        Set<String> result = new HashSet<>();
        if (signatures != null) for (Signature signature : signatures) result.add(hex(sha256().digest(signature.toByteArray())));
        return result;
    }

    @SuppressWarnings("deprecation")
    static long code(PackageInfo info) { return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode; }

    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (Exception impossible) { throw new IllegalStateException(impossible); }
    }

    private static String hex(byte[] bytes) {
        char[] result = new char[bytes.length * 2];
        char[] digits = "0123456789abcdef".toCharArray();
        for (int i = 0; i < bytes.length; i++) { int value = bytes[i] & 255; result[i * 2] = digits[value >>> 4]; result[i * 2 + 1] = digits[value & 15]; }
        return new String(result);
    }
}
