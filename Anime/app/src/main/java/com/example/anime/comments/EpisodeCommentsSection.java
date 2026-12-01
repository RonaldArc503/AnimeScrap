package com.example.anime.comments;

import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.inputmethod.InputMethodManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;

import com.example.anime.R;
import com.example.anime.data.repository.ProfileMediaRepository;
import com.example.anime.models.ProfileMediaItem;
import com.example.anime.utils.CanonicalAnimeUtil;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Owns the discussion for the episode currently presented by the activity. */
public final class EpisodeCommentsSection {
    private static final long REFRESH_AFTER_MS = 120_000L;
    private static final long VISIBILITY_DELAY_MS = 250L;
    private final View root;
    private final View composer;
    private final LinearLayout list;
    private final TextView count;
    private final TextView recent;
    private final TextView popular;
    private final TextView message;
    private final TextView more;
    private final TextView refreshAction;
    private final TextView replyTarget;
    private final TextView send;
    private final EditText input;
    private final CheckBox spoiler;
    private final LayoutInflater inflater;
    private final EpisodeCommentRepository repository;
    private final ProfileMediaRepository profileMedia;
    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseAuth.AuthStateListener authListener = this::onAuthChanged;
    private final Map<String, View> commentRows = new HashMap<>();
    private final Map<String, Replies> repliesByParent = new HashMap<>();
    private final Set<String> liveComments = new HashSet<>();
    private final Set<String> removedComments = new HashSet<>();
    private final Set<String> removedReplies = new HashSet<>();
    private final Map<String, Boolean> knownVotes = new HashMap<>();
    private final Rect visibleArea = new Rect();
    private final Runnable loadVisibleThread = this::loadWhenVisible;
    private final ViewTreeObserver.OnScrollChangedListener scrollObserver = this::updateVisibility;
    private final ViewTreeObserver.OnGlobalLayoutListener layoutObserver = this::updateVisibility;

    private String uid;
    private String episodeKey = "";
    private String replyTo;
    private String mainDraft = "";
    private boolean mainSpoiler;
    private int episodeNumber;
    private int viewGeneration;
    private int episodeGeneration;
    private boolean sortByLikes;
    private boolean sending;
    private DocumentSnapshot cursor;
    private boolean foreground;
    private boolean visible;
    private boolean closed;
    private boolean loading;
    private boolean hasMore;
    private boolean expandedReplies;
    private int pages;
    private long lastRequestAt = -1;

    public EpisodeCommentsSection(View root) {
        this.root = root;
        repository = new EpisodeCommentRepository(root.getContext());
        profileMedia = ProfileMediaRepository.getInstance(root.getContext());
        inflater = LayoutInflater.from(root.getContext());
        composer = root.findViewById(R.id.episodeCommentComposer);
        list = root.findViewById(R.id.episodeCommentsList);
        count = root.findViewById(R.id.episodeCommentCount);
        recent = root.findViewById(R.id.episodeCommentsRecent);
        popular = root.findViewById(R.id.episodeCommentsPopular);
        message = root.findViewById(R.id.episodeCommentsMessage);
        more = root.findViewById(R.id.episodeCommentsMore);
        refreshAction = root.findViewById(R.id.episodeCommentsRefresh);
        replyTarget = root.findViewById(R.id.episodeCommentReplyTarget);
        send = root.findViewById(R.id.episodeCommentSend);
        input = root.findViewById(R.id.episodeCommentInput);
        spoiler = root.findViewById(R.id.episodeCommentSpoiler);
        input.setSaveEnabled(false);

        recent.setOnClickListener(view -> sort(false));
        popular.setOnClickListener(view -> sort(true));
        more.setOnClickListener(view -> loadPage());
        refreshAction.setOnClickListener(view -> refresh());
        replyTarget.setOnClickListener(view -> finishReply());
        send.setOnClickListener(view -> post());
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                updateComposer();
            }
            @Override public void afterTextChanged(Editable text) {}
        });
        root.setVisibility(View.GONE);
        onAuthChanged(auth);
        auth.addAuthStateListener(authListener);
        root.getViewTreeObserver().addOnScrollChangedListener(scrollObserver);
        root.getViewTreeObserver().addOnGlobalLayoutListener(layoutObserver);
    }

    public void showEpisode(String title, String url, int number) {
        String anime = CanonicalAnimeUtil.getCanonicalAnimeId(title, url);
        String key = "";
        if (!anime.isEmpty() && number >= 0) {
            key = number == 0 ? anime + "#ep_0" : CanonicalAnimeUtil.getCanonicalEpisodeKey(anime, number);
        }
        if (key.equals(episodeKey)) return;
        episodeKey = key;
        episodeNumber = number;
        sortByLikes = false;
        resetThread();
    }

    public void setForeground(boolean foreground) {
        this.foreground = foreground;
        updateVisibility();
    }

    public void close() {
        closed = true;
        root.removeCallbacks(loadVisibleThread);
        ViewTreeObserver observer = root.getViewTreeObserver();
        if (observer.isAlive()) {
            observer.removeOnScrollChangedListener(scrollObserver);
            observer.removeOnGlobalLayoutListener(layoutObserver);
        }
        auth.removeAuthStateListener(authListener);
        viewGeneration++;
        episodeGeneration++;
    }

    private void updateVisibility() {
        boolean nowVisible = !closed && foreground && root.isShown()
                && root.getGlobalVisibleRect(visibleArea)
                && visibleArea.height() >= Math.round(40 * root.getResources().getDisplayMetrics().density);
        if (nowVisible == visible) return;
        visible = nowVisible;
        root.removeCallbacks(loadVisibleThread);
        if (visible) root.postDelayed(loadVisibleThread, VISIBILITY_DELAY_MS);
    }

    private void loadWhenVisible() {
        if (!visible || uid == null || episodeKey.isEmpty() || loading) return;
        if (lastRequestAt < 0 || (pages <= 1 && !expandedReplies && replyTo == null && !sending
                && SystemClock.elapsedRealtime() - lastRequestAt >= REFRESH_AFTER_MS)) {
            refresh();
        }
    }

    private void onAuthChanged(FirebaseAuth auth) {
        FirebaseUser user = auth.getCurrentUser();
        String newUid = user == null || user.isAnonymous() ? null : user.getUid();
        if (Objects.equals(uid, newUid)) return;
        uid = newUid;
        resetThread();
    }

    private void resetThread() {
        episodeGeneration++;
        sending = false;
        replyTo = null;
        mainDraft = "";
        mainSpoiler = false;
        input.setText("");
        spoiler.setChecked(false);
        updateComposer();
        removedComments.clear();
        removedReplies.clear();
        knownVotes.clear();
        lastRequestAt = -1;
        clearResults();
        boolean canRead = !episodeKey.isEmpty() && uid != null;
        root.setVisibility(episodeKey.isEmpty() ? View.GONE : View.VISIBLE);
        recent.setVisibility(canRead ? View.VISIBLE : View.GONE);
        popular.setVisibility(canRead ? View.VISIBLE : View.GONE);
        composer.setVisibility(canRead ? View.VISIBLE : View.GONE);
        setMessage(canRead ? 0 : R.string.episode_comment_login);
        root.removeCallbacks(loadVisibleThread);
        visible = false;
        updateVisibility();
    }

    private void sort(boolean byLikes) {
        if (sortByLikes == byLikes) return;
        sortByLikes = byLikes;
        refresh();
    }

    private void clearResults() {
        viewGeneration++;
        cursor = null;
        pages = 0;
        hasMore = false;
        loading = false;
        expandedReplies = false;
        list.removeAllViews();
        commentRows.clear();
        repliesByParent.clear();
        liveComments.clear();
        count.setVisibility(View.GONE);
        more.setVisibility(View.GONE);
        refreshAction.setVisibility(View.GONE);
        recent.setSelected(!sortByLikes);
        popular.setSelected(sortByLikes);
    }

    private void refresh() {
        if (!visible || uid == null || episodeKey.isEmpty()) return;
        clearResults();
        loadPage();
    }

    private void loadPage() {
        if (loading || !visible || uid == null) return;
        loading = true;
        lastRequestAt = SystemClock.elapsedRealtime();
        int generation = viewGeneration;
        if (cursor == null) setMessage(R.string.episode_comments_loading);
        more.setVisibility(View.GONE);
        refreshAction.setVisibility(View.GONE);
        repository.loadComments(episodeKey, sortByLikes, cursor).addOnCompleteListener(task -> {
            if (generation != viewGeneration) return;
            loading = false;
            if (!task.isSuccessful()) {
                setMessage(R.string.episode_comments_error);
                showMore(R.string.episode_comment_retry);
                return;
            }

            pages++;
            List<DocumentSnapshot> documents = task.getResult().getDocuments();
            int shown = Math.min(documents.size(), EpisodeCommentRepository.COMMENTS_PER_PAGE);
            for (int i = 0; i < shown; i++) {
                cursor = documents.get(i);
                addTopComment(EpisodeComment.from(cursor), false);
            }
            hasMore = documents.size() > shown;
            updateCount();
            setMessage(commentRows.isEmpty() ? R.string.episode_comments_empty : 0);
            if (hasMore) showMore(R.string.episode_comments_more);
            refreshAction.setVisibility(View.VISIBLE);
        });
    }

    private void updateCount() {
        int loaded = liveComments.size();
        count.setText(hasMore ? root.getResources().getString(R.string.episode_comments_partial_count, loaded)
                : Integer.toString(loaded));
        count.setVisibility(View.VISIBLE);
    }

    private void addTopComment(EpisodeComment comment, boolean prepend) {
        if (commentRows.containsKey(comment.id)) return;
        View row = addComment(comment, list, null, prepend);
        commentRows.put(comment.id, row);
        if (!comment.deleted && !removedComments.contains(comment.id)) liveComments.add(comment.id);
    }

    private View addComment(EpisodeComment comment, LinearLayout container, String parent, boolean prepend) {
        View row = inflater.inflate(R.layout.item_episode_comment, container, false);
        container.addView(row, prepend ? 0 : container.getChildCount());
        if (parent == null) {
            repliesByParent.put(comment.id, new Replies(row, comment.id));
            if (comment.deleted || removedComments.contains(comment.id)) {
                showDeleted(row);
                return row;
            }
        } else {
            row.setBackgroundResource(R.drawable.episode_reply);
            int padding = Math.round(12 * root.getResources().getDisplayMetrics().density);
            row.setPadding(padding, padding, padding, padding);
        }

        String name = comment.authorName == null || comment.authorName.trim().isEmpty()
                ? EpisodeCommentRepository.GUEST_NAME : comment.authorName;
        bindAvatar(row, name, comment);
        TextView author = row.findViewById(R.id.commentAuthor);
        TextView time = row.findViewById(R.id.commentTime);
        TextView body = row.findViewById(R.id.commentBody);
        TextView reveal = row.findViewById(R.id.commentReveal);
        author.setText(name);
        if (comment.createdAt == null) time.setText(R.string.episode_comment_just_now);
        else time.setText(DateUtils.getRelativeTimeSpanString(comment.createdAt.getTime(), System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE));
        body.setText(comment.text);
        if (comment.spoiler) {
            body.setVisibility(View.GONE);
            reveal.setVisibility(View.VISIBLE);
            reveal.setOnClickListener(view -> {
                boolean hidden = body.getVisibility() != View.VISIBLE;
                body.setVisibility(hidden ? View.VISIBLE : View.GONE);
                reveal.setText(hidden ? R.string.episode_comment_hide : R.string.episode_comment_reveal);
            });
        }

        View delete = row.findViewById(R.id.commentDelete);
        boolean own = uid != null && uid.equals(comment.authorId);
        if (own) {
            delete.setVisibility(View.VISIBLE);
            delete.setOnClickListener(view -> confirmDelete(parent, comment.id, delete));
        }
        TextView like = row.findViewById(R.id.commentLike);
        View reply = row.findViewById(R.id.commentReply);
        if (parent == null) {
            new Vote(like, comment.id, comment.likes).bind();
            reply.setOnClickListener(view -> beginReply(comment.id, name));
        } else {
            like.setVisibility(View.GONE);
            reply.setVisibility(View.GONE);
            if (!own) row.findViewById(R.id.commentActions).setVisibility(View.GONE);
        }
        return row;
    }

    private void bindAvatar(View row, String name, EpisodeComment comment) {
        TextView initialsView = row.findViewById(R.id.commentAvatar);
        String initials = name.substring(0, name.offsetByCodePoints(0, Math.min(2, name.codePointCount(0, name.length()))));
        initialsView.setText(initials.toUpperCase(Locale.getDefault()));
        initialsView.setBackgroundTintList(ColorStateList.valueOf(color(avatarColor(comment.authorId))));
        ProfileMediaItem avatar = profileMedia.findAvatarById(comment.avatarUrl);
        if (avatar != null) {
            ImageView image = row.findViewById(R.id.commentAvatarImage);
            Glide.with(image).load(avatar.getOptimizedUrl()).circleCrop()
                    .diskCacheStrategy(DiskCacheStrategy.RESOURCE).into(image);
        }
    }

    private void confirmDelete(String parent, String id, View action) {
        int generation = episodeGeneration;
        new AlertDialog.Builder(root.getContext())
                .setMessage(parent == null ? R.string.episode_comment_delete_confirm : R.string.episode_reply_delete_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.episode_comment_delete, (dialog, choice) -> {
                    if (generation != episodeGeneration) return;
                    action.setEnabled(false);
                    repository.delete(episodeKey, parent, id).addOnCompleteListener(task -> {
                        if (generation != episodeGeneration) return;
                        if (!task.isSuccessful()) {
                            action.setEnabled(true);
                            toast(R.string.episode_comment_delete_error);
                            return;
                        }
                        if (parent == null) {
                            removedComments.add(id);
                            liveComments.remove(id);
                            View row = commentRows.get(id);
                            if (row != null) showDeleted(row);
                            if (id.equals(replyTo)) finishReply();
                            updateCount();
                        } else {
                            removedReplies.add(id);
                            Replies replies = repliesByParent.get(parent);
                            if (replies != null) replies.remove(id);
                        }
                    });
                }).show();
    }

    private void showDeleted(View row) {
        TextView body = row.findViewById(R.id.commentBody);
        body.setText(R.string.episode_comment_deleted);
        body.setTextColor(color(R.color.episode_detail_muted));
        body.setVisibility(View.VISIBLE);
        row.findViewById(R.id.commentReveal).setVisibility(View.GONE);
        row.findViewById(R.id.commentActions).setVisibility(View.GONE);
        row.findViewById(R.id.commentAvatarContainer).setVisibility(View.INVISIBLE);
        row.findViewById(R.id.commentAuthor).setVisibility(View.GONE);
        row.findViewById(R.id.commentTime).setVisibility(View.GONE);
        ImageView image = row.findViewById(R.id.commentAvatarImage);
        Glide.with(image).clear(image);
    }

    private void beginReply(String parent, String name) {
        if (sending || uid == null) return;
        if (replyTo == null) {
            mainDraft = input.getText().toString();
            mainSpoiler = spoiler.isChecked();
        }
        if (!parent.equals(replyTo)) {
            replyTo = parent;
            input.setText("");
            spoiler.setChecked(false);
        }
        replyTarget.setText(root.getResources().getString(R.string.episode_comment_reply_to, name));
        updateComposer();
        input.requestFocus();
        input.post(() -> {
            if (input.hasFocus() && parent.equals(replyTo)) {
                input.getContext().getSystemService(InputMethodManager.class)
                        .showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    private void finishReply() {
        if (sending || replyTo == null) return;
        replyTo = null;
        input.setText(mainDraft);
        spoiler.setChecked(mainSpoiler);
        mainDraft = "";
        mainSpoiler = false;
        updateComposer();
    }

    private void post() {
        String text = input.getText().toString().trim();
        if (text.isEmpty() || uid == null || sending) return;
        int generation = episodeGeneration;
        String parent = replyTo;
        sending = true;
        updateComposer();
        repository.post(episodeKey, parent, uid, text, spoiler.isChecked()).addOnCompleteListener(task -> {
            if (generation != episodeGeneration) return;
            sending = false;
            if (!task.isSuccessful()) {
                toast(R.string.episode_comment_send_error);
                updateComposer();
                return;
            }
            EpisodeComment posted = task.getResult();
            if (parent != null) {
                finishReply();
                Replies replies = repliesByParent.get(parent);
                if (replies != null) replies.add(posted, true);
            } else {
                input.setText("");
                spoiler.setChecked(false);
                addTopComment(posted, !sortByLikes);
                updateCount();
                setMessage(0);
            }
            updateComposer();
        });
    }

    private void updateComposer() {
        replyTarget.setVisibility(replyTo == null ? View.GONE : View.VISIBLE);
        replyTarget.setEnabled(!sending);
        if (replyTo != null) input.setHint(R.string.episode_comment_reply_hint);
        else input.setHint(root.getResources().getString(R.string.episode_comment_hint, episodeNumber));
        input.setEnabled(!sending);
        spoiler.setEnabled(!sending);
        send.setEnabled(!sending && !input.getText().toString().trim().isEmpty());
        send.setAlpha(send.isEnabled() ? 1f : 0.65f);
    }

    private void setMessage(int text) {
        if (text != 0) message.setText(text);
        message.setVisibility(text != 0 ? View.VISIBLE : View.GONE);
    }

    private void showMore(int label) {
        more.setText(label);
        more.setVisibility(View.VISIBLE);
    }

    private void toast(int message) {
        Toast.makeText(root.getContext(), message, Toast.LENGTH_SHORT).show();
    }

    private int color(int resource) {
        return ContextCompat.getColor(root.getContext(), resource);
    }

    private static int avatarColor(String author) {
        int[] colors = { R.color.episode_detail_accent, R.color.episode_detail_pink,
                R.color.episode_detail_green, R.color.episode_detail_muted };
        return colors[Math.floorMod(author == null ? 0 : author.hashCode(), colors.length)];
    }

    private final class Vote {
        private final int generation = viewGeneration;
        private final TextView button;
        private final String commentId;
        private long count;
        private Boolean liked;

        Vote(TextView button, String commentId, long count) {
            this.button = button;
            this.commentId = commentId;
            this.count = count;
            liked = knownVotes.get(commentId);
        }

        void bind() {
            render();
            button.setOnClickListener(view -> toggle());
            if (liked != null) return;
            repository.cachedVote(episodeKey, commentId, uid).addOnSuccessListener(vote -> {
                if (generation != viewGeneration || !button.isEnabled() || liked != null) return;
                liked = vote.exists();
                render();
            });
        }

        private void toggle() {
            button.setEnabled(false);
            int episode = episodeGeneration;
            repository.toggleLike(episodeKey, commentId, uid).addOnCompleteListener(task -> {
                if (episode != episodeGeneration || removedComments.contains(commentId)) return;
                if (task.isSuccessful()) knownVotes.put(commentId, task.getResult().liked);
                if (generation != viewGeneration) return;
                button.setEnabled(true);
                if (!task.isSuccessful()) {
                    toast(R.string.episode_comment_like_error);
                    return;
                }
                liked = task.getResult().liked;
                count = task.getResult().count;
                render();
            });
        }

        private void render() {
            boolean selected = Boolean.TRUE.equals(liked);
            button.setText(Long.toString(count));
            button.setSelected(selected);
            int label = liked == null ? R.string.episode_comment_toggle_like
                    : (selected ? R.string.episode_comment_unlike : R.string.episode_comment_like);
            button.setContentDescription(root.getResources().getString(label, count));
            int tint = color(selected ? R.color.episode_detail_accent : R.color.episode_detail_muted);
            button.setTextColor(tint);
            button.setCompoundDrawableTintList(ColorStateList.valueOf(tint));
        }
    }

    private final class Replies {
        private final int generation = viewGeneration;
        private final String parent;
        private final LinearLayout container;
        private final TextView moreReplies;
        private final Map<String, View> rows = new HashMap<>();
        private DocumentSnapshot after;

        Replies(View row, String parent) {
            this.parent = parent;
            container = row.findViewById(R.id.commentReplies);
            moreReplies = row.findViewById(R.id.commentMoreReplies);
            moreReplies.setText(R.string.episode_replies_open);
            moreReplies.setVisibility(View.VISIBLE);
            moreReplies.setOnClickListener(view -> load());
        }

        void add(EpisodeComment reply, boolean prepend) {
            if (removedReplies.contains(reply.id) || rows.containsKey(reply.id)) return;
            expandedReplies = true;
            rows.put(reply.id, addComment(reply, container, parent, prepend));
        }

        void remove(String id) {
            View row = rows.remove(id);
            if (row != null) container.removeView(row);
        }

        void load() {
            expandedReplies = true;
            moreReplies.setVisibility(View.GONE);
            repository.loadReplies(episodeKey, parent, after).addOnCompleteListener(task -> {
                if (generation != viewGeneration) return;
                if (!task.isSuccessful()) {
                    moreReplies.setText(R.string.episode_comment_retry_replies);
                    moreReplies.setVisibility(View.VISIBLE);
                    return;
                }
                List<DocumentSnapshot> documents = task.getResult().getDocuments();
                int shown = Math.min(documents.size(), EpisodeCommentRepository.REPLIES_PER_PAGE);
                for (int i = 0; i < shown; i++) {
                    after = documents.get(i);
                    add(EpisodeComment.from(after), false);
                }
                if (documents.size() > shown) {
                    moreReplies.setText(R.string.episode_replies_more);
                    moreReplies.setVisibility(View.VISIBLE);
                } else if (rows.isEmpty()) {
                    toast(R.string.episode_replies_empty);
                }
            });
        }
    }
}
