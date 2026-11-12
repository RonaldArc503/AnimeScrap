package com.example.anime.auth;

import org.junit.Test;
import static org.junit.Assert.*;

public class AccountDeletionSessionTest {
    @Test public void lateDeletionOfAnOldAccountNeverWipesANewSession() {
        assertFalse(AccountModerationMonitor.canCleanDeletedAccount("old", "new", "old", "old"));
        assertFalse(AccountModerationMonitor.canCleanDeletedAccount("old", null, "new", "new"));
        assertFalse(AccountModerationMonitor.canCleanDeletedAccount("old", null, "new", "old"));
    }
    @Test public void matchingSessionOrItsSignedOutDeletionNoticeCanFinishCleaning() {
        assertTrue(AccountModerationMonitor.canCleanDeletedAccount("test", "test", "", "test"));
        assertTrue(AccountModerationMonitor.canCleanDeletedAccount("test", null, "test", ""));
        assertTrue(AccountModerationMonitor.canCleanDeletedAccount("test", null, "", "test"));
        assertFalse(AccountModerationMonitor.canCleanDeletedAccount("", null, "", ""));
    }
}
