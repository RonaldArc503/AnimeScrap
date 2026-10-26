package com.example.anime.manga.ui;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;
public class MangaLoadSessionTest {
    @Test public void hiddenSectionsKeepOnlyTheirLatestResultUntilShown() {
        MangaLoadSession session=new MangaLoadSession();session.open();int token=session.begin();List<String> ui=new ArrayList<>();
        session.publish(token,"popular",()->ui.add("old"));session.publish(token,"popular",()->ui.add("new"));session.publish(token,"recent",()->ui.add("recent"));
        assertTrue(ui.isEmpty());session.visible(true);assertEquals(Arrays.asList("new","recent"),ui);session.visible(true);assertEquals(2,ui.size());
    }
    @Test public void slowOldRequestCannotReplaceNewRequestOrStartItsFallback() {
        MangaLoadSession session=new MangaLoadSession();session.open();session.visible(true);int old=session.begin();int current=session.begin();List<String> ui=new ArrayList<>();
        session.publish(current,"chapters",()->ui.add("new"));session.publish(old,"chapters",()->ui.add("old fallback"));assertEquals(Arrays.asList("new"),ui);
    }
    @Test public void destroyAndRecreateDropBothPendingAndLateCallbacks() {
        MangaLoadSession session=new MangaLoadSession();session.open();int old=session.begin();List<String> ui=new ArrayList<>();
        session.publish(old,"detail",()->ui.add("pending"));session.close();session.publish(old,"detail",()->ui.add("late"));session.open();session.visible(true);
        assertTrue(ui.isEmpty());assertFalse(session.current(old));
    }
    @Test public void newGenerationWhileHiddenDropsItsPredecessorsPresentation() {
        MangaLoadSession session=new MangaLoadSession();session.open();int old=session.begin();List<String> ui=new ArrayList<>();
        session.publish(old,"popular",()->ui.add("old"));int current=session.begin();session.publish(current,"popular",()->ui.add("new"));session.visible(true);assertEquals(Arrays.asList("new"),ui);
    }
    @Test public void reentrantRefreshDuringFlushCannotApplyTheRemainingOldSections() {
        MangaLoadSession session=new MangaLoadSession();session.open();int old=session.begin();List<String> ui=new ArrayList<>();
        session.publish(old,"popular",()->{ui.add("refresh");session.begin();});session.publish(old,"recent",()->ui.add("stale"));session.visible(true);assertEquals(Arrays.asList("refresh"),ui);
    }
}
