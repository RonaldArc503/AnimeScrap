package com.example.anime.ui.notifications;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

final class HomeInboxSession {
    interface Display {
        void show(List<HomeInboxStore.Entry> entries, boolean replyError, boolean loading);
    }

    private final Context context;
    private final Display display;
    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseAuth.AuthStateListener authListener = this::changeAccount;
    private final SharedPreferences.OnSharedPreferenceChangeListener localListener = (prefs, key) -> render();
    private final List<HomeInboxStore.Entry> replies = new ArrayList<>();
    private SharedPreferences prefs;
    private ListenerRegistration registration;
    private String uid;
    private boolean active;
    private boolean failed;
    private boolean loading;
    private int generation;

    HomeInboxSession(Context context, Display display) {
        this.context = context.getApplicationContext();
        this.display = display;
    }

    void start() {
        if (active) return;
        active = true;
        auth.addAuthStateListener(authListener);
    }

    void stop() {
        if (!active) return;
        active = false;
        auth.removeAuthStateListener(authListener);
        detach();
        uid = null;
    }

    boolean isUnread(HomeInboxStore.Entry entry) {
        return uid != null && HomeInboxStore.isUnread(context, uid, entry);
    }

    void markRead(HomeInboxStore.Entry entry) {
        if (uid != null) HomeInboxStore.markRead(context, uid, Collections.singletonList(entry));
    }

    void markAllRead(List<HomeInboxStore.Entry> entries) {
        if (uid != null) HomeInboxStore.markRead(context, uid, entries);
    }

    private void changeAccount(FirebaseAuth auth) {
        if (!active) return;
        FirebaseUser user = auth.getCurrentUser();
        String account = user == null || user.isAnonymous() ? null : user.getUid();
        if (Objects.equals(account, uid) && prefs != null) return;
        detach();
        uid = account;
        if (uid != null) {
            prefs = HomeInboxStore.preferences(context, uid);
            prefs.registerOnSharedPreferenceChangeListener(localListener);
            loading = true;
            int request = generation;
            registration = HomeInboxStore.replyInbox(FirebaseFirestore.getInstance(), uid)
                    .orderBy("createdAt", Query.Direction.DESCENDING).limit(HomeInboxStore.REPLY_LIMIT)
                    .addSnapshotListener((snapshot, error) -> {
                        if (!active || request != generation) return;
                        loading = false;
                        failed = error != null;
                        if (snapshot != null) {
                            replies.clear();
                            snapshot.forEach(doc -> replies.add(HomeInboxStore.Entry.fromReply(doc)));
                        }
                        render();
                    });
        }
        render();
    }

    private void detach() {
        generation++;
        if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(localListener);
        if (registration != null) registration.remove();
        prefs = null;
        registration = null;
        replies.clear();
        failed = false;
        loading = false;
    }

    private void render() {
        FirebaseUser user = auth.getCurrentUser();
        String current = user == null || user.isAnonymous() ? null : user.getUid();
        if (!active || !Objects.equals(uid, current)) return;
        List<HomeInboxStore.Entry> entries = uid == null ? new ArrayList<>() : HomeInboxStore.episodes(context, uid);
        entries.addAll(replies);
        entries.sort(Comparator.comparingLong((HomeInboxStore.Entry e) -> e.at).reversed());
        display.show(entries, failed, loading);
    }
}
