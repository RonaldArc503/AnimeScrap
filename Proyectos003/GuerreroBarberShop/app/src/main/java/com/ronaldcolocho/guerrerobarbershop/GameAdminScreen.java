package com.ronaldcolocho.guerrerobarbershop;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.ronaldcolocho.guerrerobarbershop.util.LevelColor;

import org.json.JSONObject;

import com.ronaldcolocho.guerrerobarbershop.GameModels.RankingEntry;
import com.ronaldcolocho.guerrerobarbershop.util.SecurityUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Admin UI for the GAME loyalty system.
 * Handles QR scanning, visit confirmation, and ranking management.
 */
public final class GameAdminScreen {

    private final Context context;
    private final ImageLoader imageLoader;
    private final int dp;
    private final FirebaseFirestore db;
    private final FirebaseAuth auth;

    public GameAdminScreen(Context context, ImageLoader imageLoader) {
        this.context = context;
        this.imageLoader = imageLoader;
        this.dp = (int) context.getResources().getDisplayMetrics().density;
        this.db = FirebaseFirestore.getInstance();
        this.auth = FirebaseAuth.getInstance();
    }

    private int dp(int value) {
        return Math.round(value * dp);
    }

    private int color(int res) {
        return ContextCompat.getColor(context, res);
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    // ── Ranking Screen ──────────────────────────────────

    /** Build the ranking view (top 20 users by points). */
    public View buildRanking() {
        ScrollView scroll = new ScrollView(context);
        scroll.setBackgroundColor(color(R.color.background));
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(24), dp(16), dp(24));
        scroll.addView(root);

        // Back button
        TextView backBtn = new TextView(context);
        backBtn.setText("← Volver al menú");
        backBtn.setTextSize(14);
        backBtn.setTextColor(color(R.color.gold));
        backBtn.setOnClickListener(v -> {
            if (backListener != null) backListener.onBack();
        });
        root.addView(backBtn);

        // Header
        TextView header = new TextView(context);
        header.setText("🏆 Ranking de Clientes");
        header.setTextSize(24);
        header.setTextColor(color(R.color.gold));
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setGravity(Gravity.CENTER);
        header.setPadding(0, dp(8), 0, dp(16));
        root.addView(header);

        // Load ranking from Firestore
        loadRankingData(root);

        return scroll;
    }

    private void loadRankingData(LinearLayout root) {
        db.collection("usuarios")
                .orderBy("puntos", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(20)
                .get()
                .addOnSuccessListener(snapshot -> {
                    List<RankingEntry> entries = new ArrayList<>();
                    int rank = 1;
                    for (DocumentSnapshot doc : snapshot) {
                        RankingEntry entry = new RankingEntry();
                        entry.uid = doc.getId();
                        entry.nombre = doc.getString("nombre");
                        entry.foto = doc.getString("foto");
                        entry.nivel = doc.getString("nivel");
                        entry.puntos = doc.getLong("puntos") != null ? doc.getLong("puntos").intValue() : 0;
                        entry.rank = rank++;
                        entries.add(entry);
                    }
                    renderRanking(root, entries);
                })
                .addOnFailureListener(e -> {
                    TextView error = new TextView(context);
                    error.setText("No se pudo cargar el ranking.");
                    error.setTextSize(14);
                    error.setTextColor(color(R.color.text_muted));
                    error.setGravity(Gravity.CENTER);
                    root.addView(error);
                });
    }

    private void renderRanking(LinearLayout root, List<RankingEntry> entries) {
        if (entries.isEmpty()) {
            TextView empty = new TextView(context);
            empty.setText("No hay clientes registrados aún.");
            empty.setTextSize(14);
            empty.setTextColor(color(R.color.text_muted));
            empty.setGravity(Gravity.CENTER);
            root.addView(empty);
            return;
        }
        for (RankingEntry entry : entries) {
            root.addView(buildRankingCard(entry));
            if (entry.rank < entries.size()) {
                View divider = new View(context);
                divider.setBackgroundColor(color(R.color.gold_alpha_08));
                LinearLayout.LayoutParams divParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 1);
                divParams.setMargins(dp(12), 0, dp(12), 0);
                root.addView(divider, divParams);
            }
        }
    }

    private View buildRankingCard(RankingEntry entry) {
        LinearLayout card = new LinearLayout(context);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackgroundResource(R.drawable.bg_card);
        card.setGravity(Gravity.CENTER_VERTICAL);

        // Rank medal
        TextView rankTv = new TextView(context);
        String medal;
        switch (entry.rank) {
            case 1: medal = "🥇"; break;
            case 2: medal = "🥈"; break;
            case 3: medal = "🥉"; break;
            default: medal = "#" + entry.rank;
        }
        rankTv.setText(medal);
        rankTv.setTextSize(entry.rank <= 3 ? 24 : 16);
        rankTv.setMinWidth(dp(36));
        rankTv.setGravity(Gravity.CENTER);
        card.addView(rankTv);

        // Avatar
        ImageView avatar = new ImageView(context);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatar.setBackgroundResource(R.drawable.bg_avatar_border);
        avatar.setPadding(dp(2), dp(2), dp(2), dp(2));
        FrameLayout avatarWrap = new FrameLayout(context);
        avatarWrap.addView(avatar, new FrameLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout.LayoutParams avatarParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        avatarParams.setMargins(dp(10), 0, dp(12), 0);
        card.addView(avatarWrap, avatarParams);

        if (entry.foto != null && !entry.foto.isEmpty()) {
            imageLoader.load(entry.foto, avatar);
        }

        // Name, level, points
        LinearLayout info = new LinearLayout(context);
        info.setOrientation(LinearLayout.VERTICAL);
        card.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView nameTv = new TextView(context);
        nameTv.setText(safe(entry.nombre));
        nameTv.setTextSize(15);
        nameTv.setTextColor(color(R.color.text_primary));
        nameTv.setTypeface(Typeface.DEFAULT_BOLD);
        info.addView(nameTv);

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        info.addView(row);

        if (entry.nivel != null && !entry.nivel.isEmpty()) {
            TextView levelTv = new TextView(context);
            levelTv.setText(entry.nivel);
            levelTv.setTextSize(11);
            levelTv.setTypeface(Typeface.DEFAULT_BOLD);
            levelTv.setPadding(dp(8), dp(2), dp(8), dp(2));
            levelTv.setTextColor(Color.WHITE);
            GradientDrawable badge = new GradientDrawable();
            badge.setShape(GradientDrawable.RECTANGLE);
            badge.setCornerRadius(dp(10));
            badge.setColor(LevelColor.getColorInt(entry.nivel));
            levelTv.setBackground(badge);
            row.addView(levelTv);

            View spacer = new View(context);
            spacer.setLayoutParams(new LinearLayout.LayoutParams(dp(8), dp(1)));
            row.addView(spacer);
        }

        TextView puntosTv = new TextView(context);
        puntosTv.setText(entry.puntos + " pts");
        puntosTv.setTextSize(12);
        puntosTv.setTextColor(color(R.color.gold));
        puntosTv.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(puntosTv);

        return card;
    }

    // ── Visit QR Screen ─────────────────────────────────

    /** Build the "Visité la Barbería" screen with QR code. */
    public View buildVisitQR() {
        ScrollView scroll = new ScrollView(context);
        scroll.setBackgroundColor(color(R.color.background));
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(24), dp(16), dp(24));
        scroll.addView(root);

        // Back button
        TextView backBtn = new TextView(context);
        backBtn.setText("← Volver al menú");
        backBtn.setTextSize(14);
        backBtn.setTextColor(color(R.color.gold));
        backBtn.setOnClickListener(v -> {
            if (backListener != null) backListener.onBack();
        });
        root.addView(backBtn);

        // Header
        TextView header = new TextView(context);
        header.setText("📅 Visité la Barbería");
        header.setTextSize(22);
        header.setTextColor(color(R.color.gold));
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setGravity(Gravity.CENTER);
        header.setPadding(0, dp(8), 0, dp(4));
        root.addView(header);

        TextView instr = new TextView(context);
        instr.setText("Muestra este código QR al barbero para confirmar tu visita y ganar puntos.");
        instr.setTextSize(13);
        instr.setTextColor(color(R.color.text_secondary));
        instr.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams instrParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        instrParams.setMargins(0, 0, 0, dp(20));
        root.addView(instr, instrParams);

        // QR container
        FrameLayout qrContainer = new FrameLayout(context);
        qrContainer.setPadding(dp(20), dp(20), dp(20), dp(20));
        qrContainer.setBackgroundResource(R.drawable.bg_card);
        LinearLayout.LayoutParams qrParams = new LinearLayout.LayoutParams(
                dp(280), dp(280));
        qrParams.gravity = Gravity.CENTER_HORIZONTAL;
        qrParams.setMargins(0, 0, 0, dp(16));
        root.addView(qrContainer, qrParams);

        ImageView qrImage = new ImageView(context);
        qrImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        qrContainer.addView(qrImage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Instruction text
        TextView statusText = new TextView(context);
        statusText.setText("Generando código...");
        statusText.setTextSize(12);
        statusText.setTextColor(color(R.color.text_muted));
        statusText.setGravity(Gravity.CENTER);
        root.addView(statusText);

        // Generate the QR
        String uid = auth.getCurrentUser() != null ? auth.getCurrentUser().getUid() : "";
        String nombre = auth.getCurrentUser() != null && auth.getCurrentUser().getDisplayName() != null
                ? auth.getCurrentUser().getDisplayName() : "Cliente";
        String payload = SecurityUtil.generateQRPayload(uid, nombre);
        android.graphics.Bitmap qrBitmap = QRGenerator.generateQR(payload);
        if (qrBitmap != null) {
            qrImage.setImageBitmap(qrBitmap);
            statusText.setText("Código válido por 5 minutos");
        } else {
            statusText.setText("Error al generar el código QR");
        }

        return scroll;
    }

    // ── Callbacks ───────────────────────────────────────

    private GameScreen.OnBackListener backListener;

    public void setOnBackListener(GameScreen.OnBackListener listener) {
        this.backListener = listener;
    }
}