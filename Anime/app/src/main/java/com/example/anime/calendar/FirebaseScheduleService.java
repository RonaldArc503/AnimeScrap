package com.example.anime.calendar;

import com.example.anime.models.AnimeScheduleWeek;
import com.example.anime.utils.GsonInstance;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.Source;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Shared weekly source cache. Blocking methods are only called on the repository IO thread. */
final class FirebaseScheduleService {
    private static final long LEASE_MS = 90_000;
    private final String owner = UUID.randomUUID().toString();

    static final class Snapshot {
        AnimeScheduleWeek week;
        long changedAt;
        boolean owned;
        boolean busy;
    }

    private DocumentReference document(ZoneId zone) {
        return FirebaseFirestore.getInstance().collection("global_catalog").document(ScheduleSnapshot.documentId(zone));
    }

    Snapshot read(ZoneId zone, long now) throws Exception {
        return parse(Tasks.await(document(zone).get(Source.SERVER), 8, TimeUnit.SECONDS), zone, now);
    }

    Snapshot claim(ZoneId zone, long localChange) throws Exception {
        DocumentReference reference = document(zone);
        return Tasks.await(FirebaseFirestore.getInstance().runTransaction(transaction -> {
            long now = System.currentTimeMillis();
            DocumentSnapshot doc = transaction.get(reference);
            Snapshot result = parse(doc, zone, now);
            if (fresh(result, now, zone, localChange)) return result;
            Long until = doc.getLong("leaseUntil");
            if (until != null && until > now && until <= now + ScheduleRefreshPolicy.FAILURE_BACKOFF_MS) {
                result.busy = true;
                return result;
            }
            Map<String, Object> lease = new HashMap<>();
            lease.put("leaseOwner", owner);
            lease.put("leaseUntil", now + LEASE_MS);
            transaction.set(reference, lease, SetOptions.merge());
            result.owned = true;
            return result;
        }), 10, TimeUnit.SECONDS);
    }

    static boolean fresh(Snapshot snapshot, long now, ZoneId zone, long changedAt) {
        return snapshot.week != null && !ScheduleRefreshPolicy.shouldRefresh(now, snapshot.week.checkedAt,
                0, Math.max(changedAt, snapshot.changedAt), true, ScheduleWeek.isCurrent(snapshot.week, now, zone));
    }

    void save(AnimeScheduleWeek week, boolean requireLease) throws Exception {
        String json = GsonInstance.getInstance().toJson(week);
        if (json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 700_000)
            throw new IllegalArgumentException("Calendar exceeds shared snapshot budget");
        String hash = ScheduleSnapshot.fingerprint(week);
        DocumentReference reference = document(ZoneId.of(week.zoneId));
        Tasks.await(FirebaseFirestore.getInstance().runTransaction(transaction -> {
            DocumentSnapshot current = transaction.get(reference);
            if (requireLease && !owner.equals(current.getString("leaseOwner"))) return false;
            Long checked = current.getLong("checkedAt");
            if (checked != null && checked > week.checkedAt) return false;
            Map<String, Object> data = new HashMap<>();
            data.put("schemaVersion", 1);
            data.put("source", "anilist");
            data.put("zoneId", week.zoneId);
            data.put("weekStart", week.weekStart);
            data.put("checkedAt", week.checkedAt);
            data.put("leaseUntil", 0L);
            data.put("leaseOwner", FieldValue.delete());
            if (!hash.equals(current.getString("contentHash"))) {
                data.put("contentHash", hash);
                data.put("schedule_json", json);
                data.put("updatedAt", week.checkedAt);
            }
            transaction.set(reference, data, SetOptions.merge());
            return true;
        }), 10, TimeUnit.SECONDS);
    }

    void failed(ZoneId zone) {
        DocumentReference reference = document(zone);
        FirebaseFirestore.getInstance().runTransaction(transaction -> {
            if (owner.equals(transaction.get(reference).getString("leaseOwner"))) {
                transaction.update(reference, "leaseUntil", System.currentTimeMillis() + ScheduleRefreshPolicy.FAILURE_BACKOFF_MS);
            }
            return null;
        });
    }

    private static Snapshot parse(DocumentSnapshot doc, ZoneId zone, long now) {
        Snapshot result = new Snapshot();
        if (!doc.exists()) return result;
        Long changed = doc.getLong("changedAt");
        result.changedAt = changed == null || changed > now ? 0 : changed;
        try {
            String json = doc.getString("schedule_json");
            Long checked = doc.getLong("checkedAt");
            if (json == null || json.length() > 700_000 || checked == null || checked <= 0 || checked > now) return result;
            AnimeScheduleWeek week = GsonInstance.getInstance().fromJson(json, AnimeScheduleWeek.class);
            ScheduleSnapshot.validate(week);
            if (!zone.getId().equals(week.zoneId) || !ScheduleSnapshot.fingerprint(week).equals(doc.getString("contentHash"))) return result;
            week.checkedAt = checked;
            result.week = week;
        } catch (RuntimeException invalid) { /* Invalid remote content never replaces the saved calendar. */ }
        return result;
    }
}
