package com.example.anime.offline;

import android.os.Parcel;
import android.util.AtomicFile;
import androidx.media3.exoplayer.offline.DownloadRequest;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;

/** Keeps the actual media URI and selected tracks separate from the stable episode job. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class OfflineRequestStore {
    private final File directory;
    private final Runnable changed;
    private final ConcurrentHashMap<String, DownloadRequest> requests = new ConcurrentHashMap<>();
    OfflineRequestStore(File directory) { this(directory, () -> { }); }
    OfflineRequestStore(File directory, Runnable changed) { this.directory = directory; this.changed = changed; }

    private AtomicFile file(String id) {
        return new AtomicFile(new File(directory, OfflineAccessPolicy.id("", id, "", 0) + ".bin"));
    }

    synchronized DownloadRequest get(String id) {
        DownloadRequest cached = requests.get(id);
        if (cached != null) return cached;
        Parcel parcel = Parcel.obtain();
        try {
            byte[] bytes = file(id).readFully();
            parcel.unmarshall(bytes, 0, bytes.length);
            parcel.setDataPosition(0);
            DownloadRequest request = DownloadRequest.CREATOR.createFromParcel(parcel);
            if (!id.equals(request.id)) return null;
            requests.put(id, request);
            return request;
        } catch (IOException | RuntimeException invalid) { return null; }
        finally { parcel.recycle(); }
    }

    synchronized void save(DownloadRequest request) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Cannot save download request");
        AtomicFile target = file(request.id);
        Parcel parcel = Parcel.obtain();
        FileOutputStream output = null;
        try {
            request.writeToParcel(parcel, 0);
            output = target.startWrite();
            output.write(parcel.marshall());
            target.finishWrite(output);
            requests.put(request.id, request);
            changed.run();
        } catch (IOException error) { if (output != null) target.failWrite(output); throw error; }
        finally { parcel.recycle(); }
    }

    synchronized void remove(String id) { requests.remove(id); file(id).delete(); changed.run(); }
}
