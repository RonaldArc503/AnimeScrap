package com.example.anime.feedback;

import org.junit.Test;
import static org.junit.Assert.*;

public class FeedbackPolicyTest {
    @Test public void onlyUpdatesCreateACampaign() {
        assertFalse(FeedbackPolicy.isUpdate(0, 13, 100, 100));
        assertTrue(FeedbackPolicy.isUpdate(0, 13, 100, 200));
        assertTrue(FeedbackPolicy.isUpdate(12, 13, 100, 200));
        assertFalse(FeedbackPolicy.isUpdate(13, 13, 100, 200));
        assertFalse(FeedbackPolicy.isUpdate(14, 13, 100, 200));
    }
    @Test public void requiresMoreThanFiveDaysAndRealActivity() {
        long created = 1000, now = created + FeedbackPolicy.FIVE_DAYS;
        assertFalse(FeedbackPolicy.eligible(now, created, true, 13, 13, 0, 0, 0));
        assertTrue(FeedbackPolicy.eligible(now + 1, created, true, 13, 13, 0, 0, 0));
        assertFalse(FeedbackPolicy.eligible(now + 1, created, false, 13, 13, 0, 0, 0));
        assertFalse(FeedbackPolicy.eligible(now + 1, 0, true, 13, 13, 0, 0, 0));
    }
    @Test public void snoozingDoesNotCountAsAnsweringAndExpires() {
        long now = FeedbackPolicy.FIVE_DAYS + 2000;
        assertFalse(FeedbackPolicy.eligible(now, 1000, true, 13, 13, 0, 0, now + 1));
        assertTrue(FeedbackPolicy.eligible(now + 1, 1000, true, 13, 13, 0, 0, now + 1));
        assertFalse(FeedbackPolicy.eligible(now, 1000, true, 0, 13, 0, 0, 0));
    }
    @Test public void answersAndSkipsApplyToTheirVersionAndAccount() {
        long now = FeedbackPolicy.FIVE_DAYS + 2000;
        assertFalse(FeedbackPolicy.eligible(now, 1000, true, 13, 13, 13, 0, 0));
        assertFalse(FeedbackPolicy.eligible(now, 1000, true, 13, 13, 0, 13, 0));
        assertTrue(FeedbackPolicy.eligible(now, 1000, true, 14, 14, 13, 13, 0));
        assertEquals(FeedbackPolicy.documentId("alice", 13), FeedbackPolicy.documentId("alice", 13));
        assertNotEquals(FeedbackPolicy.documentId("alice", 13), FeedbackPolicy.documentId("bob", 13));
    }
}
