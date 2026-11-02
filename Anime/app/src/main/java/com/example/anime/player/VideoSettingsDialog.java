package com.example.anime.player;

import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SwitchCompat;
import androidx.fragment.app.DialogFragment;

import com.example.anime.R;
import com.google.android.material.button.MaterialButton;

/**
 * Diálogo modal flotante para configurar opciones de video y reproducción.
 */
public class VideoSettingsDialog extends DialogFragment {

    public interface OnSettingsChangeListener {
        void onSettingsChanged();
    }

    private VideoSettingsManager settingsManager;
    private OnSettingsChangeListener listener;

    public static VideoSettingsDialog newInstance() {
        return new VideoSettingsDialog();
    }

    public void setOnSettingsChangeListener(OnSettingsChangeListener listener) {
        this.listener = listener;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.dialog_video_settings, container, false);
        android.widget.TextView playbackInfo = view.findViewById(R.id.tvActualPlaybackInfo);
        String info = getArguments() != null ? getArguments().getString("playback_info", "") : "";
        playbackInfo.setText(info);
        playbackInfo.setVisibility(info.isEmpty() ? View.GONE : View.VISIBLE);

        if (getDialog() != null) {
            getDialog().requestWindowFeature(Window.FEATURE_NO_TITLE);
        }

        if (getContext() != null) {
            settingsManager = new VideoSettingsManager(getContext());
        }

        SwitchCompat switchAutoNext = view.findViewById(R.id.switchAutoNext90s);
        View layoutAutoNextRow = view.findViewById(R.id.layoutAutoNextRow);

        if (settingsManager != null && switchAutoNext != null) {
            switchAutoNext.setChecked(settingsManager.isAutoNext90sEnabled());

            switchAutoNext.setOnCheckedChangeListener((buttonView, isChecked) -> {
                settingsManager.setAutoNext90sEnabled(isChecked);
                if (listener != null) {
                    listener.onSettingsChanged();
                }
                String msg = isChecked
                        ? "Reproducción automática a los 90s activada"
                        : "Reproducción automática a los 90s desactivada";
                if (getContext() != null) {
                    Toast.makeText(getContext(), msg, Toast.LENGTH_SHORT).show();
                }
            });

            if (layoutAutoNextRow != null) {
                layoutAutoNextRow.setOnClickListener(v -> switchAutoNext.toggle());
            }
        }

        SwitchCompat switchAutoNextAtEnd = view.findViewById(R.id.switchAutoNextAtEnd);
        View layoutAutoNextAtEndRow = view.findViewById(R.id.layoutAutoNextAtEndRow);
        if (settingsManager != null && switchAutoNextAtEnd != null) {
            switchAutoNextAtEnd.setChecked(settingsManager.isAutoNextAtEndEnabled());
            switchAutoNextAtEnd.setOnCheckedChangeListener((buttonView, isChecked) -> {
                settingsManager.setAutoNextAtEndEnabled(isChecked);
                if (listener != null) listener.onSettingsChanged();
            });
            if (layoutAutoNextAtEndRow != null) {
                layoutAutoNextAtEndRow.setOnClickListener(v -> switchAutoNextAtEnd.toggle());
            }
        }

        View overlay = view.findViewById(R.id.overlayClose);
        if (overlay != null) {
            overlay.setOnClickListener(v -> dismissAllowingStateLoss());
        }

        View btnCloseDialog = view.findViewById(R.id.btnCloseDialog);
        if (btnCloseDialog != null) {
            btnCloseDialog.setOnClickListener(v -> dismissAllowingStateLoss());
        }

        MaterialButton btnCloseSettings = view.findViewById(R.id.btnCloseSettings);
        if (btnCloseSettings != null) {
            btnCloseSettings.setOnClickListener(v -> dismissAllowingStateLoss());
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
    public int getTheme() {
        return R.style.LanguageDialogTransparent;
    }
}
