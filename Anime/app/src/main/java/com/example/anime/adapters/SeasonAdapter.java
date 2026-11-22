package com.example.anime.adapters;

import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.RecyclerView;
import com.example.anime.R;
import com.example.anime.models.Season;
import com.example.anime.ui.DetailEpisodeRows;
import com.example.anime.ui.EpisodePagination;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Controls season windows; all headers, episodes and footers share the detail's single viewport. */
public final class SeasonAdapter {
    public interface OnPageChangedListener { void onPageChanged(String rowKey); }
    private final Context context;
    private DetailEpisodeRows rows;
    private final java.util.function.Function<List<com.example.anime.models.Episode>, EpisodeAdapter> episodeFactory;
    private final List<Group> groups = new ArrayList<>();
    private final ConcatAdapter adapter;
    private OnPageChangedListener pageChanged;
    private boolean closed;
    private EpisodeAdapter.DownloadActions downloadActions;

    public SeasonAdapter(Context context, List<Season> seasons, EpisodeAdapter.OnEpisodeClick click,
            EpisodeAdapter.EpisodeWatchedChecker watched, @Nullable String title, @Nullable String poster,
            @Nullable EpisodeAdapter.OnEpisodeWatchedToggleListener toggle) {
        this.context = context;
        episodeFactory = episodes -> {
            EpisodeAdapter result = new EpisodeAdapter(context, episodes, click, watched, title, poster, toggle);
            result.setDownloadActions(downloadActions);
            result.setHorizontalInsetDp(12); return result;
        };
        adapter = new ConcatAdapter(new ConcatAdapter.Config.Builder().setIsolateViewTypes(false)
                .setStableIdMode(ConcatAdapter.Config.StableIdMode.ISOLATED_STABLE_IDS).build());
        updateCatalog(seasons);
    }
    public RecyclerView.Adapter<RecyclerView.ViewHolder> asAdapter() { return adapter; }
    public int getItemCount() { return rows.seasonCount(); }
    public void setOnPageChangedListener(OnPageChangedListener listener) { pageChanged = listener; }
    public void close() { closed = true; pageChanged = null; }
    public String rowKey(int position) { return rows.keyAt(position); }
    public int positionOf(String key) { return rows.positionOf(key); }
    public Bundle savePageState() {
        Bundle state = new Bundle(); state.putInt("version", 2);
        Bundle pages = new Bundle(); for (Map.Entry<String,Integer> entry : rows.savePages().entrySet()) pages.putInt(entry.getKey(), entry.getValue());
        state.putBundle("pages", pages); return state;
    }
    public void restorePageState(@Nullable Bundle state) {
        if (state == null) return;
        if (state.getInt("version", 0) == 2 && state.getBundle("pages") != null) {
            Map<String,Integer> pages = new LinkedHashMap<>(); Bundle saved = state.getBundle("pages");
            for (String key : saved.keySet()) pages.put(key, saved.getInt(key)); rows.restorePages(pages);
        } else {
            for (int i = 0; i < rows.seasonCount(); i++) rows.selectPage(i, state.getInt(String.valueOf(i), 0));
        }
        for (Group group : groups) refreshPage(group);
    }
    public void refreshEpisodeStatuses() { for (Group group : groups) group.episodes.refreshPlaybackState(); }
    public void setDownloadActions(EpisodeAdapter.DownloadActions actions) {
        downloadActions = actions;
        for (Group group : groups) group.episodes.setDownloadActions(actions);
        refreshEpisodeStatuses();
    }
    public boolean updateCatalog(List<Season> seasons) {
        if (closed) return false;
        if (rows != null && rows.hasSameCatalog(seasons)) { refreshEpisodeStatuses(); return false; }
        Map<String,Integer> pages = rows == null ? new LinkedHashMap<>() : rows.savePages();
        for (RecyclerView.Adapter<?> child : new ArrayList<>(adapter.getAdapters())) adapter.removeAdapter(child);
        groups.clear(); rows = new DetailEpisodeRows(seasons); rows.restorePages(pages);
        for (int i = 0; i < rows.seasonCount(); i++) {
            EpisodeAdapter episodes = episodeFactory.apply(rows.episodes(i));
            episodes.setEpisodePositionOffset(rows.catalog(i).startIndex(rows.page(i)));
            Group group = new Group(i, episodes); groups.add(group);
            adapter.addAdapter(group.header); adapter.addAdapter(group.episodes); adapter.addAdapter(group.footer);
        }
        return true;
    }
    private void refreshPage(Group group) {
        group.episodes.setEpisodePositionOffset(rows.catalog(group.index).startIndex(rows.page(group.index)));
        group.episodes.updateEpisodes(rows.episodes(group.index));
        group.header.notifyItemChanged(0); group.footer.notifyItemChanged(0);
    }
    private void changePage(Group group, int page, int number) {
        if (closed || !groups.contains(group)) return;
        int target;
        if (number > 0) target = rows.jumpTo(group.index, number);
        else { rows.selectPage(group.index, page); target = rows.headerPosition(group.index); }
        if (target < 0) return;
        refreshPage(group); if (pageChanged != null) pageChanged.onPageChanged(rows.keyAt(target));
    }
    private String range(EpisodePagination catalog, int page) {
        return context.getString(R.string.episode_range, catalog.labelAt(catalog.startIndex(page)), catalog.labelAt(catalog.endIndex(page) - 1));
    }
    private void bindHeader(View view, Group group) {
        int index = group.index; EpisodePagination catalog = rows.catalog(index); int page = rows.page(index);
        String name = rows.season(index).getName() == null ? "" : rows.season(index).getName().trim();
        boolean generic = name.isEmpty() || name.equalsIgnoreCase("Episodios") || name.equalsIgnoreCase("Temporada 1");
        boolean hidden = rows.seasonCount() == 1 && generic;
        view.findViewById(R.id.layoutSeasonHeader).setVisibility(hidden ? View.GONE : View.VISIBLE);
        view.findViewById(R.id.viewSeasonDivider).setVisibility(hidden ? View.GONE : View.VISIBLE);
        ((TextView) view.findViewById(R.id.tvSeasonTitle)).setText(name.isEmpty() || name.equalsIgnoreCase("Episodios") ? "Temporada " + (index + 1) : name);
        ((TextView) view.findViewById(R.id.tvSeasonEpisodeCount)).setText(catalog.size() + " eps");
        View pagination = view.findViewById(R.id.layoutEpisodePagination);
        pagination.setVisibility(catalog.pageCount() > 1 ? View.VISIBLE : View.GONE);
        if (catalog.pageCount() <= 1) return;
        MaterialButton button = view.findViewById(R.id.btnEpisodeRange); button.setText(range(catalog, page) + " ▾");
        ((TextView) view.findViewById(R.id.tvEpisodePageSummary)).setText(context.getString(R.string.episode_page_summary,
                catalog.startIndex(page) + 1, catalog.endIndex(page), catalog.size()));
        button.setOnClickListener(v -> showRange(group));
        view.findViewById(R.id.btnJumpToEpisode).setOnClickListener(v -> showJump(group));
    }
    private void bindFooter(View view, Group group) {
        EpisodePagination catalog = rows.catalog(group.index); int page = rows.page(group.index);
        View navigation = view.findViewById(R.id.layoutEpisodePageNavigation);
        navigation.setVisibility(catalog.pageCount() > 1 ? View.VISIBLE : View.GONE);
        if (catalog.pageCount() <= 1) return;
        ((TextView) view.findViewById(R.id.tvEpisodePageNumber)).setText(context.getString(R.string.episode_page_number, page + 1, catalog.pageCount()));
        MaterialButton previous = view.findViewById(R.id.btnEpisodePagePrevious), next = view.findViewById(R.id.btnEpisodePageNext);
        previous.setEnabled(page > 0); next.setEnabled(page < catalog.pageCount() - 1);
        previous.setOnClickListener(v -> changePage(group, page - 1, -1));
        next.setOnClickListener(v -> changePage(group, page + 1, -1));
    }
    private void showRange(Group group) {
        EpisodePagination catalog = rows.catalog(group.index); String[] ranges = new String[catalog.pageCount()];
        for (int i = 0; i < ranges.length; i++) ranges[i] = range(catalog, i);
        new MaterialAlertDialogBuilder(context).setTitle(R.string.episode_range_title)
                .setSingleChoiceItems(ranges, rows.page(group.index), (dialog, page) -> { changePage(group, page, -1); dialog.dismiss(); })
                .setNegativeButton(android.R.string.cancel, null).show();
    }
    private void showJump(Group group) {
        TextInputLayout layout = new TextInputLayout(context); int padding = Math.round(24 * context.getResources().getDisplayMetrics().density);
        layout.setPadding(padding, padding / 2, padding, 0); layout.setHint(context.getString(R.string.episode_jump_hint));
        TextInputEditText input = new TextInputEditText(layout.getContext()); input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine(true); input.setImeOptions(EditorInfo.IME_ACTION_GO); layout.addView(input);
        AlertDialog dialog = new MaterialAlertDialogBuilder(context).setTitle(R.string.episode_jump).setView(layout)
                .setPositiveButton(R.string.episode_jump_confirm, null).setNegativeButton(android.R.string.cancel, null).create();
        dialog.setOnShowListener(ignored -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (closed || !groups.contains(group)) { dialog.dismiss(); return; }
                int number;
                try { number = Integer.parseInt(String.valueOf(input.getText()).trim()); if (number <= 0) throw new NumberFormatException(); }
                catch (NumberFormatException invalid) { layout.setError(context.getString(R.string.episode_jump_invalid)); return; }
                if (rows.catalog(group.index).findEpisodeIndex(number) < 0) { layout.setError(context.getString(R.string.episode_jump_missing)); return; }
                dialog.dismiss(); changePage(group, 0, number);
            });
            input.setOnEditorActionListener((v, action, event) -> {
                if (action != EditorInfo.IME_ACTION_GO) return false;
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); return true;
            }); input.requestFocus();
        });
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE); dialog.show();
    }
    private final class Group {
        final int index; final EpisodeAdapter episodes; final RowAdapter header, footer;
        Group(int index, EpisodeAdapter episodes) { this.index = index; this.episodes = episodes; header = new RowAdapter(this, false); footer = new RowAdapter(this, true); }
    }
    private final class RowAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final Group group; private final boolean footer;
        RowAdapter(Group group, boolean footer) { this.group = group; this.footer = footer; setHasStableIds(true); }
        @Override public int getItemCount() { return 1; }
        @Override public long getItemId(int position) { return 0; }
        @Override public int getItemViewType(int position) { return footer ? 2 : 1; }
        @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            // Footer visibility is on a child of a wrap-content host: GONE must consume zero height.
            android.widget.FrameLayout host = new android.widget.FrameLayout(context);
            RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(-1, -2); int margin = Math.round(12 * context.getResources().getDisplayMetrics().density);
            params.setMarginStart(margin); params.setMarginEnd(margin); host.setLayoutParams(params);
            View content = LayoutInflater.from(context).inflate(type == 2 ? R.layout.item_detail_season_footer : R.layout.item_detail_season_header, host, false);
            host.addView(content); return new RecyclerView.ViewHolder(host) { };
        }
        @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            if (footer) bindFooter(holder.itemView, group); else bindHeader(holder.itemView, group);
        }
    }
}
