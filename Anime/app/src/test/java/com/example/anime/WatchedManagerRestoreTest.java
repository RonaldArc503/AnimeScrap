package com.example.anime;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;

public class WatchedManagerRestoreTest {
    @Test public void roomRestoreRefreshesUrlsAndCrossProviderAliasesInTheRunningProcess() {
        Map<String, Object> values = new HashMap<>();
        SharedPreferences.Editor editor = (SharedPreferences.Editor) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{SharedPreferences.Editor.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "putStringSet": values.put((String) args[0], new HashSet<>((Set<?>) args[1])); return proxy;
                        case "putBoolean": values.put((String) args[0], args[1]); return proxy;
                        case "clear": values.clear(); return proxy;
                        case "commit": return true;
                        case "apply": return null;
                        default: throw new UnsupportedOperationException(method.getName());
                    }
                });
        SharedPreferences prefs = (SharedPreferences) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{SharedPreferences.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "edit": return editor;
                        case "getStringSet": case "getBoolean": return values.getOrDefault(args[0], args[1]);
                        default: throw new UnsupportedOperationException(method.getName());
                    }
                });
        Context context = new ContextWrapper(null) {
            @Override public SharedPreferences getSharedPreferences(String name, int mode) { return prefs; }
        };
        WatchedManager.clearAllWatched(context);
        try {
            String episode = "https://jkanime.net/titulo-alternativo/2/";
            String alias = "canon_anime_de_prueba#ep_2";
            WatchedManager.replaceWatchedUrls(context, Set.of(episode), Set.of(alias));
            assertTrue(WatchedManager.getWatchedUrls(context).contains(episode));
            assertTrue(WatchedManager.getCanonicalWatchedKeys(context).contains(alias));
            assertTrue(WatchedManager.getCanonicalWatchedKeys(context).contains("canon_titulo_alternativo#ep_2"));
            assertEquals(WatchedManager.getCanonicalWatchedKeys(context),
                    prefs.getStringSet("watched_canonical_episodes", Set.of()));

            WatchedManager.replaceWatchedUrls(context, Set.of(), Set.of());
            assertTrue(WatchedManager.getWatchedUrls(context).isEmpty());
            assertTrue(WatchedManager.getCanonicalWatchedKeys(context).isEmpty());
        } finally {
            WatchedManager.clearAllWatched(context);
        }
    }
}
