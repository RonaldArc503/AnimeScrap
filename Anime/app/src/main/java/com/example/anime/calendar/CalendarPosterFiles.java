package com.example.anime.calendar;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Comparator;

/** Durable, bounded original posters; independent of Android's temporary cache directory. */
public final class CalendarPosterFiles {
    public static final long MAX_BYTES = 128L * 1024 * 1024;
    private final File directory;

    public CalendarPosterFiles(File directory) { this.directory = directory; }

    public File find(String url) {
        File file = new File(directory, ScheduleSnapshot.hash(url) + ".poster");
        return file.isFile() && file.length() > 0 ? file : null;
    }

    public synchronized File save(String url, File source) throws IOException {
        if (source.length() <= 0 || source.length() > 8L * 1024 * 1024)
            throw new IOException("Invalid poster size");
        Files.createDirectories(directory.toPath());
        File target = new File(directory, ScheduleSnapshot.hash(url) + ".poster");
        File temporary = File.createTempFile("poster-", ".tmp", directory);
        try {
            Files.copy(source.toPath(), temporary.toPath(), StandardCopyOption.REPLACE_EXISTING);
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } finally { Files.deleteIfExists(temporary.toPath()); }
        prune(target);
        return target;
    }

    private void prune(File keep) {
        File[] files = directory.listFiles((dir, name) -> name.endsWith(".poster"));
        if (files == null) return;
        long total = 0;
        for (File file : files) total += file.length();
        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        for (File file : files) {
            if (total <= MAX_BYTES) break;
            if (!file.equals(keep)) { long bytes = file.length(); if (file.delete()) total -= bytes; }
        }
    }
}
