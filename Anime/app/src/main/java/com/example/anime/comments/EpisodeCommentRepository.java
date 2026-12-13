package com.example.anime.comments;

import android.content.Context;

import com.example.anime.auth.SupabaseRegistrationGateway;
import com.example.anime.data.repository.ProfileMediaRepository;
import com.example.anime.ui.notifications.HomeInboxStore;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.TaskCompletionSource;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.Source;

import java.io.IOException;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

final class EpisodeCommentRepository {
    static final int COMMENTS_PER_PAGE = 10;
    static final int REPLIES_PER_PAGE = 3;
    static final String GUEST_NAME = "Usuario";
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final ProfileMediaRepository profileMedia;
    private final SupabaseRegistrationGateway gateway;

    EpisodeCommentRepository(Context context) {
        profileMedia = ProfileMediaRepository.getInstance(context);
        gateway = new SupabaseRegistrationGateway(context);
    }

    private CollectionReference comments(String episode) {
        return db.collection("episodeComments").document(episode).collection("comments");
    }

    private DocumentReference comment(String episode, String id) {
        return comments(episode).document(id);
    }

    private CollectionReference replies(String episode, String parent) {
        return comment(episode, parent).collection("replies");
    }

    Task<QuerySnapshot> loadComments(String episode, boolean popular, DocumentSnapshot after) {
        Query query = comments(episode).orderBy(popular ? "likes" : "createdAt", Query.Direction.DESCENDING);
        if (after != null) query = query.startAfter(after);
        return query.limit(COMMENTS_PER_PAGE + 1L).get(Source.SERVER);
    }

    Task<DocumentSnapshot> loadThread(String episode, String thread) {
        return comment(episode, thread).get(Source.SERVER);
    }

    Task<DocumentSnapshot> loadReply(String episode, String parent, String reply) {
        return replies(episode, parent).document(reply).get(Source.SERVER);
    }

    Task<QuerySnapshot> loadReplies(String episode, String parent, DocumentSnapshot after) {
        Query query = replies(episode, parent).orderBy("createdAt", Query.Direction.DESCENDING);
        if (after != null) query = query.startAfter(after);
        return query.limit(REPLIES_PER_PAGE + 1L).get(Source.SERVER);
    }

    Task<EpisodeComment> post(String episode, String parent, String uid, String text, boolean spoiler,
            String episodeTitle, String episodeUrl, int episodeNumber) {
        boolean isReply = parent != null;
        DocumentReference destination = (isReply ? replies(episode, parent) : comments(episode)).document();
        return db.collection("users").document(uid).get(Source.SERVER).onSuccessTask(profile -> {
            String username = profile.getString("username");
            String name = username == null || username.isEmpty() ? GUEST_NAME : username;
            String avatar = profile.getString("profileImageUrl");
            String publicAvatar = avatar != null && avatar.startsWith("https://res.cloudinary.com/")
                    && profileMedia.findAvatarById(avatar) != null ? avatar : null;
            Map<String, Object> data = new HashMap<>();
            data.put("authorId", uid);
            data.put("authorName", name);
            if (publicAvatar != null) data.put("authorAvatarUrl", publicAvatar);
            data.put("text", text);
            data.put("spoiler", spoiler);
            data.put("createdAt", FieldValue.serverTimestamp());
            if (!isReply) {
                data.put("likes", 0);
                Map<String, Object> withEpisode = new HashMap<>(data);
                withEpisode.put("episodeTitle", episodeTitle.substring(0, Math.min(episodeTitle.length(), 200)));
                withEpisode.put("episodeUrl", HomeInboxStore.safeEpisodeUrl(episodeUrl, episodeNumber));
                EpisodeComment created = new EpisodeComment(destination.getId(), uid, name, publicAvatar, text,
                        new Date(), spoiler, 0, false);
                return writeThread(destination, withEpisode, created).continueWithTask(task -> {
                    if (task.getException() instanceof FirebaseFirestoreException
                            && ((FirebaseFirestoreException) task.getException()).getCode()
                            == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        return writeThread(destination, data, created);
                    }
                    return task;
                });
            }
            return db.runTransaction(transaction -> {
                if (isReply) {
                    DocumentSnapshot thread = transaction.get(comment(episode, parent));
                    String owner = thread.getString("authorId");
                    if (!thread.exists() || Boolean.TRUE.equals(thread.getBoolean("deleted"))) {
                        throw new IllegalStateException("Comment no longer exists");
                    }
                    if (owner != null && !uid.equals(owner)) {
                        data.put("noticeOwner", owner);
                        Map<String, Object> notice = new HashMap<>();
                        notice.put("episode", episode);
                        notice.put("thread", parent);
                        notice.put("reply", destination.getId());
                        notice.put("threadKey", episode + "|" + parent);
                        notice.put("title", episodeTitle.substring(0, Math.min(episodeTitle.length(), 200)));
                        notice.put("url", HomeInboxStore.safeEpisodeUrl(episodeUrl, episodeNumber));
                        notice.put("number", episodeNumber);
                        notice.put("authorId", uid);
                        notice.put("authorName", name);
                        if (publicAvatar != null) notice.put("authorAvatarUrl", publicAvatar);
                        notice.put("spoiler", spoiler);
                        notice.put("preview", spoiler ? "" : text);
                        notice.put("createdAt", FieldValue.serverTimestamp());
                        transaction.set(HomeInboxStore.replyInbox(db, owner)
                                .document(HomeInboxStore.replyId(episode, parent, destination.getId())), notice);
                    }
                }
                transaction.set(destination, data);
                return new EpisodeComment(destination.getId(), uid, name, publicAvatar, text,
                        new Date(), spoiler, 0, false);
            });
        });
    }

    private Task<EpisodeComment> writeThread(DocumentReference destination, Map<String, Object> data,
                                             EpisodeComment created) {
        return db.runTransaction(transaction -> {
            transaction.set(destination, data);
            return created;
        });
    }

    Task<Void> delete(String episode, String parent, String id, String uid) {
        if (parent != null) {
            return db.runTransaction(transaction -> {
                DocumentReference reference = replies(episode, parent).document(id);
                DocumentSnapshot reply = transaction.get(reference);
                if (!reply.exists()) return null;
                String owner = reply.getString("noticeOwner");
                if (owner != null) transaction.delete(HomeInboxStore.replyInbox(db, owner)
                        .document(HomeInboxStore.replyId(episode, parent, id)));
                transaction.delete(reference);
                return null;
            });
        }

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || !user.getUid().equals(uid)) {
            return Tasks.forException(new IllegalStateException("Comment author must be signed in"));
        }
        return user.getIdToken(false).onSuccessTask(result -> {
            String token = result.getToken();
            if (token == null) return Tasks.forException(new IllegalStateException("Missing Firebase session"));
            TaskCompletionSource<Void> deletion = new TaskCompletionSource<>();
            gateway.deleteEpisodeThread(token, episode, id, new SupabaseRegistrationGateway.Result() {
                @Override public void onReady(String unused) { deletion.setResult(null); }
                @Override public void onError(String message) { deletion.setException(new IOException(message)); }
            });
            return deletion.getTask();
        });
    }

    private DocumentReference vote(String episode, String commentId, String uid) {
        return comment(episode, commentId).collection("likes").document(uid);
    }

    Task<DocumentSnapshot> cachedVote(String episode, String commentId, String uid) {
        return vote(episode, commentId, uid).get(Source.CACHE);
    }

    Task<VoteResult> toggleLike(String episode, String commentId, String uid) {
        DocumentReference comment = comment(episode, commentId);
        DocumentReference vote = vote(episode, commentId, uid);
        return db.runTransaction(transaction -> {
            DocumentSnapshot entry = transaction.get(comment);
            if (!entry.exists() || Boolean.TRUE.equals(entry.getBoolean("deleted"))) {
                throw new IllegalStateException("Comment no longer exists");
            }
            boolean liked = !transaction.get(vote).exists();
            Long count = entry.getLong("likes");
            if (count == null) throw new IllegalStateException("Comment has no vote count");
            long newCount = count + (liked ? 1 : -1);
            transaction.update(comment, "likes", newCount);
            if (liked) transaction.set(vote, Collections.singletonMap("createdAt", FieldValue.serverTimestamp()));
            else transaction.delete(vote);
            return new VoteResult(newCount, liked);
        });
    }

    static final class VoteResult {
        final long count;
        final boolean liked;

        VoteResult(long count, boolean liked) {
            this.count = count;
            this.liked = liked;
        }
    }
}
