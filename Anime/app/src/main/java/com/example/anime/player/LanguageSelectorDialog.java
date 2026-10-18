package com.example.anime.player;

import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.AnimationUtils;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.DialogFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.anime.R;
import com.example.anime.models.AudioLanguage;
import com.google.android.material.button.MaterialButton;

import java.util.List;

public class LanguageSelectorDialog extends DialogFragment {

    private List<AudioLanguage> availableLanguages;
    private String currentLanguageCode;
    private OnLanguageSelectedListener listener;

    public interface OnLanguageSelectedListener {
        void onLanguageSelected(String languageCode);
    }

    public LanguageSelectorDialog(List<AudioLanguage> availableLanguages, String currentLanguageCode) {
        this.availableLanguages = availableLanguages;
        this.currentLanguageCode = currentLanguageCode;
    }

    public void setOnLanguageSelectedListener(OnLanguageSelectedListener listener) {
        this.listener = listener;
    }

    public void updateLanguages(List<AudioLanguage> languages, String currentCode) {
        this.availableLanguages = languages;
        this.currentLanguageCode = currentCode;
        if (getView() != null) {
            RecyclerView rv = getView().findViewById(R.id.rvLanguages);
            if (rv != null && rv.getAdapter() != null) {
                ((LanguageAdapter) rv.getAdapter()).updateList(languages, currentCode);
            }
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.dialog_language_selector, container, false);

        if (getDialog() != null) {
            getDialog().requestWindowFeature(Window.FEATURE_NO_TITLE);
        }

        MaterialButton btnApply = view.findViewById(R.id.btnApplyLanguage);
        if (btnApply != null) {
            btnApply.setOnClickListener(v -> dismissAllowingStateLoss());
        }

        View btnClose = view.findViewById(R.id.btnCloseDialog);
        if (btnClose != null) {
            btnClose.setOnClickListener(v -> dismissAllowingStateLoss());
        }

        RecyclerView rvLanguages = view.findViewById(R.id.rvLanguages);
        rvLanguages.setLayoutManager(new LinearLayoutManager(getContext()));
        rvLanguages.setAdapter(new LanguageAdapter(availableLanguages, currentLanguageCode));

        View overlay = view.findViewById(R.id.overlayClose);
        if (overlay != null) {
            overlay.setOnClickListener(v -> dismissAllowingStateLoss());
        }

        return view;
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog dialog = getDialog();
        if (dialog == null) return;
        Window window = dialog.getWindow();
        if (window == null) return;
        window.setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));
        window.setDimAmount(0f);
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        WindowManager.LayoutParams params = window.getAttributes();
        params.width = WindowManager.LayoutParams.MATCH_PARENT;
        params.height = WindowManager.LayoutParams.MATCH_PARENT;
        params.gravity = android.view.Gravity.CENTER;
        window.setAttributes(params);
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Dialog dialog = super.onCreateDialog(savedInstanceState);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        return dialog;
    }

    @Override
    public void onDismiss(@NonNull DialogInterface dialogInterface) {
        super.onDismiss(dialogInterface);
        if (getDialog() != null && getDialog().getWindow() != null) {
            getDialog().getWindow().setDimAmount(0f);
        }
    }

    @Override
    public int getTheme() {
        return R.style.LanguageDialogTransparent;
    }

    private class LanguageAdapter extends RecyclerView.Adapter<LanguageAdapter.ViewHolder> {

        private List<AudioLanguage> languages;
        private String selectedCode;

        LanguageAdapter(List<AudioLanguage> languages, String selectedCode) {
            this.languages = languages;
            this.selectedCode = selectedCode;
        }

        void updateList(List<AudioLanguage> languages, String selectedCode) {
            this.languages = languages;
            this.selectedCode = selectedCode;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_language_option, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            AudioLanguage lang = languages.get(position);
            boolean isSelected = lang.getCode().equals(selectedCode);

            holder.ivFlag.setImageResource(lang.getFlagResId());
            holder.tvLanguageName.setText(lang.getNativeName());
            holder.tvLanguageDisplay.setText(lang.getDisplayName());
            holder.tvBadge.setText(lang.getBadgeLabel());
            holder.tvBadge.setVisibility(View.VISIBLE);

            if (isSelected) {
                holder.itemView.setBackgroundResource(R.drawable.bg_language_selected);
                holder.ivCheckmark.setVisibility(View.VISIBLE);
                holder.ivCheckmark.startAnimation(
                        AnimationUtils.loadAnimation(holder.itemView.getContext(), android.R.anim.fade_in)
                );
                holder.tvLanguageName.setTextColor(
                        ContextCompat.getColor(holder.itemView.getContext(), R.color.accent_purple)
                );
            } else {
                holder.itemView.setBackgroundResource(R.drawable.bg_language_unselected);
                holder.ivCheckmark.setVisibility(View.GONE);
                holder.tvLanguageName.setTextColor(
                        ContextCompat.getColor(holder.itemView.getContext(), R.color.white)
                );
            }

            holder.itemView.setOnClickListener(v -> {
                dismissAllowingStateLoss();
                if (listener != null) {
                    try {
                        listener.onLanguageSelected(lang.getCode());
                    } catch (Throwable t) {
                        android.util.Log.e("LanguageSelectorDialog", "Error in onLanguageSelected: " + t.getMessage(), t);
                    }
                }
            });

            holder.itemView.setContentDescription(
                    "Seleccionar idioma: " + lang.getDisplayName()
            );
        }

        @Override
        public int getItemCount() {
            return languages.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            ImageView ivFlag;
            TextView tvLanguageName;
            TextView tvLanguageDisplay;
            TextView tvBadge;
            ImageView ivCheckmark;

            ViewHolder(@NonNull View itemView) {
                super(itemView);
                ivFlag = itemView.findViewById(R.id.ivFlag);
                tvLanguageName = itemView.findViewById(R.id.tvLanguageName);
                tvLanguageDisplay = itemView.findViewById(R.id.tvLanguageDisplay);
                tvBadge = itemView.findViewById(R.id.tvBadge);
                ivCheckmark = itemView.findViewById(R.id.ivCheckmark);
            }
        }
    }
}
