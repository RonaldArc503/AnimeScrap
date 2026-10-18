package com.example.anime.home;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.anime.R;
import com.example.anime.adapters.AnimeAdapter;
import com.example.anime.models.AnimeItem;
import com.facebook.shimmer.ShimmerFrameLayout;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Construccion visual de las secciones, sin consultas de red ni acceso a historial. */
public final class HomeSectionRenderer implements HomeSectionsCoordinator.View {
    private LinearLayout container;
    private AnimeAdapter.OnAnimeClickListener onAnimeClick;
    private Consumer<HomeSectionsRepository.Section> navigation;
    private final RecyclerView.RecycledViewPool sharedSectionPool;
    private Consumer<HomeSectionsRepository.Section> retryAction;
    private final Map<String, Binding> bindings = new LinkedHashMap<>();

    public HomeSectionRenderer(LinearLayout container, AnimeAdapter.OnAnimeClickListener onAnimeClick,
            Consumer<HomeSectionsRepository.Section> navigation, RecyclerView.RecycledViewPool pool) {
        this.container = container;
        this.onAnimeClick = onAnimeClick;
        this.navigation = navigation;
        this.sharedSectionPool = pool;
    }

    void setRetryAction(Consumer<HomeSectionsRepository.Section> action) { retryAction = action; }

    @Override public boolean isAvailable() { return container != null; }

    @Override public void reset() {
        for (Binding binding : bindings.values()) {
            binding.shimmer.stopShimmer();
            binding.recyclerView.setAdapter(null);
        }
        bindings.clear();
        if (container != null) container.removeAllViews();
    }

    @Override public void create(HomeSectionsRepository.Section spec) {
        if (container == null) return;
        String title = spec.title;
        int accentColor = spec.accentColor;
        Runnable onSeeMore = spec.hasSeeMore() ? () -> {
            if (navigation != null) navigation.accept(spec);
        } : null;
        Context ctx = container.getContext();

        LinearLayout section = new LinearLayout(ctx);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dpToPx(16), dpToPx(14), dpToPx(16), dpToPx(10));

        View bar = new View(ctx);
        LinearLayout.LayoutParams barP = new LinearLayout.LayoutParams(dpToPx(4), dpToPx(20));
        barP.setMarginEnd(dpToPx(10));
        bar.setLayoutParams(barP);
        bar.setBackgroundColor(accentColor);
        header.addView(bar);

        TextView tvNombre = new TextView(ctx);
        LinearLayout.LayoutParams tvP = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tvNombre.setLayoutParams(tvP);
        tvNombre.setText(title);
        tvNombre.setTextColor(0xFFFFFFFF);
        tvNombre.setTextSize(16);
        tvNombre.setTypeface(tvNombre.getTypeface(), Typeface.BOLD);
        header.addView(tvNombre);

        if (onSeeMore != null) {
            TextView tvVerMas = new TextView(ctx);
            tvVerMas.setText("Ver más ▶");
            tvVerMas.setTextColor(accentColor);
            tvVerMas.setTextSize(13);
            tvVerMas.setPadding(dpToPx(8), dpToPx(4), 0, dpToPx(4));
            tvVerMas.setOnClickListener(v -> onSeeMore.run());
            header.addView(tvVerMas);
        }

        section.addView(header);
        TextView status = new TextView(ctx);
        status.setTextColor(0xFFFFB74D);
        status.setTextSize(13);
        status.setPadding(dpToPx(16), 0, dpToPx(16), dpToPx(10));
        status.setVisibility(View.GONE);
        section.addView(status);

        ShimmerFrameLayout shimmer = (ShimmerFrameLayout) LayoutInflater.from(ctx)
                .inflate(R.layout.shimmer_row, section, false);
        section.addView(shimmer);

        RecyclerView rv = new RecyclerView(ctx);
        rv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        rv.setPadding(dpToPx(12), 0, dpToPx(12), 0);
        rv.setClipToPadding(false);
        rv.setItemAnimator(null);
        rv.setVisibility(View.GONE);

        List<AnimeItem> sectionList = new ArrayList<>();
        AnimeAdapter sectionAdapter = new AnimeAdapter(ctx, sectionList, onAnimeClick);
        LinearLayoutManager llm = new LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false);
        rv.setLayoutManager(llm);
        rv.setRecycledViewPool(sharedSectionPool);
        rv.setAdapter(sectionAdapter);
        section.addView(rv);

        View divider = new View(ctx);
        LinearLayout.LayoutParams divP = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(1));
        divP.setMargins(dpToPx(16), dpToPx(12), dpToPx(16), 0);
        divider.setLayoutParams(divP);
        divider.setBackgroundColor(0xFF2A2A45);
        section.addView(divider);

        bindings.put(spec.cacheKey, new Binding(section, shimmer, rv, sectionList, sectionAdapter, status));
        container.addView(section);
    }

    @Override public void showLoading(HomeSectionsRepository.Section section) {
        Binding binding = bindings.get(section.cacheKey);
        if (binding == null) return;
        setSectionLoading(binding, true);
        binding.section.setVisibility(View.VISIBLE);
        hideStatus(section);
    }

    @Override public void showItems(HomeSectionsRepository.Section section, List<AnimeItem> items) {
        Binding binding = bindings.get(section.cacheKey);
        if (binding == null) return;
        setSectionLoading(binding, false);
        replaceAdapterItems(binding.sectionItems, binding.adapter, items);
        binding.status.setVisibility(View.GONE);
        binding.status.setOnClickListener(null);
        binding.section.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
    }

    @Override public void showRefreshing(HomeSectionsRepository.Section section) {
        hideStatus(section);
    }

    @Override public void showNotice(HomeSectionsRepository.Section section, String notice) {
        // La fuente se conserva en los datos, pero no se muestra como etiqueta.
        hideStatus(section);
    }

    private void hideStatus(HomeSectionsRepository.Section section) {
        Binding binding = bindings.get(section.cacheKey);
        if (binding == null) return;
        binding.status.setText("");
        binding.status.setVisibility(View.GONE);
        binding.status.setOnClickListener(null);
    }

    @Override public void showError(HomeSectionsRepository.Section section, boolean keepCached) {
        Binding binding = bindings.get(section.cacheKey);
        if (binding == null) return;
        setSectionLoading(binding, false);
        binding.section.setVisibility(View.VISIBLE);
        if (!keepCached) binding.recyclerView.setVisibility(View.GONE);
        String message = keepCached
                ? "No se pudo actualizar. Mostrando datos guardados. Toca para reintentar."
                : "No se pudo cargar esta seccion. Toca para reintentar.";
        binding.status.setText(message);
        binding.status.setVisibility(View.VISIBLE);
        binding.status.setOnClickListener(v -> { if (retryAction != null) retryAction.accept(section); });
    }

    @Override public void refresh() {
        for (Binding binding : bindings.values()) binding.adapter.notifyDataSetChanged();
    }

    @Override public void destroy() {
        reset();
        sharedSectionPool.clear();
        container = null;
        onAnimeClick = null;
        navigation = null;
        retryAction = null;
    }

    private int dpToPx(int dp) {
        return (int) (dp * container.getResources().getDisplayMetrics().density + 0.5f);
    }

    private void setSectionLoading(Binding binding, boolean loading) {
        if (binding == null) return;
        if (binding.shimmer != null) {
            if (loading) {
                binding.shimmer.setVisibility(View.VISIBLE);
                binding.shimmer.startShimmer();
            } else {
                binding.shimmer.stopShimmer();
                binding.shimmer.setVisibility(View.GONE);
            }
        }
        if (binding.recyclerView != null) {
            binding.recyclerView.setVisibility(loading ? View.GONE : View.VISIBLE);
        }
    }

    private void replaceAdapterItems(List<AnimeItem> target, RecyclerView.Adapter<?> adapter,
                                     List<AnimeItem> incoming) {
        int oldSize = target.size();
        List<AnimeItem> safeIncoming = incoming == null ? java.util.Collections.emptyList() : incoming;
        target.clear();
        target.addAll(safeIncoming);
        if (oldSize == 0) {
            if (!safeIncoming.isEmpty()) adapter.notifyItemRangeInserted(0, safeIncoming.size());
        } else if (safeIncoming.isEmpty()) {
            adapter.notifyItemRangeRemoved(0, oldSize);
        } else {
            adapter.notifyDataSetChanged();
        }
    }

    private static final class Binding {
        final LinearLayout section;
        final ShimmerFrameLayout shimmer;
        final RecyclerView recyclerView;
        final List<AnimeItem> sectionItems;
        final AnimeAdapter adapter;
        final TextView status;

        Binding(LinearLayout section, ShimmerFrameLayout shimmer, RecyclerView recyclerView,
                           List<AnimeItem> sectionItems, AnimeAdapter adapter, TextView status) {
            this.section = section;
            this.shimmer = shimmer;
            this.recyclerView = recyclerView;
            this.sectionItems = sectionItems;
            this.adapter = adapter;
            this.status = status;
        }
    }

}
