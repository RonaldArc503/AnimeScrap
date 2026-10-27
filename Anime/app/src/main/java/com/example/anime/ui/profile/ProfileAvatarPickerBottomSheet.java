package com.example.anime.ui.profile;

import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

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

import java.util.ArrayList;
import java.util.List;

public class ProfileAvatarPickerBottomSheet extends BottomSheetDialogFragment {

    public interface OnAvatarSelectedListener {
        void onAvatarSelected(@Nullable ProfileMediaItem avatar);
    }

    private static final String ARG_CURRENT_URL = "arg_current_url";
    private static final String ARG_USER_INITIAL = "arg_user_initial";

    private String currentAvatarUrl;
    private String userInitial = "U";
    private OnAvatarSelectedListener listener;

    public static ProfileAvatarPickerBottomSheet newInstance(@Nullable String currentAvatarUrl,
                                                              @NonNull String userInitial) {
        ProfileAvatarPickerBottomSheet sheet = new ProfileAvatarPickerBottomSheet();
        Bundle args = new Bundle();
        args.putString(ARG_CURRENT_URL, currentAvatarUrl);
        args.putString(ARG_USER_INITIAL, userInitial);
        sheet.setArguments(args);
        return sheet;
    }

    public void setOnAvatarSelectedListener(OnAvatarSelectedListener listener) {
        this.listener = listener;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() != null) {
            currentAvatarUrl = getArguments().getString(ARG_CURRENT_URL);
            userInitial = getArguments().getString(ARG_USER_INITIAL, "U");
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
        return inflater.inflate(R.layout.bottom_sheet_profile_avatars, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        view.findViewById(R.id.btnCloseAvatarPicker).setOnClickListener(v -> dismiss());

        RecyclerView rv = view.findViewById(R.id.rvAvatarsList);
        rv.setLayoutManager(new GridLayoutManager(requireContext(), 3));

        List<ProfileMediaItem> avatars = ProfileMediaRepository.getInstance(requireContext()).getAvatars();
        AvatarsAdapter adapter = new AvatarsAdapter(avatars);
        rv.setAdapter(adapter);
    }

    private class AvatarsAdapter extends RecyclerView.Adapter<AvatarsAdapter.AvatarViewHolder> {

        // Index 0 is the "Default Initial" option, following entries are the Cloudinary avatars
        private final List<ProfileMediaItem> items;

        AvatarsAdapter(List<ProfileMediaItem> items) {
            this.items = items != null ? items : new ArrayList<>();
        }

        @Override
        public int getItemViewType(int position) {
            return position == 0 ? 0 : 1;
        }

        @NonNull
        @Override
        public AvatarViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_profile_avatar, parent, false);
            return new AvatarViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull AvatarViewHolder holder, int position) {
            if (position == 0) {
                // Initial letter avatar option
                holder.ivAvatar.setVisibility(View.GONE);
                holder.tvInitial.setVisibility(View.VISIBLE);
                holder.tvInitial.setText(userInitial);
                holder.viewBg.setBackgroundResource(R.drawable.avatar_gradient_bg);

                boolean isSelected = currentAvatarUrl == null || currentAvatarUrl.trim().isEmpty();
                holder.selectedBadge.setVisibility(isSelected ? View.VISIBLE : View.GONE);

                holder.itemView.setOnClickListener(v -> {
                    currentAvatarUrl = null;
                    notifyDataSetChanged();
                    if (listener != null) {
                        listener.onAvatarSelected(null);
                    }
                    dismiss();
                });
            } else {
                ProfileMediaItem item = items.get(position - 1);
                holder.tvInitial.setVisibility(View.GONE);
                holder.ivAvatar.setVisibility(View.VISIBLE);

                Glide.with(holder.itemView.getContext())
                        .load(item.getThumbnailUrl())
                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                        .circleCrop()
                        .into(holder.ivAvatar);

                boolean isSelected = currentAvatarUrl != null &&
                        (currentAvatarUrl.equals(item.getOptimizedUrl()) || currentAvatarUrl.equals(item.getSecureUrl()));

                holder.selectedBadge.setVisibility(isSelected ? View.VISIBLE : View.GONE);

                holder.itemView.setOnClickListener(v -> {
                    currentAvatarUrl = item.getOptimizedUrl();
                    notifyDataSetChanged();
                    if (listener != null) {
                        listener.onAvatarSelected(item);
                    }
                    dismiss();
                });
            }
        }

        @Override
        public int getItemCount() {
            return items.size() + 1; // +1 for the Initial avatar option
        }

        class AvatarViewHolder extends RecyclerView.ViewHolder {
            final View viewBg;
            final ImageView ivAvatar;
            final TextView tvInitial;
            final FrameLayout selectedBadge;

            AvatarViewHolder(@NonNull View itemView) {
                super(itemView);
                viewBg = itemView.findViewById(R.id.itemAvatarBg);
                ivAvatar = itemView.findViewById(R.id.itemAvatarImage);
                tvInitial = itemView.findViewById(R.id.itemAvatarInitial);
                selectedBadge = itemView.findViewById(R.id.avatarSelectedBadge);
            }
        }
    }
}
