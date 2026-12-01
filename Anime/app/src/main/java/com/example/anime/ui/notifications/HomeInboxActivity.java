package com.example.anime.ui.notifications;

import android.content.Intent;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.format.DateUtils;
import android.text.style.StyleSpan;
import android.graphics.Typeface;
import android.content.res.ColorStateList;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.bumptech.glide.Glide;
import com.example.anime.R;
import com.example.anime.activities.EpisodeDetailActivity;
import com.example.anime.data.repository.ProfileMediaRepository;
import com.example.anime.models.AnimeItem;
import com.example.anime.models.ProfileMediaItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class HomeInboxActivity extends AppCompatActivity {
    private enum Filter { ALL, REPLIES, NEWS }

    private HomeInboxSession session;
    private LinearLayout list;
    private View mark;
    private TextView status;
    private TextView[] tabs;
    private Filter filter = Filter.ALL;
    private List<HomeInboxStore.Entry> entries = Collections.emptyList();
    private boolean replyError;
    private boolean loading;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home_inbox);
        View root = findViewById(R.id.homeInboxRoot);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });
        findViewById(R.id.homeInboxBack).setOnClickListener(view -> finish());
        list = findViewById(R.id.homeInboxList);
        status = findViewById(R.id.homeInboxStatus);
        mark = findViewById(R.id.homeInboxMark);
        tabs = new TextView[]{findViewById(R.id.homeInboxAll), findViewById(R.id.homeInboxReplies),
                findViewById(R.id.homeInboxNews)};
        Filter[] filters = Filter.values();
        for (int i = 0; i < tabs.length; i++) {
            Filter choice = filters[i];
            tabs[i].setOnClickListener(view -> {
                filter = choice;
                render();
            });
        }
        session = new HomeInboxSession(this, (newEntries, error, pending) -> {
            entries = newEntries;
            replyError = error;
            loading = pending;
            render();
        });
        mark.setOnClickListener(view -> session.markAllRead(entries));
        render();
    }

    @Override protected void onResume() {
        super.onResume();
        session.start();
    }

    @Override protected void onPause() {
        session.stop();
        super.onPause();
    }

    private void render() {
        for (int i = 0; i < tabs.length; i++) tabs[i].setSelected(i == filter.ordinal());
        list.removeAllViews();
        List<HomeInboxStore.Entry> unread = new ArrayList<>();
        List<HomeInboxStore.Entry> earlier = new ArrayList<>();
        boolean anyUnread = false;
        for (HomeInboxStore.Entry entry : entries) {
            boolean isUnread = session.isUnread(entry);
            anyUnread |= isUnread;
            if ((filter == Filter.REPLIES && !entry.isReply()) || (filter == Filter.NEWS && entry.isReply())) continue;
            (isUnread ? unread : earlier).add(entry);
        }
        mark.setVisibility(anyUnread ? View.VISIBLE : View.INVISIBLE);
        addGroup(R.string.home_inbox_new, unread, true);
        addGroup(R.string.home_inbox_earlier, earlier, false);
        boolean showError = replyError && filter != Filter.NEWS;
        if (showError || (unread.isEmpty() && earlier.isEmpty())) {
            int message = showError ? R.string.home_inbox_reply_error
                    : loading && filter != Filter.NEWS ? R.string.home_inbox_loading : R.string.home_inbox_empty;
            status.setText(message);
            status.setVisibility(View.VISIBLE);
        } else {
            status.setVisibility(View.GONE);
        }
    }

    private void addGroup(int label, List<HomeInboxStore.Entry> entries, boolean unread) {
        if (entries.isEmpty()) return;
        TextView heading = (TextView) getLayoutInflater().inflate(R.layout.item_home_inbox_heading, list, false);
        heading.setText(label);
        list.addView(heading);
        for (HomeInboxStore.Entry entry : entries) {
            View row = getLayoutInflater().inflate(R.layout.item_home_inbox_notification, list, false);
            bind(row, entry, unread);
            list.addView(row);
        }
    }

    private void bind(View row, HomeInboxStore.Entry entry, boolean unread) {
        TextView title = row.findViewById(R.id.homeInboxItemTitle);
        TextView preview = row.findViewById(R.id.homeInboxItemPreview);
        TextView time = row.findViewById(R.id.homeInboxItemTime);
        TextView reply = row.findViewById(R.id.homeInboxRespond);
        String displayTitle = entry.title.isEmpty() ? getString(R.string.home_inbox_episode_fallback) : entry.title;
        CharSequence age = DateUtils.getRelativeTimeSpanString(entry.at, System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE);
        row.findViewById(R.id.homeInboxUnreadDot).setVisibility(unread ? View.VISIBLE : View.INVISIBLE);
        if (entry.isReply()) {
            String actor = entry.actor == null || entry.actor.isEmpty() ? getString(R.string.home_inbox_user) : entry.actor;
            title.setText(emphasize(actor, getString(R.string.home_inbox_reply_title, actor)));
            bindAvatar(row, actor, entry.avatar);
            time.setText(getString(R.string.home_inbox_reply_context, displayTitle, entry.number, age));
            if (entry.spoiler || (entry.preview != null && !entry.preview.isEmpty())) {
                preview.setVisibility(View.VISIBLE);
                preview.setText(entry.spoiler ? getString(R.string.episode_comment_contains_spoiler) : entry.preview);
            }
            reply.setVisibility(View.VISIBLE);
            reply.setOnClickListener(view -> open(entry, true));
        } else {
            title.setText(emphasize(displayTitle, getString(R.string.home_inbox_episode_title, displayTitle, entry.number)));
            time.setText(age);
            row.findViewById(R.id.homeInboxNewsIcon).setVisibility(View.VISIBLE);
        }
        row.setOnClickListener(view -> open(entry, false));
    }

    private void bindAvatar(View row, String actor, String avatar) {
        View frame = row.findViewById(R.id.homeInboxAvatarFrame);
        frame.setVisibility(View.VISIBLE);
        TextView initials = row.findViewById(R.id.homeInboxAvatarInitials);
        int end = actor.offsetByCodePoints(0, Math.min(2, actor.codePointCount(0, actor.length())));
        initials.setText(actor.substring(0, end).toUpperCase(Locale.getDefault()));
        int[] colors = { R.color.episode_comment_avatar_lavender, R.color.episode_comment_avatar_plum,
                R.color.episode_comment_avatar_teal, R.color.episode_comment_avatar_blue, R.color.episode_comment_avatar_gold };
        initials.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this,
                colors[Math.floorMod(actor.hashCode(), colors.length)])));
        ProfileMediaItem media = ProfileMediaRepository.getInstance(this).findAvatarById(avatar);
        if (media != null) {
            ImageView image = row.findViewById(R.id.homeInboxAvatar);
            Glide.with(image).load(media.getOptimizedUrl()).circleCrop().into(image);
        }
    }

    private CharSequence emphasize(String prefix, String text) {
        SpannableStringBuilder result = new SpannableStringBuilder(text);
        if (text.startsWith(prefix)) result.setSpan(new StyleSpan(Typeface.BOLD), 0, prefix.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return result;
    }

    private void open(HomeInboxStore.Entry entry, boolean reply) {
        session.markRead(entry);
        String url = HomeInboxStore.safeEpisodeUrl(entry.url, entry.number);
        if (url.isEmpty() && !entry.isReply()) {
            Toast.makeText(this, R.string.home_inbox_unavailable_episode, Toast.LENGTH_SHORT).show();
            return;
        }
        String title = entry.title.isEmpty() ? getString(R.string.home_inbox_episode_fallback) : entry.title;
        AnimeItem item = new AnimeItem(title, getString(R.string.home_inbox_episode, entry.number), entry.image, url, 0);
        if (url.contains("animeav1.com")) item.setFuente("animeav1");
        else if (url.contains("animev1.com")) item.setFuente("animev1");
        else if (url.contains("latinoyt.com")) item.setFuente("latinoyt");
        Intent intent = entry.isReply()
                ? EpisodeThreadActivity.openIntent(this, item, entry, reply)
                : new Intent(this, EpisodeDetailActivity.class).putExtra("anime_item", item);
        startActivity(intent);
    }
}
