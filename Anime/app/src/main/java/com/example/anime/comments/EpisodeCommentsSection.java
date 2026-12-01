package com.example.anime.comments;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.example.anime.R;
import com.example.anime.utils.CanonicalAnimeUtil;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/** Owns the discussion for the episode currently presented by the activity. */
public final class EpisodeCommentsSection {
    private final View root;
    private final View composer;
    private final LinearLayout list;
    private final TextView count;
    private final TextView recent;
    private final TextView popular;
    private final TextView message;
    private final TextView more;
    private final TextView replyTarget;
    private final TextView send;
    private final EditText input;
    private final CheckBox spoiler;
    private final LayoutInflater inflater;
    private final EpisodeCommentRepository repository = new EpisodeCommentRepository();
    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseAuth.AuthStateListener authListener = this::onAuthChanged;
    private final Set<String> visibleComments = new HashSet<>();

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

    public EpisodeCommentsSection(View root) {
        this.root = root;
        inflater = LayoutInflater.from(root.getContext());
        composer = root.findViewById(R.id.episodeCommentComposer);
        list = root.findViewById(R.id.episodeCommentsList);
        count = root.findViewById(R.id.episodeCommentCount);
        recent = root.findViewById(R.id.episodeCommentsRecent);
        popular = root.findViewById(R.id.episodeCommentsPopular);
        message = root.findViewById(R.id.episodeCommentsMessage);
        more = root.findViewById(R.id.episodeCommentsMore);
        replyTarget = root.findViewById(R.id.episodeCommentReplyTarget);
        send = root.findViewById(R.id.episodeCommentSend);
        input = root.findViewById(R.id.episodeCommentInput);
        spoiler = root.findViewById(R.id.episodeCommentSpoiler);
        input.setSaveEnabled(false);

        recent.setOnClickListener(view -> sort(false));
        popular.setOnClickListener(view -> sort(true));
        more.setOnClickListener(view -> loadPage());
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

    public void close() {
        auth.removeAuthStateListener(authListener);
        viewGeneration++;
        episodeGeneration++;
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
        root.setVisibility(episodeKey.isEmpty() ? View.GONE : View.VISIBLE);
        refresh();
    }

    private void sort(boolean byLikes) {
        if (sortByLikes == byLikes) return;
        sortByLikes = byLikes;
        refresh();
    }

    private void refresh() {
        int generation = ++viewGeneration;
        cursor = null;
        list.removeAllViews();
        visibleComments.clear();
        count.setVisibility(View.GONE);
        more.setVisibility(View.GONE);
        recent.setSelected(!sortByLikes);
        popular.setSelected(sortByLikes);
        recent.setVisibility(uid != null ? View.VISIBLE : View.GONE);
        popular.setVisibility(uid != null ? View.VISIBLE : View.GONE);
        composer.setVisibility(uid != null ? View.VISIBLE : View.GONE);
        if (episodeKey.isEmpty()) return;
        if (uid == null) {
            setMessage(R.string.episode_comment_login);
            return;
        }
        repository.count(episodeKey).addOnSuccessListener(value -> {
            if (generation != viewGeneration) return;
            count.setText(Long.toString(value));
            count.setVisibility(View.VISIBLE);
        });
        loadPage();
    }

    private void loadPage() {
        int generation = viewGeneration;
        if (cursor == null) setMessage(R.string.episode_comments_loading);
        more.setVisibility(View.GONE);
        repository.loadComments(episodeKey, sortByLikes, cursor).addOnCompleteListener(task -> {
            if (generation != viewGeneration) return;
            if (!task.isSuccessful()) {
                setMessage(R.string.episode_comments_error);
                showMore(R.string.episode_comment_retry);
                return;
            }
            List<DocumentSnapshot> documents = task.getResult().getDocuments();
            int shown = Math.min(documents.size(), EpisodeCommentRepository.COMMENTS_PER_PAGE);
            for (int i = 0; i < shown; i++) {
                DocumentSnapshot document = documents.get(i);
                if (visibleComments.add(document.getId())) addComment(document, list, false);
                cursor = document;
            }
            setMessage(visibleComments.isEmpty() ? R.string.episode_comments_empty : 0);
            if (documents.size() > shown) showMore(R.string.episode_comments_more);
        });
    }

    private void addComment(DocumentSnapshot document, LinearLayout container, boolean isReply) {
        View row = inflater.inflate(R.layout.item_episode_comment, container, false);
        TextView avatar = row.findViewById(R.id.commentAvatar);
        TextView author = row.findViewById(R.id.commentAuthor);
        TextView time = row.findViewById(R.id.commentTime);
        TextView body = row.findViewById(R.id.commentBody);
        TextView reveal = row.findViewById(R.id.commentReveal);
        String name = document.getString("authorName");
        if (name == null || name.trim().isEmpty()) name = EpisodeCommentRepository.GUEST_NAME;
        String initials = name.substring(0, name.offsetByCodePoints(0, Math.min(2, name.codePointCount(0, name.length()))));
        avatar.setText(initials.toUpperCase(Locale.getDefault()));
        avatar.setBackgroundTintList(ColorStateList.valueOf(color(avatarColor(document.getString("authorId")))));
        author.setText(name);
        Date timestamp = document.getDate("createdAt");
        if (timestamp == null) time.setText(R.string.episode_comment_just_now);
        else time.setText(DateUtils.getRelativeTimeSpanString(timestamp.getTime(), System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE));
        body.setText(document.getString("text"));
        if (Boolean.TRUE.equals(document.getBoolean("spoiler"))) {
            body.setVisibility(View.GONE);
            reveal.setVisibility(View.VISIBLE);
            reveal.setOnClickListener(view -> {
                boolean hidden = body.getVisibility() != View.VISIBLE;
                body.setVisibility(hidden ? View.VISIBLE : View.GONE);
                reveal.setText(hidden ? R.string.episode_comment_hide : R.string.episode_comment_reveal);
            });
        }

        container.addView(row);
        if (isReply) {
            row.setBackgroundResource(R.drawable.episode_reply);
            int padding = Math.round(12 * root.getResources().getDisplayMetrics().density);
            row.setPadding(padding, padding, padding, padding);
            row.findViewById(R.id.commentActions).setVisibility(View.GONE);
            return;
        }
        String parent = document.getId();
        String replyName = name;
        row.findViewById(R.id.commentReply).setOnClickListener(view -> beginReply(parent, replyName));
        TextView like = row.findViewById(R.id.commentLike);
        Long totalLikes = document.getLong("likes");
        new Vote(like, parent, totalLikes == null ? 0 : totalLikes).load();
        new Replies(row, parent).load();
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
        boolean isReply = replyTo != null;
        sending = true;
        updateComposer();
        repository.post(episodeKey, replyTo, uid, text, spoiler.isChecked()).addOnCompleteListener(task -> {
            if (generation != episodeGeneration) return;
            sending = false;
            if (!task.isSuccessful()) {
                toast(R.string.episode_comment_send_error);
                updateComposer();
                return;
            }
            if (isReply) finishReply();
            else {
                input.setText("");
                spoiler.setChecked(false);
                sortByLikes = false;
            }
            refresh();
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
        private boolean liked;

        Vote(TextView button, String commentId, long count) {
            this.button = button;
            this.commentId = commentId;
            this.count = count;
            render();
        }

        void load() {
            button.setEnabled(false);
            repository.isLiked(episodeKey, commentId, uid).addOnCompleteListener(task -> {
                if (generation != viewGeneration) return;
                button.setEnabled(true);
                if (task.isSuccessful()) {
                    liked = task.getResult();
                    render();
                    button.setOnClickListener(view -> toggle());
                } else {
                    button.setOnClickListener(view -> load());
                }
            });
        }

        private void toggle() {
            button.setEnabled(false);
            boolean desired = !liked;
            repository.setLiked(episodeKey, commentId, uid, desired).addOnCompleteListener(task -> {
                if (generation != viewGeneration) return;
                button.setEnabled(true);
                if (!task.isSuccessful()) {
                    toast(R.string.episode_comment_like_error);
                    return;
                }
                liked = desired;
                count = task.getResult();
                render();
            });
        }

        private void render() {
            button.setText(Long.toString(count));
            button.setSelected(liked);
            button.setContentDescription(root.getResources().getString(
                    liked ? R.string.episode_comment_unlike : R.string.episode_comment_like, count));
            int tint = color(liked ? R.color.episode_detail_accent : R.color.episode_detail_muted);
            button.setTextColor(tint);
            button.setCompoundDrawableTintList(ColorStateList.valueOf(tint));
        }
    }

    private final class Replies {
        private final int generation = viewGeneration;
        private final String parent;
        private final LinearLayout container;
        private final TextView moreReplies;
        private DocumentSnapshot after;

        Replies(View row, String parent) {
            this.parent = parent;
            container = row.findViewById(R.id.commentReplies);
            moreReplies = row.findViewById(R.id.commentMoreReplies);
            moreReplies.setOnClickListener(view -> load());
        }

        void load() {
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
                    addComment(after, container, true);
                }
                if (documents.size() > shown) {
                    moreReplies.setText(R.string.episode_replies_more);
                    moreReplies.setVisibility(View.VISIBLE);
                }
            });
        }
    }
}
