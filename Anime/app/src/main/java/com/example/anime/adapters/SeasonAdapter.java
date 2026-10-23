package com.example.anime.adapters;

import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.view.inputmethod.EditorInfo;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.OneShotPreDrawListener;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.R;
import com.example.anime.models.Episode;
import com.example.anime.models.Season;
import com.example.anime.ui.EpisodePagination;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;

public class SeasonAdapter extends RecyclerView.Adapter<SeasonAdapter.VH> {

    private static final Object PAYLOAD_EPISODE_STATUS = "payload_episode_status";
    private static final Object PAYLOAD_PAGE = "payload_page";

    private final Context ctx;
    private final List<Season> seasons;
    private final EpisodeAdapter.OnEpisodeClick episodeClick;
    private final EpisodeAdapter.EpisodeWatchedChecker watchedChecker;
    private final RecyclerView.RecycledViewPool episodePool;
    private final List<Integer> selectedPages;
    @Nullable private OnPageChangedListener pageChangedListener;
    @Nullable private final String animeTitle;
    @Nullable private final String animePoster;
    @Nullable private EpisodeAdapter.OnEpisodeWatchedToggleListener watchedToggleListener;

    public interface OnPageChangedListener {
        void onPageChanged(View anchor);
    }

    public void setOnPageChangedListener(OnPageChangedListener listener) {
        pageChangedListener = listener;
    }

    public Bundle savePageState() {
        Bundle state = new Bundle();
        for (int i = 0; i < selectedPages.size(); i++) state.putInt(String.valueOf(i), selectedPages.get(i));
        return state;
    }

    public void restorePageState(@Nullable Bundle state) {
        if (state == null) return;
        for (String key : state.keySet()) {
            try {
                int index = Integer.parseInt(key);
                if (index < 0 || index >= getItemCount()) continue;
                ensurePageCapacity(index);
                selectedPages.set(index, paginationAt(index).clampPage(state.getInt(key)));
            } catch (NumberFormatException ignored) {
                // Ignore state from an incompatible version.
            }
        }
    }

    public SeasonAdapter(Context ctx, List<Season> seasons, EpisodeAdapter.OnEpisodeClick listener) {
        this(ctx, seasons, listener, null, null, null, null);
    }

    public SeasonAdapter(Context ctx,
                         List<Season> seasons,
                         EpisodeAdapter.OnEpisodeClick listener,
                         EpisodeAdapter.EpisodeWatchedChecker watchedChecker) {
        this(ctx, seasons, listener, watchedChecker, null, null, null);
    }

    public SeasonAdapter(Context ctx,
                         List<Season> seasons,
                         EpisodeAdapter.OnEpisodeClick listener,
                         EpisodeAdapter.EpisodeWatchedChecker watchedChecker,
                         @Nullable String animeTitle,
                         @Nullable String animePoster) {
        this(ctx, seasons, listener, watchedChecker, animeTitle, animePoster, null);
    }

    public SeasonAdapter(Context ctx,
                         List<Season> seasons,
                         EpisodeAdapter.OnEpisodeClick listener,
                         EpisodeAdapter.EpisodeWatchedChecker watchedChecker,
                         @Nullable String animeTitle,
                         @Nullable String animePoster,
                         @Nullable EpisodeAdapter.OnEpisodeWatchedToggleListener watchedToggleListener) {
        this.ctx = ctx;
        this.seasons = seasons;
        this.episodeClick = listener;
        this.watchedChecker = watchedChecker;
        this.episodePool = new RecyclerView.RecycledViewPool();
        this.selectedPages = new ArrayList<>();
        this.animeTitle = animeTitle;
        this.animePoster = animePoster;
        this.watchedToggleListener = watchedToggleListener;
        ensurePageCapacity(seasons != null ? seasons.size() - 1 : -1);
    }

    public void setWatchedToggleListener(@Nullable EpisodeAdapter.OnEpisodeWatchedToggleListener listener) {
        this.watchedToggleListener = listener;
    }

    public void refreshEpisodeStatuses() {
        if (getItemCount() > 0) {
            notifyItemRangeChanged(0, getItemCount(), PAYLOAD_EPISODE_STATUS);
        }
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(ctx).inflate(R.layout.item_season, parent, false);
        VH holder = new VH(v);

        LinearLayoutManager manager = new LinearLayoutManager(ctx, LinearLayoutManager.VERTICAL, false);
        manager.setInitialPrefetchItemCount(8);
        holder.rvEpisodes.setLayoutManager(manager);
        holder.rvEpisodes.setHasFixedSize(false);
        holder.rvEpisodes.setRecycledViewPool(episodePool);
        holder.rvEpisodes.setItemViewCacheSize(6);
        holder.rvEpisodes.setNestedScrollingEnabled(false);
        holder.rvEpisodes.setItemAnimator(null);
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        bindSeason(holder, position);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position, @NonNull List<Object> payloads) {
        if (!payloads.isEmpty() && !payloads.contains(PAYLOAD_PAGE)
                && payloads.contains(PAYLOAD_EPISODE_STATUS)) {
            EpisodeAdapter adapter = (EpisodeAdapter) holder.rvEpisodes.getAdapter();
            if (adapter != null) {
                adapter.refreshPlaybackState();
                return;
            }
        }
        bindSeason(holder, position);
    }

    private void bindSeason(@NonNull VH holder, int position) {
        ensurePageCapacity(position);

        Season season = seasons.get(position);
        boolean isSingleSeason = (seasons.size() <= 1);
        String rawName = season.getName() != null ? season.getName().trim() : "";
        boolean isDefaultName = rawName.isEmpty() ||
                "Episodios".equalsIgnoreCase(rawName) ||
                "Temporada 1".equalsIgnoreCase(rawName);

        if (isSingleSeason && isDefaultName) {
            // Si solo hay una temporada y su nombre es genérico ("Episodios"), ocultar para no duplicar con el título de sección
            if (holder.layoutSeasonHeader != null) holder.layoutSeasonHeader.setVisibility(View.GONE);
            if (holder.viewSeasonDivider != null) holder.viewSeasonDivider.setVisibility(View.GONE);
        } else {
            if (holder.layoutSeasonHeader != null) holder.layoutSeasonHeader.setVisibility(View.VISIBLE);
            if (holder.viewSeasonDivider != null) holder.viewSeasonDivider.setVisibility(View.VISIBLE);
            String displayName = !rawName.isEmpty() ? rawName : ("Temporada " + (position + 1));
            if ("Episodios".equalsIgnoreCase(displayName) && seasons.size() > 1) {
                displayName = "Temporada " + (position + 1);
            }
            holder.tvSeasonTitle.setText(displayName);
        }

        EpisodePagination pagination = paginationAt(position);
        int totalCount = pagination.size();
        holder.tvSeasonEpisodeCount.setText(totalCount + " eps");
        int page = pagination.clampPage(selectedPages.get(position));
        selectedPages.set(position, page);
        List<Episode> visibleEpisodes = pagination.page(page);

        EpisodeAdapter existingAdapter = (EpisodeAdapter) holder.rvEpisodes.getAdapter();
        if (existingAdapter != null) {
            existingAdapter.setOnEpisodeWatchedToggleListener(watchedToggleListener);
            existingAdapter.setAnimeTitle(animeTitle);
            existingAdapter.setFallbackPosterUrl(animePoster);
            existingAdapter.setEpisodePositionOffset(pagination.startIndex(page));
            existingAdapter.updateEpisodes(visibleEpisodes);
        } else {
            EpisodeAdapter adapter = new EpisodeAdapter(
                    ctx,
                    visibleEpisodes,
                    episodeClick,
                    watchedChecker,
                    animeTitle,
                    animePoster,
                    watchedToggleListener
            );
            adapter.setEpisodePositionOffset(pagination.startIndex(page));
            holder.rvEpisodes.setAdapter(adapter);
        }

        bindPagination(holder, pagination, page);
    }

    private EpisodePagination paginationAt(int position) {
        return new EpisodePagination(seasons.get(position).getEpisodes());
    }

    private String rangeLabel(EpisodePagination pagination, int page) {
        return ctx.getString(R.string.episode_range, pagination.labelAt(pagination.startIndex(page)),
                pagination.labelAt(pagination.endIndex(page) - 1));
    }

    private void bindPagination(VH holder, EpisodePagination pagination, int page) {
        boolean paginated = pagination.pageCount() > 1;
        holder.paginationHeader.setVisibility(paginated ? View.VISIBLE : View.GONE);
        holder.paginationFooter.setVisibility(paginated ? View.VISIBLE : View.GONE);
        if (!paginated) return;
        holder.btnRange.setText(rangeLabel(pagination, page) + " ▾");
        holder.tvPageSummary.setText(ctx.getString(R.string.episode_page_summary,
                pagination.startIndex(page) + 1, pagination.endIndex(page), pagination.size()));
        holder.tvPageNumber.setText(ctx.getString(R.string.episode_page_number, page + 1, pagination.pageCount()));
        holder.btnPrevious.setEnabled(page > 0);
        holder.btnNext.setEnabled(page < pagination.pageCount() - 1);
        holder.btnPrevious.setOnClickListener(v -> changePage(holder, page - 1, -1));
        holder.btnNext.setOnClickListener(v -> changePage(holder, page + 1, -1));
        holder.btnRange.setOnClickListener(v -> showRangePicker(holder));
        holder.btnJump.setOnClickListener(v -> showEpisodeJump(holder));
    }

    private void changePage(VH holder, int requestedPage, int episodeIndex) {
        int position = holder.getBindingAdapterPosition();
        if (position == RecyclerView.NO_POSITION) return;
        selectedPages.set(position, paginationAt(position).clampPage(requestedPage));
        notifyItemChanged(position, PAYLOAD_PAGE);
        OneShotPreDrawListener.add(holder.itemView, () -> {
            if (holder.getBindingAdapterPosition() != position || pageChangedListener == null) return;
            View anchor = holder.paginationHeader;
            if (episodeIndex >= 0) {
                View episodeView = holder.rvEpisodes.getLayoutManager()
                        .findViewByPosition(episodeIndex % EpisodePagination.PAGE_SIZE);
                if (episodeView != null) anchor = episodeView;
            }
            pageChangedListener.onPageChanged(anchor);
        });
    }

    private void showRangePicker(VH holder) {
        int position = holder.getBindingAdapterPosition();
        if (position == RecyclerView.NO_POSITION) return;
        EpisodePagination pagination = paginationAt(position);
        String[] ranges = new String[pagination.pageCount()];
        for (int i = 0; i < ranges.length; i++) ranges[i] = rangeLabel(pagination, i);
        new MaterialAlertDialogBuilder(ctx)
                .setTitle(R.string.episode_range_title)
                .setSingleChoiceItems(ranges, pagination.clampPage(selectedPages.get(position)), (dialog, which) -> {
                    if (holder.getBindingAdapterPosition() == position) changePage(holder, which, -1);
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showEpisodeJump(VH holder) {
        int position = holder.getBindingAdapterPosition();
        if (position == RecyclerView.NO_POSITION) return;
        TextInputLayout inputLayout = new TextInputLayout(ctx);
        int padding = (int) (24 * ctx.getResources().getDisplayMetrics().density);
        inputLayout.setPadding(padding, padding / 2, padding, 0);
        inputLayout.setHint(ctx.getString(R.string.episode_jump_hint));
        TextInputEditText input = new TextInputEditText(inputLayout.getContext());
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        inputLayout.addView(input);
        AlertDialog dialog = new MaterialAlertDialogBuilder(ctx)
                .setTitle(R.string.episode_jump)
                .setView(inputLayout)
                .setPositiveButton(R.string.episode_jump_confirm, null)
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        dialog.setOnShowListener(ignored -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (holder.getBindingAdapterPosition() != position) {
                    dialog.dismiss();
                    return;
                }
                int number;
                try {
                    number = Integer.parseInt(input.getText().toString().trim());
                    if (number <= 0) throw new NumberFormatException();
                } catch (NumberFormatException invalid) {
                    inputLayout.setError(ctx.getString(R.string.episode_jump_invalid));
                    return;
                }
                int index = paginationAt(position).findEpisodeIndex(number);
                if (index < 0) {
                    inputLayout.setError(ctx.getString(R.string.episode_jump_missing));
                    return;
                }
                dialog.dismiss();
                changePage(holder, index / EpisodePagination.PAGE_SIZE, index);
            });
            input.setOnEditorActionListener((v, action, event) -> {
                if (action != EditorInfo.IME_ACTION_GO) return false;
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                return true;
            });
            input.requestFocus();
        });
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        dialog.show();
    }

    private void ensurePageCapacity(int targetIndex) {
        while (targetIndex >= 0 && selectedPages.size() <= targetIndex) {
            selectedPages.add(0);
        }
    }

    @Override
    public int getItemCount() {
        return seasons != null ? seasons.size() : 0;
    }

    static class VH extends RecyclerView.ViewHolder {
        final View layoutSeasonHeader;
        final View viewSeasonDivider;
        final TextView tvSeasonTitle;
        final TextView tvSeasonEpisodeCount;
        final View paginationHeader, paginationFooter;
        final TextView tvPageSummary, tvPageNumber;
        final MaterialButton btnRange, btnJump, btnPrevious, btnNext;
        final RecyclerView rvEpisodes;

        VH(@NonNull View itemView) {
            super(itemView);
            layoutSeasonHeader = itemView.findViewById(R.id.layoutSeasonHeader);
            viewSeasonDivider = itemView.findViewById(R.id.viewSeasonDivider);
            tvSeasonTitle = itemView.findViewById(R.id.tvSeasonTitle);
            tvSeasonEpisodeCount = itemView.findViewById(R.id.tvSeasonEpisodeCount);
            rvEpisodes = itemView.findViewById(R.id.rvEpisodes);
            paginationHeader = itemView.findViewById(R.id.layoutEpisodePagination);
            paginationFooter = itemView.findViewById(R.id.layoutEpisodePageNavigation);
            tvPageSummary = itemView.findViewById(R.id.tvEpisodePageSummary);
            tvPageNumber = itemView.findViewById(R.id.tvEpisodePageNumber);
            btnRange = itemView.findViewById(R.id.btnEpisodeRange);
            btnJump = itemView.findViewById(R.id.btnJumpToEpisode);
            btnPrevious = itemView.findViewById(R.id.btnEpisodePagePrevious);
            btnNext = itemView.findViewById(R.id.btnEpisodePageNext);
        }
    }
}

