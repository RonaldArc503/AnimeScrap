package com.example.anime.comments;

import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.inputmethod.InputMethodManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.content.ContextCompat;
import androidx.core.view.OneShotPreDrawListener;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;

import com.example.anime.R;
import com.example.anime.data.repository.ProfileMediaRepository;
import com.example.anime.models.ProfileMediaItem;
import com.example.anime.utils.CanonicalAnimeUtil;
import com.google.android.gms.tasks.Task;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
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
    private final NestedScrollView scroll;
    private final View root;
    private final View composer;
    private final LinearLayout list;
    private final TextView count;
    private final View sortOptions;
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
    private final String threadId;
    private final String notifiedReply;
    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseAuth.AuthStateListener authListener = this::onAuthChanged;
    private final Map<String, View> commentRows = new HashMap<>();
    private final Map<String, Replies> repliesByParent = new HashMap<>();
    private final Set<String> removedComments = new HashSet<>();
    private final Set<String> removedReplies = new HashSet<>();
    private final Map<String, Boolean> knownVotes = new HashMap<>();
    private final Rect visibleArea = new Rect();
    private final Runnable loadVisibleThread = this::loadWhenVisible;
    private final ViewTreeObserver.OnScrollChangedListener scrollObserver = this::updateVisibility;
    private final ViewTreeObserver.OnGlobalLayoutListener layoutObserver = this::updateVisibility;

    private String uid;
    private String episodeKey = "";
    private String episodeTitle = "";
    private String episodeUrl;
    private String replyTo;
    private boolean openReplyEditor;
    private String mainDraft = "";
    private boolean mainSpoiler;
    private int episodeNumber;
    private int viewGeneration;
    private int episodeGeneration;
    private boolean sortByLikes;
    private boolean requestedSortByLikes;
    private boolean sending;
    private DocumentSnapshot cursor;
    private Task<?> pageRequest;
    private List<EpisodeComment> postsDuringReplacement;
    private boolean foreground;
    private boolean visible;
    private boolean closed;
    private boolean hasMore;
    private boolean expandedReplies;
    private int pages;
    private long lastRequestAt = -1;

    public EpisodeCommentsSection(NestedScrollView scroll) {
        this(scroll, null, null, false, null);
    }

    public EpisodeCommentsSection(NestedScrollView scroll, @Nullable String threadId,
                                  @Nullable String notifiedReply, boolean respond, @Nullable ViewGroup replyFooter) {
        this.scroll = scroll;
        this.threadId = threadId;
        this.notifiedReply = notifiedReply;
        openReplyEditor = respond;
        root = scroll.findViewById(R.id.episodeComments);
        repository = new EpisodeCommentRepository(root.getContext());
        profileMedia = ProfileMediaRepository.getInstance(root.getContext());
        inflater = LayoutInflater.from(root.getContext());
        composer = root.findViewById(R.id.episodeCommentComposer);
        list = root.findViewById(R.id.episodeCommentsList);
        count = root.findViewById(R.id.episodeCommentCount);
        sortOptions = root.findViewById(R.id.episodeCommentsSort);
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
        if (replyFooter == null) {
            alignComposerWithKeyboard();
        } else {
            ((ViewGroup) composer.getParent()).removeView(composer);
            replyFooter.addView(composer);
        }

        recent.setOnClickListener(view -> sort(false));
        popular.setOnClickListener(view -> sort(true));
        more.setOnClickListener(view -> {
            if (threadId != null) refresh();
            else if (pageRequest == null) loadPage(sortByLikes, pages == 0);
        });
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
        showEpisodeByKey(key, title, url, number);
    }

    public void showEpisodeByKey(String key, String title, String url, int number) {
        if (key.equals(episodeKey)) return;
        episodeKey = key;
        episodeTitle = title == null ? "" : title;
        episodeUrl = url;
        episodeNumber = number;
        sortByLikes = false;
        resetThread();
    }

    private void alignComposerWithKeyboard() {
        View divider = root.findViewById(R.id.episodeCommentDivider);
        // A resize-triggered focus animation would override the divider alignment.
        input.setOnFocusChangeListener((view, focused) -> scroll.setSmoothScrollingEnabled(!focused));
        scroll.addOnLayoutChangeListener((view, left, top, right, bottom,
                oldLeft, oldTop, oldRight, oldBottom) -> {
            int viewportHeight = bottom - top;
            if (viewportHeight >= oldBottom - oldTop || !input.isShown() || !input.hasFocus()) return;
            WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(view);
            if (insets == null || !insets.isVisible(WindowInsetsCompat.Type.ime())) return;

            Rect visibleArea = new Rect();
            composer.getDrawingRect(visibleArea);
            scroll.offsetDescendantRectToMyCoords(composer, visibleArea);
            int composerTop = visibleArea.top;
            divider.getDrawingRect(visibleArea);
            scroll.offsetDescendantRectToMyCoords(divider, visibleArea);
            if (visibleArea.bottom - composerTop <= viewportHeight) {
                scroll.scrollTo(scroll.getScrollX(), visibleArea.bottom - viewportHeight);
                return;
            }
            if (input.getHeight() <= viewportHeight) input.getDrawingRect(visibleArea);
            else input.getFocusedRect(visibleArea);
            input.requestRectangleOnScreen(visibleArea, true);
        });
    }

    public void setForeground(boolean foreground) {
        this.foreground = foreground;
        updateVisibility();
        showPendingReplyEditor();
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
        pageRequest = null;
        postsDuringReplacement = null;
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
        if (!visible || uid == null || episodeKey.isEmpty() || pageRequest != null) return;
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
        pageRequest = null;
        postsDuringReplacement = null;
        clearRows();
        count.setVisibility(View.GONE);
        more.setVisibility(View.GONE);
        refreshAction.setVisibility(View.GONE);
        selectSort(sortByLikes);
        boolean canRead = !episodeKey.isEmpty() && uid != null;
        root.setVisibility(episodeKey.isEmpty() ? View.GONE : View.VISIBLE);
        sortOptions.setVisibility(canRead && threadId == null ? View.VISIBLE : View.GONE);
        composer.setVisibility(canRead && threadId == null ? View.VISIBLE : View.GONE);
        setMessage(canRead ? 0 : R.string.episode_comment_login);
        root.removeCallbacks(loadVisibleThread);
        visible = false;
        updateVisibility();
    }

    private void sort(boolean byLikes) {
        if (byLikes == (pageRequest == null ? sortByLikes : requestedSortByLikes)) return;
        loadPage(byLikes, true);
    }

    private void clearRows() {
        viewGeneration++;
        cursor = null;
        pages = 0;
        hasMore = false;
        expandedReplies = false;
        list.removeAllViews();
        commentRows.clear();
        repliesByParent.clear();
    }

    private void selectSort(boolean byLikes) {
        recent.setSelected(!byLikes);
        popular.setSelected(byLikes);
    }

    private void refresh() {
        if (pageRequest != null || !visible || uid == null || episodeKey.isEmpty()) return;
        if (threadId == null) loadPage(sortByLikes, true);
        else loadNotifiedThread();
    }

    private void loadNotifiedThread() {
        lastRequestAt = SystemClock.elapsedRealtime();
        setMessage(R.string.episode_comments_loading);
        more.setVisibility(View.GONE);
        Task<DocumentSnapshot> request = repository.loadThread(episodeKey, threadId);
        pageRequest = request;
        request.addOnCompleteListener(task -> {
            if (task != pageRequest) return;
            pageRequest = null;
            if (!task.isSuccessful()) {
                setMessage(R.string.episode_comments_error);
                showMore(R.string.episode_comment_retry);
                return;
            }
            if (task.getResult().exists()) addTopComment(EpisodeComment.from(task.getResult()), false);
            View row = commentRows.get(threadId);
            if (row == null) {
                setMessage(R.string.home_inbox_unavailable_thread);
                return;
            }
            setMessage(0);
            showPendingReplyEditor();
            repliesByParent.get(threadId).openNotification();
        });
    }

    private void showPendingReplyEditor() {
        if (!foreground || !openReplyEditor || !commentRows.containsKey(threadId)) return;
        openReplyEditor = false;
        beginReply(threadId, null);
    }

    private void loadPage(boolean byLikes, boolean replace) {
        if (!visible || uid == null || episodeKey.isEmpty()) return;
        requestedSortByLikes = byLikes;
        selectSort(byLikes);
        lastRequestAt = SystemClock.elapsedRealtime();
        DocumentSnapshot after = replace ? null : cursor;
        boolean keepResults = pages > 0 || !commentRows.isEmpty();
        if (!keepResults) {
            if (after == null) setMessage(R.string.episode_comments_loading);
            more.setVisibility(View.GONE);
            refreshAction.setVisibility(View.GONE);
        }
        List<EpisodeComment> localPosts = replace ? new ArrayList<>() : null;
        postsDuringReplacement = localPosts;
        Task<QuerySnapshot> request = repository.loadComments(episodeKey, byLikes, after);
        pageRequest = request;
        request.addOnCompleteListener(task -> {
            if (task != pageRequest) return;
            pageRequest = null;
            postsDuringReplacement = null;
            if (!task.isSuccessful()) {
                if (keepResults || !commentRows.isEmpty()) {
                    selectSort(sortByLikes);
                    toast(R.string.episode_comments_error);
                    return;
                }
                sortByLikes = byLikes;
                setMessage(R.string.episode_comments_error);
                showMore(R.string.episode_comment_retry);
                return;
            }

            if (replace) clearRows();
            sortByLikes = byLikes;
            pages++;
            List<DocumentSnapshot> documents = task.getResult().getDocuments();
            int shown = Math.min(documents.size(), EpisodeCommentRepository.COMMENTS_PER_PAGE);
            for (int i = 0; i < shown; i++) {
                cursor = documents.get(i);
                addTopComment(EpisodeComment.from(cursor), false);
            }
            if (localPosts != null) {
                for (EpisodeComment posted : localPosts) addTopComment(posted, !byLikes);
            }
            hasMore = documents.size() > shown;
            updateCount();
            setMessage(commentRows.isEmpty() && !hasMore ? R.string.episode_comments_empty : 0);
            if (hasMore) showMore(R.string.episode_comments_more);
            else more.setVisibility(View.GONE);
            refreshAction.setVisibility(View.VISIBLE);
        });
    }

    private void updateCount() {
        if (threadId != null) return;
        int loaded = commentRows.size();
        count.setText(hasMore ? root.getResources().getString(R.string.episode_comments_partial_count, loaded)
                : Integer.toString(loaded));
        count.setVisibility(View.VISIBLE);
    }

    private void addTopComment(EpisodeComment comment, boolean prepend) {
        if (comment.deleted || removedComments.contains(comment.id) || commentRows.containsKey(comment.id)) return;
        commentRows.put(comment.id, addComment(comment, list, null, prepend));
    }

    private View addComment(EpisodeComment comment, LinearLayout container, String parent, boolean prepend) {
        View row = inflater.inflate(R.layout.item_episode_comment, container, false);
        container.addView(row, prepend ? 0 : container.getChildCount());
        if (parent == null) {
            repliesByParent.put(comment.id, new Replies(row, comment.id));
        } else {
            View avatar = row.findViewById(R.id.commentAvatarFrame);
            ViewGroup.LayoutParams avatarSize = avatar.getLayoutParams();
            avatarSize.width = root.getResources().getDimensionPixelSize(R.dimen.episode_comment_reply_avatar);
            avatarSize.height = avatarSize.width;
            avatar.setLayoutParams(avatarSize);

            ViewGroup.MarginLayoutParams rowLayout = (ViewGroup.MarginLayoutParams) row.getLayoutParams();
            rowLayout.topMargin = root.getResources().getDimensionPixelSize(R.dimen.episode_comment_reply_spacing);
            row.setLayoutParams(rowLayout);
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
            row.findViewById(R.id.commentSpoilerBanner).setVisibility(View.VISIBLE);
            reveal.setOnClickListener(view -> {
                boolean hidden = body.getVisibility() != View.VISIBLE;
                body.setVisibility(hidden ? View.VISIBLE : View.GONE);
                reveal.setText(hidden ? R.string.episode_comment_hide : R.string.episode_comment_reveal);
            });
        }

        View menu = row.findViewById(R.id.commentMenu);
        boolean own = uid != null && uid.equals(comment.authorId);
        if (own) {
            menu.setVisibility(View.VISIBLE);
            menu.setOnClickListener(anchor -> showCommentMenu(anchor, parent, comment.id));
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

    private void showCommentMenu(View anchor, String parent, String id) {
        PopupMenu popup = new PopupMenu(anchor.getContext(), anchor);
        popup.getMenu().add(R.string.episode_comment_delete).setOnMenuItemClickListener(item -> {
            confirmDelete(parent, id, anchor);
            return true;
        });
        popup.show();
    }

    private void confirmDelete(String parent, String id, View action) {
        int generation = episodeGeneration;
        new AlertDialog.Builder(root.getContext())
                .setMessage(parent == null ? R.string.episode_comment_delete_confirm : R.string.episode_reply_delete_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.episode_comment_delete, (dialog, choice) -> {
                    if (generation != episodeGeneration) return;
                    action.setEnabled(false);
                    repository.delete(episodeKey, parent, id, uid).addOnCompleteListener(task -> {
                        if (generation != episodeGeneration) return;
                        if (!task.isSuccessful()) {
                            action.setEnabled(true);
                            toast(R.string.episode_comment_delete_error);
                            return;
                        }
                        if (parent == null) {
                            removedComments.add(id);
                            View row = commentRows.remove(id);
                            if (row != null) list.removeView(row);
                            repliesByParent.remove(id);
                            knownVotes.remove(id);
                            if (id.equals(replyTo)) finishReply();
                            updateCount();
                            setMessage(commentRows.isEmpty() && !hasMore ? R.string.episode_comments_empty : 0);
                        } else {
                            removedReplies.add(id);
                            Replies replies = repliesByParent.get(parent);
                            if (replies != null) replies.remove(id);
                        }
                    });
                }).show();
    }

    private void beginReply(String parent, @Nullable String name) {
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
        composer.setVisibility(View.VISIBLE);
        if (threadId == null) {
            replyTarget.setText(root.getResources().getString(R.string.episode_comment_reply_to, name));
        } else {
            replyTarget.setText(R.string.episode_thread_replying);
        }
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
        if (threadId != null) {
            input.clearFocus();
            composer.setVisibility(View.GONE);
            input.getContext().getSystemService(InputMethodManager.class)
                    .hideSoftInputFromWindow(input.getWindowToken(), 0);
        }
    }

    private void post() {
        String text = input.getText().toString().trim();
        if (text.isEmpty() || uid == null || sending) return;
        int generation = episodeGeneration;
        String parent = replyTo;
        sending = true;
        updateComposer();
        repository.post(episodeKey, parent, uid, text, spoiler.isChecked(), episodeTitle, episodeUrl, episodeNumber)
                .addOnCompleteListener(task -> {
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
                if (postsDuringReplacement != null) postsDuringReplacement.add(posted);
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
        send.setAlpha(send.isEnabled() ? 1f : 0.82f);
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
        int[] colors = { R.color.episode_comment_avatar_lavender, R.color.episode_comment_avatar_plum,
                R.color.episode_comment_avatar_teal, R.color.episode_comment_avatar_blue,
                R.color.episode_comment_avatar_gold };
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
            int tint = color(selected ? R.color.episode_comment_accent : R.color.episode_detail_muted);
            button.setTextColor(tint);
            button.setCompoundDrawableTintList(ColorStateList.valueOf(tint));
        }
    }

    private final class Replies {
        private final int generation = viewGeneration;
        private final String parent;
        private final LinearLayout container;
        private final TextView openReplies;
        private final TextView moreReplies;
        private final Map<String, View> rows = new HashMap<>();
        private DocumentSnapshot after;

        Replies(View row, String parent) {
            this.parent = parent;
            container = row.findViewById(R.id.commentReplies);
            openReplies = row.findViewById(R.id.commentOpenReplies);
            moreReplies = row.findViewById(R.id.commentMoreReplies);
            openReplies.setVisibility(View.VISIBLE);
            openReplies.setOnClickListener(view -> load(openReplies));
            moreReplies.setOnClickListener(view -> load(moreReplies));
        }

        void add(EpisodeComment reply, boolean prepend) {
            if (removedReplies.contains(reply.id) || rows.containsKey(reply.id)) return;
            expandedReplies = true;
            View row = addComment(reply, container, parent, prepend);
            rows.put(reply.id, row);
            if (reply.id.equals(notifiedReply)) {
                row.setBackgroundResource(R.drawable.episode_panel);
                OneShotPreDrawListener.add(row, () -> {
                    if (foreground && !input.hasFocus() && generation == viewGeneration) {
                        Rect bounds = new Rect();
                        row.getDrawingRect(bounds);
                        row.requestRectangleOnScreen(bounds, true);
                    }
                });
            }
        }

        void remove(String id) {
            View row = rows.remove(id);
            if (row != null) container.removeView(row);
        }

        void openNotification() {
            expandedReplies = true;
            if (notifiedReply == null) {
                load(openReplies);
                return;
            }
            openReplies.setVisibility(View.GONE);
            repository.loadReply(episodeKey, parent, notifiedReply).addOnCompleteListener(task -> {
                if (generation != viewGeneration || removedComments.contains(parent)) return;
                if (task.isSuccessful() && task.getResult().exists()) {
                    add(EpisodeComment.from(task.getResult()), true);
                }
                load(openReplies);
            });
        }

        void load(TextView trigger) {
            expandedReplies = true;
            trigger.setVisibility(View.GONE);
            repository.loadReplies(episodeKey, parent, after).addOnCompleteListener(task -> {
                if (generation != viewGeneration || removedComments.contains(parent)) return;
                if (!task.isSuccessful()) {
                    trigger.setText(R.string.episode_comment_retry_replies);
                    trigger.setVisibility(View.VISIBLE);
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
