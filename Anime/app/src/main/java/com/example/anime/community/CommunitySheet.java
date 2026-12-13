package com.example.anime.community;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.icu.text.RelativeDateTimeFormatter;
import android.icu.util.ULocale;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.FragmentManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.anime.AnimeDetailActivity;
import com.example.anime.R;
import com.example.anime.models.AnimeItem;
import com.example.anime.ui.notifications.EpisodeThreadActivity;
import com.example.anime.ui.notifications.HomeInboxStore;
import com.google.android.gms.tasks.Task;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.ArrayList;
import java.util.List;

public final class CommunitySheet extends BottomSheetDialogFragment {
    private static final String TAG = "community";
    private static final String RECOMMENDATIONS = "recommendations";
    private static final int SURFACE = 0xff12111f;
    private static final int CARD = 0xff1d1b31;
    private static final int BORDER = 0xff363251;
    private static final int TILE = 0xff282447;
    private static final int ACTIVE = 0xff5c50cf;
    private static final int INK = 0xfff4f0ff;
    private static final int MUTED = 0xffb4adc9;
    private static final int ACCENT = 0xffc5bcff;
    private static final RelativeDateTimeFormatter SPANISH_TIME = RelativeDateTimeFormatter.getInstance(
            ULocale.forLanguageTag("es"), null, RelativeDateTimeFormatter.Style.SHORT,
            android.icu.text.DisplayContext.CAPITALIZATION_NONE);

    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseAuth.AuthStateListener sessionListener = ignored -> onSessionChanged();
    private Feed<String> comments;
    private Feed<DocumentSnapshot> recommendations;
    private boolean showRecommendations;
    private String uid;
    private CommunityRepository repository;
    private RecyclerView list;
    private Cards cards;
    private TextView status;
    private MaterialButton generalTab, recommendationsTab, more;

    public static void show(FragmentManager manager, boolean recommendations) {
        if (manager.isStateSaved() || manager.findFragmentByTag(TAG) != null) return;
        CommunitySheet sheet = new CommunitySheet();
        Bundle arguments = new Bundle();
        arguments.putBoolean(RECOMMENDATIONS, recommendations);
        sheet.setArguments(arguments);
        sheet.showNow(manager, TAG);
    }

    @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                                      @Nullable Bundle savedInstanceState) {
        Context context = inflater.getContext();
        repository = new CommunityRepository(context);
        comments = new Feed<>();
        recommendations = new Feed<>();
        showRecommendations = (savedInstanceState == null ? requireArguments() : savedInstanceState)
                .getBoolean(RECOMMENDATIONS);

        LinearLayout root = column(context);
        root.setBackground(shape(context, SURFACE, 24, 0));
        root.setLayoutParams(new ViewGroup.LayoutParams(-1, -1));
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            var safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(dp(context, 16) + safe.left, dp(context, 8) + safe.top,
                    dp(context, 16) + safe.right, dp(context, 6) + safe.bottom);
            return insets;
        });
        root.setPadding(dp(context, 16), dp(context, 8), dp(context, 16), dp(context, 6));

        View handle = new View(context);
        handle.setBackground(shape(context, BORDER, 3, 0));
        LinearLayout.LayoutParams handleLayout = new LinearLayout.LayoutParams(dp(context, 36), dp(context, 4));
        handleLayout.gravity = Gravity.CENTER_HORIZONTAL;
        root.addView(handle, handleLayout);

        LinearLayout header = horizontal(context);
        TextView title = label(context, getString(R.string.community_title), 26, INK, true);
        title.setAccessibilityHeading(true);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        ImageButton close = iconButton(context, R.drawable.ic_community_close, R.string.community_close);
        header.addView(close, new LinearLayout.LayoutParams(dp(context, 48), dp(context, 48)));
        close.setOnClickListener(view -> dismiss());
        add(root, header, 6);

        LinearLayout tabs = horizontal(context);
        tabs.setBackground(shape(context, CARD, 28, 0));
        int inset = dp(context, 4);
        tabs.setPadding(inset, inset, inset, inset);
        generalTab = action(context, R.string.community_general);
        recommendationsTab = action(context, R.string.community_recommendations);
        tabs.addView(generalTab, new LinearLayout.LayoutParams(0, -2, 1));
        tabs.addView(recommendationsTab, new LinearLayout.LayoutParams(0, -2, 1));
        generalTab.setOnClickListener(view -> select(false));
        recommendationsTab.setOnClickListener(view -> select(true));
        add(root, tabs, 8);

        status = label(context, "", 14, MUTED, false);
        status.setGravity(Gravity.CENTER);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(root, status, 16);
        list = new RecyclerView(context);
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setItemAnimator(null);
        cards = new Cards();
        list.setAdapter(cards);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));

        more = action(context, R.string.community_load_more);
        more.setBackgroundTintList(ColorStateList.valueOf(CARD));
        more.setTextColor(ACCENT);
        more.setOnClickListener(view -> load());
        add(root, more, 4);
        sync();
        return root;
    }

    @Override public void onStart() {
        super.onStart();
        Dialog dialog = requireDialog();
        if (dialog instanceof BottomSheetDialog) {
            BottomSheetDialog sheet = (BottomSheetDialog) dialog;
            View frame = sheet.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (frame != null) {
                frame.getLayoutParams().height = ViewGroup.LayoutParams.MATCH_PARENT;
                frame.setBackgroundColor(Color.TRANSPARENT);
            }
            sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
            sheet.getBehavior().setSkipCollapsed(true);
        }
        ViewCompat.requestApplyInsets(requireView());
        auth.addAuthStateListener(sessionListener);
    }

    @Override public void onStop() {
        auth.removeAuthStateListener(sessionListener);
        super.onStop();
    }

    @Override public void onDestroyView() {
        list = null;
        cards = null;
        uid = null;
        super.onDestroyView();
    }

    @Override public void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putBoolean(RECOMMENDATIONS, showRecommendations);
        super.onSaveInstanceState(outState);
    }

    private void onSessionChanged() {
        if (list == null) return;
        FirebaseUser user = auth.getCurrentUser();
        String current = user == null || user.isAnonymous() ? null : user.getUid();
        if (!java.util.Objects.equals(uid, current)) {
            uid = current;
            comments = new Feed<>();
            recommendations = new Feed<>();
            list.scrollToPosition(0);
        }
        sync();
        if (uid != null && !active().loaded) load();
    }

    private void select(boolean recommendationsSelected) {
        if (showRecommendations == recommendationsSelected) return;
        showRecommendations = recommendationsSelected;
        list.scrollToPosition(0);
        sync();
        if (!active().loaded) load();
    }

    private Feed<?> active() {
        return showRecommendations ? recommendations : comments;
    }

    private void load() {
        FirebaseUser user = auth.getCurrentUser();
        if (uid == null || user == null || !uid.equals(user.getUid()) || active().loading) return;
        if (showRecommendations) {
            request(recommendations, repository.recommendations(recommendations.next));
        } else {
            request(comments, repository.comments(user, comments.next));
        }
    }

    private <C> void request(Feed<C> feed, Task<CommunityRepository.Page<C>> task) {
        feed.loading = true;
        feed.error = false;
        sync();
        task.addOnCompleteListener(result -> {
            if (list == null || (feed != comments && feed != recommendations)) return;
            feed.loading = false;
            feed.error = !result.isSuccessful();
            if (result.isSuccessful()) {
                CommunityRepository.Page<C> page = result.getResult();
                feed.posts.addAll(page.posts);
                feed.next = page.next;
                feed.loaded = true;
            }
            if (feed == active()) {
                sync();
                if (feed.posts.isEmpty() && feed.next != null && !feed.error) load();
            }
        });
    }

    private void sync() {
        styleTab(generalTab, !showRecommendations);
        styleTab(recommendationsTab, showRecommendations);
        Feed<?> feed = active();
        cards.posts = feed.posts;
        cards.notifyDataSetChanged();

        int feedback = 0;
        if (uid == null) feedback = R.string.community_signed_out;
        else if (feed.error) feedback = feed.posts.isEmpty() ? R.string.community_load_error : R.string.community_more_error;
        else if (feed.posts.isEmpty()) {
            feedback = (feed.loading || !feed.loaded || feed.next != null) ? R.string.community_loading
                    : showRecommendations ? R.string.community_empty_recommendations : R.string.community_empty_comments;
        }
        status.setVisibility(feedback == 0 ? View.GONE : View.VISIBLE);
        if (feedback != 0) status.setText(feedback);
        more.setVisibility(uid != null && (feed.error || feed.next != null) ? View.VISIBLE : View.GONE);
        more.setEnabled(!feed.loading);
        more.setText(feed.loading ? R.string.community_loading
                : feed.error ? R.string.community_retry : R.string.community_load_more);
    }

    private void styleTab(MaterialButton tab, boolean selected) {
        tab.setSelected(selected);
        tab.setBackgroundTintList(ColorStateList.valueOf(selected ? ACTIVE : Color.TRANSPARENT));
        tab.setTextColor(selected ? Color.WHITE : MUTED);
    }

    private void open(CommunityRepository.Post post) {
        Context context = requireContext();
        Intent intent;
        if (post.episode != null) {
            String label = getString(R.string.community_episode, post.number);
            AnimeItem episode = HomeInboxStore.episodeItem(post.title, label, "", post.url);
            intent = EpisodeThreadActivity.openIntent(context, episode, post.episode, post.number, post.id);
        } else {
            AnimeItem anime = new AnimeItem(post.title, "", post.poster, post.url, 0);
            anime.setAnime(true);
            intent = new Intent(context, AnimeDetailActivity.class).putExtra("detailUrl", post.url)
                    .putExtra("animeItem", anime);
        }
        startActivity(intent);
    }

    private void remove(CommunityRepository.Post post) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.community_remove)
                .setMessage(R.string.community_remove_message)
                .setNegativeButton(R.string.community_cancel, null)
                .setPositiveButton(R.string.community_remove, (dialog, count) -> {
                    Feed<DocumentSnapshot> feed = recommendations;
                    repository.remove(post.id).addOnCompleteListener(result -> {
                        if (list == null || feed != recommendations) return;
                        if (!result.isSuccessful()) {
                            Toast.makeText(requireContext(), R.string.community_remove_error, Toast.LENGTH_SHORT).show();
                            return;
                        }
                        feed.posts.removeIf(item -> post.id.equals(item.id));
                        if (showRecommendations) sync();
                    });
                }).show();
    }

    private final class Cards extends RecyclerView.Adapter<Card> {
        private List<CommunityRepository.Post> posts = java.util.Collections.emptyList();

        @NonNull @Override public Card onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new Card(parent.getContext());
        }
        @Override public int getItemCount() { return posts.size(); }
        @Override public void onBindViewHolder(@NonNull Card card, int position) { card.bind(posts.get(position)); }
        @Override public void onViewRecycled(@NonNull Card card) { Glide.with(card.poster).clear(card.poster); }
    }

    private final class Card extends RecyclerView.ViewHolder {
        final TextView initial, author, time, quote, title, action, likes;
        final ImageButton options;
        final LinearLayout target;
        final ImageView poster;

        Card(Context context) {
            super(column(context));
            LinearLayout frame = (LinearLayout) itemView;
            RecyclerView.LayoutParams size = new RecyclerView.LayoutParams(-1, -2);
            size.topMargin = dp(context, 10);
            frame.setLayoutParams(size);
            frame.setBackground(shape(context, CARD, 18, BORDER));
            int padding = dp(context, 14);
            frame.setPadding(padding, padding, padding, padding);

            LinearLayout header = horizontal(context);
            initial = label(context, "", 15, Color.WHITE, true);
            initial.setGravity(Gravity.CENTER);
            initial.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            initial.setBackground(shape(context, ACTIVE, 20, 0));
            header.addView(initial, new LinearLayout.LayoutParams(dp(context, 36), dp(context, 36)));
            LinearLayout attribution = column(context);
            LinearLayout.LayoutParams attributionSize = new LinearLayout.LayoutParams(0, -2, 1);
            attributionSize.setMarginStart(dp(context, 10));
            header.addView(attribution, attributionSize);
            author = label(context, "", 14, INK, true);
            time = label(context, "", 12, MUTED, false);
            add(attribution, author, 0);
            add(attribution, time, 1);
            options = iconButton(context, R.drawable.ic_episode_comment_menu, R.string.community_own_post_actions);
            header.addView(options, new LinearLayout.LayoutParams(dp(context, 48), dp(context, 48)));
            add(frame, header, 0);

            quote = label(context, "", 15, INK, false);
            quote.setLineSpacing(dp(context, 2), 1f);
            add(frame, quote, 10);

            target = horizontal(context);
            target.setFocusable(true);
            target.setBackground(shape(context, TILE, 12, 0));
            int tilePadding = dp(context, 9);
            target.setPadding(tilePadding, tilePadding, tilePadding, tilePadding);
            target.setMinimumHeight(dp(context, 48));
            android.util.TypedValue ripple = new android.util.TypedValue();
            context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
            target.setForeground(context.getDrawable(ripple.resourceId));
            poster = new ImageView(context);
            poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
            poster.setBackground(shape(context, ACTIVE, 6, 0));
            poster.setClipToOutline(true);
            poster.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams posterSize = new LinearLayout.LayoutParams(dp(context, 34), dp(context, 46));
            posterSize.setMarginEnd(dp(context, 9));
            target.addView(poster, posterSize);
            title = label(context, "", 14, INK, true);
            target.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            action = label(context, "", 13, ACCENT, true);
            LinearLayout.LayoutParams actionSize = new LinearLayout.LayoutParams(-2, -2);
            actionSize.setMarginStart(dp(context, 9));
            target.addView(action, actionSize);
            add(frame, target, 10);
            likes = label(context, "", 12, MUTED, false);
            add(frame, likes, 8);
        }

        void bind(CommunityRepository.Post post) {
            boolean isComment = post.episode != null;
            initial.setText(new String(Character.toChars(post.author.codePointAt(0))).toUpperCase(java.util.Locale.getDefault()));
            author.setText(post.author);
            bindTime(post.time);
            quote.setVisibility(post.spoiler || !post.text.isEmpty() ? View.VISIBLE : View.GONE);
            if (post.spoiler) quote.setText(R.string.community_spoiler);
            else quote.setText(post.text);
            title.setText(isComment ? post.title + " · " + getString(R.string.community_episode, post.number) : post.title);
            action.setText(isComment ? R.string.community_thread : R.string.community_view_anime);
            target.setContentDescription(title.getText() + ". " + action.getText());
            target.setOnClickListener(view -> open(post));
            Glide.with(poster).clear(poster);
            poster.setVisibility(isComment ? View.GONE : View.VISIBLE);
            if (!isComment && !post.poster.isEmpty()) Glide.with(poster).load(post.poster).centerCrop().into(poster);
            likes.setVisibility(isComment ? View.VISIBLE : View.GONE);
            likes.setText(getString(R.string.community_likes, post.likes));
            options.setVisibility(!isComment && uid != null && uid.equals(post.owner) ? View.VISIBLE : View.GONE);
            options.setOnClickListener(view -> remove(post));
        }

        private void bindTime(long createdAt) {
            long minutes = (System.currentTimeMillis() - createdAt) / DateUtils.MINUTE_IN_MILLIS;
            if (minutes < 1) {
                time.setText(R.string.episode_comment_just_now);
            } else if (minutes < 60) {
                time.setText(SPANISH_TIME.format(minutes, RelativeDateTimeFormatter.Direction.LAST,
                        RelativeDateTimeFormatter.RelativeUnit.MINUTES));
            } else if (minutes < 1440) {
                time.setText(SPANISH_TIME.format(minutes / 60, RelativeDateTimeFormatter.Direction.LAST,
                        RelativeDateTimeFormatter.RelativeUnit.HOURS));
            } else {
                time.setText(SPANISH_TIME.format(minutes / 1440, RelativeDateTimeFormatter.Direction.LAST,
                        RelativeDateTimeFormatter.RelativeUnit.DAYS));
            }
        }
    }

    private static final class Feed<C> {
        final List<CommunityRepository.Post> posts = new ArrayList<>();
        C next;
        boolean loaded, loading, error;
    }

    private static TextView label(Context ctx, String value, int size, int color, boolean bold) {
        TextView text = new TextView(ctx);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        if (bold) text.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return text;
    }

    private static LinearLayout column(Context ctx) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.VERTICAL);
        return row;
    }

    private static LinearLayout horizontal(Context ctx) {
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private static void add(LinearLayout layout, View view, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(layout.getContext(), top);
        layout.addView(view, params);
    }

    private static MaterialButton action(Context context, int title) {
        MaterialButton button = new MaterialButton(context);
        button.setAllCaps(false);
        button.setText(title);
        button.setTextSize(13);
        button.setMinimumHeight(dp(context, 48));
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setPadding(dp(context, 6), dp(context, 6), dp(context, 6), dp(context, 6));
        button.setCornerRadius(dp(context, 24));
        button.setStateListAnimator(null);
        return button;
    }

    private static ImageButton iconButton(Context context, int image, int description) {
        ImageButton button = new ImageButton(context);
        android.util.TypedValue ripple = new android.util.TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true);
        button.setBackgroundResource(ripple.resourceId);
        button.setImageResource(image);
        button.setColorFilter(MUTED);
        button.setContentDescription(context.getString(description));
        return button;
    }

    private static GradientDrawable shape(Context ctx, int fill, int radius, int border) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(fill);
        background.setCornerRadius(dp(ctx, radius));
        if (border != 0) background.setStroke(dp(ctx, 1), border);
        return background;
    }

    private static int dp(Context context, int size) {
        return Math.round(size * context.getResources().getDisplayMetrics().density);
    }
}
