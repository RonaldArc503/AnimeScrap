package com.example.anime.home;

import java.util.ArrayDeque;
import java.util.Queue;
import org.junit.Test;
import static org.junit.Assert.*;

public class HomeRefreshGateTest {
    @Test public void burstsCoalesceAndHiddenNotificationsRenderLatestOnceOnReturn() {
        Queue<Runnable> ui = new ArrayDeque<>(); int[] renders = {0};
        HomeRefreshGate gate = new HomeRefreshGate(ui::add, () -> renders[0]++);
        for (int i = 0; i < 10; i++) gate.request();
        assertTrue(ui.isEmpty());
        gate.setVisible(true);
        for (int i = 0; i < 10; i++) gate.request();
        assertEquals(1, ui.size()); ui.remove().run(); assertEquals(1, renders[0]);
        gate.request(); gate.setVisible(false); ui.remove().run();
        assertEquals(1, renders[0]); gate.setVisible(true); ui.remove().run();
        assertEquals(2, renders[0]);
        gate.setVisible(false); gate.setVisible(true); assertTrue(ui.isEmpty());
    }
    @Test public void destroyedViewCannotRenderQueuedWork() {
        Queue<Runnable> ui = new ArrayDeque<>(); int[] renders = {0};
        HomeRefreshGate gate = new HomeRefreshGate(ui::add, () -> renders[0]++);
        gate.setVisible(true); gate.request(); gate.close(); ui.remove().run();
        gate.request(); assertTrue(ui.isEmpty()); assertEquals(0, renders[0]);
    }
}
