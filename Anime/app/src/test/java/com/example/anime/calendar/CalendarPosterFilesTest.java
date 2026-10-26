package com.example.anime.calendar;

import java.io.File;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class CalendarPosterFilesTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test public void posterSurvivesRestartAndDeletionOfTemporarySource() throws Exception {
        File directory = temporary.newFolder("persistent");
        File source = temporary.newFile("glide-cache");
        byte[] bytes = {1, 2, 3, 4};
        Files.write(source.toPath(), bytes);
        String url = "https://images.example/poster.jpg";
        File saved = new CalendarPosterFiles(directory).save(url, source);
        assertTrue(source.delete());
        CalendarPosterFiles restarted = new CalendarPosterFiles(directory);
        assertEquals(saved, restarted.find(url));
        assertArrayEquals(bytes, Files.readAllBytes(restarted.find(url).toPath()));
        assertNull(restarted.find(url + "?version=2"));
        assertEquals(1, directory.list().length);
    }

    @Test public void unsafeUrlCharactersCannotEscapeStorageDirectory() throws Exception {
        File directory = temporary.newFolder();
        File source = temporary.newFile(); Files.write(source.toPath(), new byte[]{1});
        File saved = new CalendarPosterFiles(directory).save("https://a/../../escape?x=/", source);
        assertEquals(directory.getCanonicalFile(), saved.getParentFile().getCanonicalFile());
    }

    @Test public void emptyPosterCannotReplaceSavedBytes() throws Exception {
        File directory = temporary.newFolder();
        CalendarPosterFiles files = new CalendarPosterFiles(directory);
        File good = temporary.newFile(); Files.write(good.toPath(), new byte[]{7});
        File saved = files.save("url", good);
        try { files.save("url", temporary.newFile()); fail("Empty source accepted"); }
        catch (java.io.IOException expected) { assertArrayEquals(new byte[]{7}, Files.readAllBytes(saved.toPath())); }
    }
}
