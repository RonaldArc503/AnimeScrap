package com.example.anime.ui.profile;

import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.example.anime.R;
import com.example.anime.data.repository.ProfileMediaRepository;
import com.example.anime.models.ProfileMediaItem;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.util.List;

public class ProfileBannerPickerBottomSheet extends BottomSheetDialogFragment {

    public interface OnBannerSelectedListener {
        void onBannerSelected(ProfileMediaItem banner);
    }

    private static final String ARG_CURRENT_URL = "arg_current_url";

    private String currentBannerUrl;
    private OnBannerSelectedListener listener;

    public static ProfileBannerPickerBottomSheet newInstance(@Nullable String currentBannerUrl) {
        ProfileBannerPickerBottomSheet sheet = new ProfileBannerPickerBottomSheet();
        Bundle args = new Bundle();
        args.putString(ARG_CURRENT_URL, currentBannerUrl);
        sheet.setArguments(args);
        return sheet;
    }

    public void setOnBannerSelectedListener(OnBannerSelectedListener listener) {
        this.listener = listener;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() != null) {
            currentBannerUrl = getArguments().getString(ARG_CURRENT_URL);
        }
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        BottomSheetDialog dialog = (BottomSheetDialog) super.onCreateDialog(savedInstanceState);
        dialog.setOnShowListener(d -> {
            View bottomSheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottomSheet != null) {
                BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(bottomSheet);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
                behavior.setSkipCollapsed(true);
            }
        });
        return dialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.bottom_sheet_profile_banners, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        view.findViewById(R.id.btnCloseBannerPicker).setOnClickListener(v -> dismiss());

        RecyclerView rv = view.findViewById(R.id.rvBannersList);
        rv.setLayoutManager(new GridLayoutManager(requireContext(), 2));

        List<ProfileMediaItem> banners = ProfileMediaRepository.getInstance(requireContext()).getBanners();
        BannersAdapter adapter = new BannersAdapter(banners);
        rv.setAdapter(adapter);
    }

    private class BannersAdapter extends RecyclerView.Adapter<BannersAdapter.BannerViewHolder> {

        private final List<ProfileMediaItem> items;

        BannersAdapter(List<ProfileMediaItem> items) {
            this.items = items;
        }

        @NonNull
        @Override
        public BannerViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_profile_banner, parent, false);
            return new BannerViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull BannerViewHolder holder, int position) {
            ProfileMediaItem item = items.get(position);
            Glide.with(holder.itemView.getContext())
                    .load(item.getThumbnailUrl())
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .centerCrop()
                    .into(holder.ivThumb);

            boolean isSelected = currentBannerUrl != null &&
                    (currentBannerUrl.equals(item.getOptimizedUrl()) || currentBannerUrl.equals(item.getSecureUrl()));

            holder.selectedBadge.setVisibility(isSelected ? View.VISIBLE : View.GONE);
            holder.selectionBorder.setVisibility(isSelected ? View.VISIBLE : View.GONE);

            holder.itemView.setOnClickListener(v -> {
                currentBannerUrl = item.getOptimizedUrl();
                notifyDataSetChanged();
                if (listener != null) {
                    listener.onBannerSelected(item);
                }
                dismiss();
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class BannerViewHolder extends RecyclerView.ViewHolder {
            final ImageView ivThumb;
            final View selectionBorder;
            final FrameLayout selectedBadge;

            BannerViewHolder(@NonNull View itemView) {
                super(itemView);
                ivThumb = itemView.findViewById(R.id.ivBannerThumb);
                selectionBorder = itemView.findViewById(R.id.bannerSelectionBorder);
                selectedBadge = itemView.findViewById(R.id.bannerSelectedBadge);
            }
        }
    }
}
