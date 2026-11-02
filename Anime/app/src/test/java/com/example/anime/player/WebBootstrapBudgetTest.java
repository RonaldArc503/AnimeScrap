package com.example.anime.player;

import org.junit.Test;
import static org.junit.Assert.*;

public class WebBootstrapBudgetTest {
    @Test public void deniedSlotsDoNotConsumeAttemptsButCannotWaitForever() {
        WebBootstrapBudget budget = new WebBootstrapBudget(4, 1000L);
        for (int i = 0; i < 100; i++) assertTrue(budget.canRetry(1000L + i * 400L));
        assertEquals(0, budget.attempts());
        assertFalse(budget.canRetry(46_000L));
    }
    @Test public void onlyDispatchedEvaluationsExhaustTheBudget() {
        WebBootstrapBudget budget = new WebBootstrapBudget(4, 1000L);
        for (int i = 0; i < 4; i++) { assertTrue(budget.canRetry(2000L)); budget.evaluationSent(); }
        assertFalse(budget.canRetry(2000L));
    }
}
