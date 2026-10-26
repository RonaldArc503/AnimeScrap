package com.example.anime.home;

import android.graphics.Typeface;
import android.os.Parcelable;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.anime.R;
import com.example.anime.adapters.AnimeAdapter;
import com.example.anime.models.AnimeItem;
import com.facebook.shimmer.ShimmerFrameLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Viewport-sized vertical rows. Models and horizontal scroll state survive holder recycling. */
public final class HomeSectionRenderer extends RecyclerView.Adapter<HomeSectionRenderer.Binding>
        implements HomeSectionsCoordinator.View {
    private RecyclerView host;
    private AnimeAdapter.OnAnimeClickListener click;
    private Consumer<HomeSectionsRepository.Section> navigation, retry, load;
    private final RecyclerView.RecycledViewPool pool;
    private final List<Row> rows = new ArrayList<>();
    private final List<Binding> attached = new ArrayList<>();
    private boolean active;

    public HomeSectionRenderer(RecyclerView host, AnimeAdapter.OnAnimeClickListener click,
            Consumer<HomeSectionsRepository.Section> navigation, RecyclerView.RecycledViewPool pool) {
        this.host = host; this.click = click; this.navigation = navigation; this.pool = pool;
        setStateRestorationPolicy(StateRestorationPolicy.PREVENT_WHEN_EMPTY);
    }
    void setRetryAction(Consumer<HomeSectionsRepository.Section> action) { retry = action; }
    void setLoadAction(Consumer<HomeSectionsRepository.Section> action) { load = action; }
    public void setActive(boolean value) {
        active = value;
        for (Binding binding : attached) animate(binding);
        if (active) for (Binding binding : new ArrayList<>(attached)) requestVisible(binding);
    }
    @Override public boolean loadsOnDemand() { return true; }
    @Override public boolean isAvailable() { return host != null; }
    @Override public int getItemCount() { return rows.size(); }
    @Override public void reset() {
        for (Binding binding : attached) { remember(binding); binding.shimmer.stopShimmer(); binding.row = null; }
        int count = rows.size(); rows.clear(); if (count > 0) notifyItemRangeRemoved(0, count);
    }
    @Override public void create(HomeSectionsRepository.Section spec) {
        rows.add(new Row(spec)); notifyItemInserted(rows.size() - 1);
    }
    @NonNull @Override public Binding onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        android.content.Context context = parent.getContext();
        LinearLayout section = new LinearLayout(context); section.setOrientation(LinearLayout.VERTICAL);
        section.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
        LinearLayout header = new LinearLayout(context); header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(14), dp(16), dp(10));
        View bar = new View(context); LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(dp(4), dp(20));
        barParams.setMarginEnd(dp(10)); header.addView(bar, barParams);
        TextView title = new TextView(context); title.setTextColor(0xFFFFFFFF); title.setTextSize(16);
        title.setTypeface(title.getTypeface(), Typeface.BOLD); header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView more = new TextView(context); more.setText("Ver más ▶"); more.setTextSize(13);
        more.setPadding(dp(8), dp(4), 0, dp(4)); header.addView(more); section.addView(header);
        TextView status = new TextView(context); status.setTextColor(0xFFFFB74D); status.setTextSize(13);
        status.setPadding(dp(16), 0, dp(16), dp(10)); section.addView(status);
        ShimmerFrameLayout shimmer = (ShimmerFrameLayout) LayoutInflater.from(context).inflate(R.layout.shimmer_row, section, false);
        shimmer.setShimmer(new com.facebook.shimmer.Shimmer.AlphaHighlightBuilder()
                .setAutoStart(false).setBaseAlpha(0.55f).setHighlightAlpha(0.95f).setDuration(1100).build());
        shimmer.stopShimmer(); section.addView(shimmer);
        RecyclerView recycler = new com.example.anime.ui.scroll.NaturalRecyclerView(context);
        recycler.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        recycler.setPadding(dp(12), 0, dp(12), 0); recycler.setClipToPadding(false); recycler.setItemAnimator(null);
        recycler.setLayoutManager(new LinearLayoutManager(context, RecyclerView.HORIZONTAL, false));
        recycler.setRecycledViewPool(pool); section.addView(recycler);
        View divider = new View(context); divider.setBackgroundColor(0xFF2A2A45);
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(-1, dp(1));
        dividerParams.setMargins(dp(16), dp(12), dp(16), 0); section.addView(divider, dividerParams);
        return new Binding(section, bar, title, more, status, shimmer, recycler);
    }
    @Override public void onBindViewHolder(@NonNull Binding binding, int position) {
        Row row = rows.get(position);
        boolean changedRow = binding.row != row;
        if (changedRow) { remember(binding); binding.row = row; }
        binding.title.setText(row.spec.title); binding.bar.setBackgroundColor(row.spec.accentColor);
        binding.more.setTextColor(row.spec.accentColor);
        binding.more.setVisibility(row.spec.hasSeeMore() ? View.VISIBLE : View.GONE);
        binding.more.setOnClickListener(v -> { if (navigation != null) navigation.accept(row.spec); });
        binding.updates.apply(binding.items, binding.adapter, row.items);
        binding.status.setVisibility(row.error || (!row.loading && row.items.isEmpty()) ? View.VISIBLE : View.GONE);
        binding.status.setText(!row.error ? "Aún no hay contenido disponible" : row.items.isEmpty()
                ? "No se pudo cargar. Toca para reintentar" : "No se pudo actualizar. Toca para reintentar");
        binding.status.setOnClickListener(row.error ? v -> { if (retry != null) retry.accept(row.spec); } : null);
        binding.shimmer.setVisibility(row.loading && row.items.isEmpty() ? View.VISIBLE : View.GONE);
        binding.recycler.setVisibility(!row.items.isEmpty() ? View.VISIBLE : View.GONE);
        // Keep a lightweight empty row so the viewport can reach subsequent sections.
        binding.itemView.setVisibility(View.VISIBLE);
        if (changedRow) {
            if (row.scroll != null) binding.recycler.getLayoutManager().onRestoreInstanceState(row.scroll);
            else binding.recycler.scrollToPosition(0);
        }
        animate(binding);
        if (attached.contains(binding)) requestVisible(binding);
    }
    private void animate(Binding binding) {
        if (active && attached.contains(binding) && binding.shimmer.getVisibility() == View.VISIBLE) binding.shimmer.startShimmer();
        else binding.shimmer.stopShimmer();
    }
    private void requestVisible(Binding binding) {
        if (!active || host == null || binding.row == null) return;
        Row row = binding.row;
        // Posting avoids adapter notifications during RecyclerView's layout pass.
        host.post(() -> {
            if (!active || host == null || load == null || binding.row != row || !attached.contains(binding)) return;
            load.accept(row.spec);
            int index = rows.indexOf(row);
            if (index >= 0 && index + 1 < rows.size()) load.accept(rows.get(index + 1).spec);
        });
    }
    @Override public void onViewAttachedToWindow(@NonNull Binding binding) {
        if (!attached.contains(binding)) attached.add(binding); animate(binding); requestVisible(binding);
    }
    @Override public void onViewDetachedFromWindow(@NonNull Binding binding) {
        remember(binding); attached.remove(binding); binding.shimmer.stopShimmer();
    }
    @Override public void onViewRecycled(@NonNull Binding binding) {
        remember(binding); attached.remove(binding); binding.row = null; binding.shimmer.stopShimmer();
    }
    private void remember(Binding binding) {
        if (binding.row != null) binding.row.scroll = binding.recycler.getLayoutManager().onSaveInstanceState();
    }
    private Row find(HomeSectionsRepository.Section spec) {
        for (Row row : rows) if (row.spec.cacheKey.equals(spec.cacheKey)) return row;
        return null;
    }
    private void update(Row row) { if (row != null) notifyItemChanged(rows.indexOf(row)); }
    @Override public void showLoading(HomeSectionsRepository.Section spec) {
        Row row = find(spec); if (row == null) return; row.loading = true; row.error = false; update(row);
    }
    @Override public void showItems(HomeSectionsRepository.Section spec, List<AnimeItem> items) {
        Row row = find(spec); if (row == null) return;
        List<HomeItemSnapshot> next = HomeItemSnapshot.capture(items);
        boolean changed = row.loading || row.error || !row.snapshot.equals(next);
        row.items = new ArrayList<>(items); row.snapshot = next; row.loading = false; row.error = false;
        if (changed) update(row);
    }
    @Override public void showRefreshing(HomeSectionsRepository.Section spec) { }
    @Override public void showNotice(HomeSectionsRepository.Section spec, String notice) { }
    @Override public void showError(HomeSectionsRepository.Section spec, boolean keepCached) {
        Row row = find(spec); if (row == null) return;
        row.loading = false; row.error = true; update(row);
    }
    @Override public void refresh() { for (Binding binding : attached) binding.adapter.refreshVisibleFavorites(binding.recycler); }
    @Override public void destroy() {
        reset(); pool.clear(); host = null; click = null; navigation = null; retry = null; load = null;
    }
    private int dp(int value) { return Math.round(value * host.getResources().getDisplayMetrics().density); }
    private static final class Row {
        final HomeSectionsRepository.Section spec;
        List<AnimeItem> items = new ArrayList<>();
        List<HomeItemSnapshot> snapshot = new ArrayList<>();
        boolean loading = true, error;
        Parcelable scroll;
        Row(HomeSectionsRepository.Section spec) { this.spec = spec; }
    }
    final class Binding extends RecyclerView.ViewHolder {
        final View bar; final TextView title, more, status;
        final ShimmerFrameLayout shimmer; final RecyclerView recycler;
        final List<AnimeItem> items = new ArrayList<>(); final AnimeAdapter adapter;
        final HomeListUpdates updates = new HomeListUpdates(); Row row;
        Binding(View view, View bar, TextView title, TextView more, TextView status,
                ShimmerFrameLayout shimmer, RecyclerView recycler) {
            super(view); this.bar = bar; this.title = title; this.more = more; this.status = status;
            this.shimmer = shimmer; this.recycler = recycler;
            adapter = new AnimeAdapter(view.getContext(), items, item -> { if (click != null) click.onAnimeClick(item); });
            recycler.setAdapter(adapter);
        }
    }
}
