package com.example.anime.home;

import com.example.anime.data.remote.FirestoreService;
import com.example.anime.models.AnimeItem;
import com.example.anime.utils.ArtworkUrls;
import com.example.anime.utils.CanonicalAnimeUtil;
import com.example.anime.utils.LocalJsonCacheManager;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldPath;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.Source;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** No listeners, collection scans, per-title web probes or writes from discovery. */
final class FirebaseDubbedCatalogSource implements DubbedCatalogRepository.Source {
    private final LocalJsonCacheManager local;
    private final Map<String, Task<QuerySnapshot>> pending = new LinkedHashMap<>();
    private static final long REQUEST_TIMEOUT_MS = 12_000L;

    FirebaseDubbedCatalogSource(LocalJsonCacheManager local) { this.local = local; }

    @Override public DubbedCatalogRepository.Page fetch(String after) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(REQUEST_TIMEOUT_MS);
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        Query query = db.collection(FirestoreService.COLLECTION_CATALOGO_AUDIO)
                .whereEqualTo("hasDub", true).orderBy(FieldPath.documentId()).limit(DubbedCatalogRepository.PAGE_SIZE);
        if (!after.isEmpty()) query = query.startAfter(after);
        QuerySnapshot snapshot = read("audio:" + after, query, deadline);
        List<AnimeItem> known = knownCards();
        List<DocumentSnapshot> records = new ArrayList<>(snapshot.getDocuments());
        List<String> legacyTitles = new ArrayList<>();
        for (DocumentSnapshot doc : snapshot.getDocuments()) {
            String title = value(doc.getString("title"));
            if (title.isEmpty() || !DubbedCatalogCards.safeDetailUrl(doc.getString("detailUrl")).isEmpty()
                    || !DubbedCatalogCards.legacyUrl(doc.getString("slug"), doc.getString("source")).isEmpty()) continue;
            boolean found = false;
            String id = CanonicalAnimeUtil.getCanonicalAnimeId(title, null);
            for (AnimeItem item : known) {
                if (item != null && id.equals(CanonicalAnimeUtil.getCanonicalAnimeId(item.getTitulo(), item.getDetailUrl()))
                        && !DubbedCatalogCards.safeDetailUrl(item.getDetailUrl()).isEmpty()) { found = true; break; }
            }
            if (!found && legacyTitles.size() < 10 && !legacyTitles.contains(title)) legacyTitles.add(title);
        }
        if (!legacyTitles.isEmpty()) {
            // One bounded batch for old canonical IDs; their companion alias retains the provider slug.
            // No hasDub compound filter/index: candidates are validated below.
            records.addAll(read("aliases:" + legacyTitles, db.collection(FirestoreService.COLLECTION_CATALOGO_AUDIO)
                    .whereIn("title", legacyTitles).limit(DubbedCatalogRepository.PAGE_SIZE), deadline).getDocuments());
        }
        Map<String, AnimeItem> cards = new LinkedHashMap<>();
        Map<String, String> metadataKeys = new LinkedHashMap<>();
        for (DocumentSnapshot doc : records) {
            if (!Boolean.TRUE.equals(doc.getBoolean("hasDub"))) continue;
            String title = value(doc.getString("title"));
            if (title.isEmpty()) continue;
            String identity = CanonicalAnimeUtil.getCanonicalAnimeId(title, null);
            if (identity.isEmpty()) continue;
            String url = DubbedCatalogCards.safeDetailUrl(doc.getString("detailUrl"));
            String poster = ArtworkUrls.permanentOrEmpty(doc.getString("poster"));
            for (AnimeItem item : known) {
                if (item == null) continue;
                if (!identity.equals(CanonicalAnimeUtil.getCanonicalAnimeId(item.getTitulo(), item.getDetailUrl()))) continue;
                if (url.isEmpty()) url = DubbedCatalogCards.safeDetailUrl(item.getDetailUrl());
                if (poster.isEmpty()) poster = ArtworkUrls.permanentOrEmpty(item.getAnimePosterUrl());
                if (poster.isEmpty()) poster = ArtworkUrls.permanentOrEmpty(item.getImagenUrl());
            }
            if (url.isEmpty()) url = DubbedCatalogCards.legacyUrl(doc.getString("slug"), doc.getString("source"));
            AnimeItem card = cards.get(identity);
            if (card == null) {
                card = new AnimeItem(title, "", poster, url, 0);
                card.setAnime(true); card.setHasLatino(true);
                card.setCatalogMetadataSource("firebase:catalogo_audio");
                cards.put(identity, card);
            } else {
                if (value(card.getDetailUrl()).isEmpty()) card.setDetailUrl(url);
                if (value(card.getImagenUrl()).isEmpty()) card.setImagenUrl(poster);
            }
            metadataKeys.put(identity, identity);
        }
        // At most PAGE_SIZE metadata documents, in batches; legacy cards need no per-anime query.
        List<String> missing = new ArrayList<>();
        for (Map.Entry<String, AnimeItem> entry : cards.entrySet()) {
            AnimeItem card = entry.getValue();
            if (!value(card.getDetailUrl()).isEmpty() && value(card.getImagenUrl()).isEmpty()) missing.add(metadataKeys.get(entry.getKey()));
        }
        for (int offset = 0; offset < missing.size(); offset += 10) {
            List<String> keys = missing.subList(offset, Math.min(offset + 10, missing.size()));
            Query metadata = db.collection(FirestoreService.COLLECTION_CATALOGO_METADATA)
                    .whereIn(FieldPath.documentId(), keys).limit(keys.size());
            // If artwork retrieval fails, keep the previous complete page; do not cache partial failures for 6h.
            QuerySnapshot posters = read("posters:" + keys, metadata, deadline);
            for (DocumentSnapshot doc : posters.getDocuments()) {
                AnimeItem card = cards.get(doc.getId());
                if (card != null) card.setImagenUrl(ArtworkUrls.permanentOrEmpty(doc.getString("poster")));
            }
        }
        List<AnimeItem> items = new ArrayList<>();
        for (AnimeItem card : cards.values()) {
            // Canonical title IDs are not provider slugs. Never fabricate a destination from them.
            if (value(card.getDetailUrl()).isEmpty()) continue;
            card.setFuente(DubbedCatalogCards.sourceFor(card.getDetailUrl()));
            items.add(card);
        }
        List<DocumentSnapshot> docs = snapshot.getDocuments();
        String cursor = docs.isEmpty() ? "" : docs.get(docs.size() - 1).getId();
        return new DubbedCatalogRepository.Page(items, cursor, docs.size() == DubbedCatalogRepository.PAGE_SIZE);
    }

    private QuerySnapshot read(String key, Query query, long deadline) throws Exception {
        long remaining = deadline - System.nanoTime();
        if (remaining <= 0) throw new java.util.concurrent.TimeoutException("Doblajes tardó demasiado");
        // Tasks.await timeout does not cancel the SDK task. Reuse it on retry instead of piling up requests.
        Task<QuerySnapshot> task = pending.get(key);
        if (task == null) {
            for (Task<QuerySnapshot> other : pending.values()) {
                if (!other.isComplete()) throw new java.io.IOException("Consulta anterior de doblajes pendiente");
            }
            task = query.get(Source.SERVER);
            pending.put(key, task);
        }
        try { return Tasks.await(task, remaining, TimeUnit.NANOSECONDS); }
        finally { if (task.isComplete()) pending.remove(key); }
    }

    private List<AnimeItem> knownCards() {
        List<AnimeItem> result = new ArrayList<>();
        result.addAll(local.parseAnimeItemList(local.getEntry(LocalJsonCacheManager.KEY_HOME_RECENTS)));
        result.addAll(local.parseAnimeItemList(local.getEntry(LocalJsonCacheManager.KEY_HOME_CAROUSEL)));
        for (HomeSectionsRepository.Section section : HomeSectionsRepository.activeSections()) {
            if (section.kind == HomeSectionsRepository.Kind.DUBBED) continue;
            result.addAll(local.parseAnimeItemList(local.getEntry(LocalJsonCacheManager.homeGenreKey(section.cacheKey))));
        }
        return result;
    }

    private static String value(String value) { return value == null ? "" : value.trim(); }
}
