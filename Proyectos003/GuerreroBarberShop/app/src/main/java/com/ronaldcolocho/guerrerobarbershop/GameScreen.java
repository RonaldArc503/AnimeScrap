package com.ronaldcolocho.guerrerobarbershop;

import android.animation.ObjectAnimator;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.lifecycle.LiveData;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.ronaldcolocho.guerrerobarbershop.GameModels.Level;
import com.ronaldcolocho.guerrerobarbershop.GameModels.PointsHistory;
import com.ronaldcolocho.guerrerobarbershop.GameModels.Reward;
import com.ronaldcolocho.guerrerobarbershop.GameModels.RouletteReward;
import com.ronaldcolocho.guerrerobarbershop.GameModels.UserPoints;
import com.ronaldcolocho.guerrerobarbershop.GameModels.Visit;
import com.ronaldcolocho.guerrerobarbershop.GameModels.LoyaltySettings;
import com.ronaldcolocho.guerrerobarbershop.GameModels.PointsHistory;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.ronaldcolocho.guerrerobarbershop.util.LevelColor;

/**
 * UI builder for the GAME loyalty system.
 * Renders the main menu and sub-screens using programmatic views (same pattern as MainActivity).
 */
public final class GameScreen {

    private final Context context;
    private final GameViewModel viewModel;
    private final ImageLoader imageLoader;
    private final int dp;

    private static final String[] MENU_ITEMS = {
            "🎡 Ruleta de la Suerte",
            "⭐ Mis Puntos",
            "🏆 Ranking de Clientes",
            "🎁 Premios Disponibles",
            "📅 Visité la Barbería"
    };

    public GameScreen(Context context, GameViewModel viewModel, ImageLoader imageLoader) {
        this.context = context;
        this.viewModel = viewModel;
        this.imageLoader = imageLoader;
        this.dp = (int) context.getResources().getDisplayMetrics().density;
    }

    private int dp(int value) {
        return Math.round(value * dp);
    }

    // ── Main Menu ──────────────────────────────────────

    /** Build the main menu layout with the 5 game options. */
    public View buildMainMenu() {
        viewModel.load();

        ScrollView scroll = new ScrollView(context);
        scroll.setBackgroundColor(color(R.color.background));

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(24), dp(16), dp(24));
        scroll.addView(root);

        // Header
        TextView header = new TextView(context);
        header.setText("🎮 GAME");
        header.setTextSize(28);
        header.setTextColor(color(R.color.gold));
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setGravity(Gravity.CENTER);
        header.setLetterSpacing(0.08f);
        root.addView(header);

        TextView subtitle = new TextView(context);
        subtitle.setText("Gana puntos, sube de nivel y canjea premios");
        subtitle.setTextSize(13);
        subtitle.setTextColor(color(R.color.text_secondary));
        subtitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subParams.setMargins(0, 0, 0, dp(20));
        root.addView(subtitle, subParams);

        // Menu items
        for (int i = 0; i < MENU_ITEMS.length; i++) {
            final int index = i;
            View card = buildMenuCard(MENU_ITEMS[i], i);
            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
            cardParams.setMargins(0, 0, 0, dp(10));
            root.addView(card, cardParams);
            card.setOnClickListener(v -> onMenuItemClick(index));
        }

        return scroll;
    }

    private View buildMenuCard(String label, int index) {
        LinearLayout card = new LinearLayout(context);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackgroundResource(R.drawable.bg_card);
        card.setGravity(Gravity.CENTER_VERTICAL);

        TextView text = new TextView(context);
        text.setText(label);
        text.setTextSize(16);
        text.setTextColor(color(R.color.text_primary));
        text.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(text, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView arrow = new ImageView(context);
        arrow.setImageResource(R.drawable.ic_chevron_right);
        arrow.setColorFilter(color(R.color.gold));
        card.addView(arrow, new LinearLayout.LayoutParams(dp(18), dp(18)));

        return card;
    }

    private void onMenuItemClick(int index) {
        // Will be set by MainActivity via setOnMenuClickListener
        if (menuClickListener != null) {
            menuClickListener.onMenuClick(index);
        }
    }

    private OnMenuClickListener menuClickListener;

    public void setOnMenuClickListener(OnMenuClickListener listener) {
        this.menuClickListener = listener;
    }

    public interface OnMenuClickListener {
        void onMenuClick(int index);
    }

    // ── Mis Puntos Screen ──────────────────────────────

    /** Build the "Mis Puntos" screen with profile, progress bar, history. */
    public View buildMyPoints() {
        viewModel.load();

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

        // Observe user points and build dynamic content
        viewModel.getUserPoints().observeForever(up -> {
            if (up == null) return;
            root.removeViews(1, root.getChildCount() - 1);
            buildPointsContent(root, up);
        });

        return scroll;
    }

    private void buildPointsContent(LinearLayout root, UserPoints up) {
        // Profile header
        LinearLayout profileRow = new LinearLayout(context);
        profileRow.setGravity(Gravity.CENTER_VERTICAL);
        profileRow.setPadding(0, dp(12), 0, dp(16));
        root.addView(profileRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Avatar
        ImageView avatar = new ImageView(context);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatar.setBackgroundResource(R.drawable.bg_avatar_border);
        avatar.setPadding(dp(2), dp(2), dp(2), dp(2));
        FrameLayout avatarWrap = new FrameLayout(context);
        avatarWrap.addView(avatar, new FrameLayout.LayoutParams(dp(60), dp(60)));
        profileRow.addView(avatarWrap);

        // Name and level
        LinearLayout nameCol = new LinearLayout(context);
        nameCol.setOrientation(LinearLayout.VERTICAL);
        nameCol.setPadding(dp(14), 0, 0, 0);
        profileRow.addView(nameCol, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        String displayName = com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser() != null
                ? com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser().getDisplayName()
                : "Cliente";
        TextView nameTv = new TextView(context);
        nameTv.setText(displayName);
        nameTv.setTextSize(20);
        nameTv.setTextColor(color(R.color.text_primary));
        nameTv.setTypeface(Typeface.DEFAULT_BOLD);
        nameCol.addView(nameTv);

        // Level badge
        TextView levelBadge = new TextView(context);
        levelBadge.setText(up.nivel != null ? up.nivel : "Bronce");
        levelBadge.setTextSize(12);
        levelBadge.setTypeface(Typeface.DEFAULT_BOLD);
        levelBadge.setPadding(dp(12), dp(4), dp(12), dp(4));
        levelBadge.setTextColor(Color.WHITE);

        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setShape(GradientDrawable.RECTANGLE);
        badgeBg.setCornerRadius(dp(14));
        badgeBg.setColor(LevelColor.getColorInt(up.nivel));
        levelBadge.setBackground(badgeBg);
        nameCol.addView(levelBadge);

        // Load avatar
        if (com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser() != null) {
            String photoUrl = com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser().getPhotoUrl() != null
                    ? com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser().getPhotoUrl().toString()
                    : "";
            if (!photoUrl.isEmpty()) {
                imageLoader.load(photoUrl, avatar);
            }
        }

        // Points display card
        LinearLayout pointsCard = new LinearLayout(context);
        pointsCard.setOrientation(LinearLayout.VERTICAL);
        pointsCard.setPadding(dp(20), dp(20), dp(20), dp(20));
        pointsCard.setBackgroundResource(R.drawable.bg_card_accent);
        pointsCard.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.setMargins(0, 0, 0, dp(16));
        root.addView(pointsCard, cardParams);

        TextView puntosLabel = new TextView(context);
        puntosLabel.setText("PUNTOS ACUMULADOS");
        puntosLabel.setTextSize(11);
        puntosLabel.setTextColor(color(R.color.text_muted));
        puntosLabel.setLetterSpacing(0.1f);
        pointsCard.addView(puntosLabel);

        TextView puntosValue = new TextView(context);
        puntosValue.setText(String.valueOf(up.puntos));
        puntosValue.setTextSize(48);
        puntosValue.setTextColor(color(R.color.gold));
        puntosValue.setTypeface(Typeface.DEFAULT_BOLD);
        pointsCard.addView(puntosValue);

        // Progress section
        Level current = viewModel.getCurrentLevel().getValue();
        Level next = viewModel.getNextLevel().getValue();
        Integer progress = viewModel.getProgressToNext().getValue();
        String msg = viewModel.getProgressMessage().getValue();

        if (current != null && next != null) {
            // Progress bar
            ProgressBar progressBar = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
            progressBar.setProgress(progress != null ? progress : 0);
            progressBar.setMax(100);
            progressBar.setProgressDrawable(ContextCompat.getDrawable(context, R.drawable.bg_progress_gold));
            progressBar.setMinimumHeight(dp(8));
            LinearLayout.LayoutParams progParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(8));
            progParams.setMargins(0, dp(16), 0, dp(8));
            root.addView(progressBar, progParams);

            // Animate progress
            ObjectAnimator anim = ObjectAnimator.ofInt(progressBar, "progress", 0, progress != null ? progress : 0);
            anim.setDuration(800);
            anim.setInterpolator(new DecelerateInterpolator());
            anim.start();

            // Level labels
            LinearLayout levelRow = new LinearLayout(context);
            levelRow.setOrientation(LinearLayout.HORIZONTAL);
            root.addView(levelRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView currentLevelLabel = new TextView(context);
            currentLevelLabel.setText(current.nombre + " (" + current.rangoMin + " pts)");
            currentLevelLabel.setTextSize(11);
            currentLevelLabel.setTextColor(LevelColor.getColorInt(current.nombre));
            levelRow.addView(currentLevelLabel, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView nextLevelLabel = new TextView(context);
            nextLevelLabel.setText(next.nombre + " (" + next.rangoMin + " pts)");
            nextLevelLabel.setTextSize(11);
            nextLevelLabel.setTextColor(LevelColor.getColorInt(next.nombre));
            nextLevelLabel.setGravity(Gravity.END);
            levelRow.addView(nextLevelLabel, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            // Progress message
            if (msg != null && !msg.isEmpty()) {
                TextView msgTv = new TextView(context);
                msgTv.setText(msg);
                msgTv.setTextSize(13);
                msgTv.setTextColor(color(R.color.text_secondary));
                msgTv.setGravity(Gravity.CENTER);
                msgTv.setPadding(0, dp(6), 0, 0);
                root.addView(msgTv);
            }
        } else if (current != null) {
            TextView maxMsg = new TextView(context);
            maxMsg.setText("¡Nivel máximo alcanzado: " + current.nombre + "!");
            maxMsg.setTextSize(14);
            maxMsg.setTextColor(color(R.color.gold));
            maxMsg.setTypeface(Typeface.DEFAULT_BOLD);
            maxMsg.setGravity(Gravity.CENTER);
            maxMsg.setPadding(0, dp(12), 0, 0);
            root.addView(maxMsg);
        }

        // Stats row
        LinearLayout statsRow = new LinearLayout(context);
        statsRow.setPadding(0, dp(12), 0, dp(8));
        root.addView(statsRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        statsRow.addView(buildStatCard("Visitas", String.valueOf(up.visitasTotales)));
        statsRow.addView(buildStatCard("Este mes", String.valueOf(up.visitasDelMes)));
        statsRow.addView(buildStatCard("Canjeados", String.valueOf(up.premiosCanjeados)));

        // History section
        TextView historyHeader = new TextView(context);
        historyHeader.setText("📜 Historial de puntos");
        historyHeader.setTextSize(16);
        historyHeader.setTextColor(color(R.color.text_primary));
        historyHeader.setTypeface(Typeface.DEFAULT_BOLD);
        historyHeader.setPadding(0, dp(16), 0, dp(8));
        root.addView(historyHeader);

        viewModel.getPointsHistory().observeForever(history -> {
            if (history == null || history.isEmpty()) {
                TextView empty = new TextView(context);
                empty.setText("Aún no tienes actividad. ¡Visita la barbería para ganar puntos!");
                empty.setTextSize(13);
                empty.setTextColor(color(R.color.text_muted));
                empty.setPadding(0, dp(8), 0, 0);
                root.addView(empty);
                return;
            }
            for (PointsHistory ph : history) {
                root.addView(buildHistoryItem(ph));
            }
        });
    }

    private LinearLayout buildStatCard(String label, String value) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(8), dp(10), dp(8), dp(10));
        card.setBackgroundResource(R.drawable.bg_card);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        params.setMargins(dp(3), 0, dp(3), 0);
        card.setLayoutParams(params);

        TextView valTv = new TextView(context);
        valTv.setText(value);
        valTv.setTextSize(18);
        valTv.setTextColor(color(R.color.gold));
        valTv.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(valTv);

        TextView labelTv = new TextView(context);
        labelTv.setText(label);
        labelTv.setTextSize(10);
        labelTv.setTextColor(color(R.color.text_muted));
        card.addView(labelTv);

        return card;
    }

    private View buildHistoryItem(PointsHistory ph) {
        LinearLayout row = new LinearLayout(context);
        row.setPadding(dp(4), dp(8), dp(4), dp(8));

        String sign = ph.puntos >= 0 ? "+" : "";
        String motivoEmoji;
        switch (ph.motivo) {
            case "visita": motivoEmoji = "✂️ "; break;
            case "ruleta": motivoEmoji = "🎡 "; break;
            case "cumpleaños": motivoEmoji = "🎂 "; break;
            case "promocion": motivoEmoji = "🔥 "; break;
            default: motivoEmoji = "⭐ ";
        }

        TextView motivoTv = new TextView(context);
        motivoTv.setText(motivoEmoji + ph.motivo);
        motivoTv.setTextSize(13);
        motivoTv.setTextColor(color(R.color.text_primary));
        row.addView(motivoTv, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView puntosTv = new TextView(context);
        puntosTv.setText(sign + ph.puntos + " pts");
        puntosTv.setTextSize(13);
        puntosTv.setTextColor(color(R.color.gold));
        puntosTv.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(puntosTv);

        return row;
    }

    // ── Rewards Catalog (client view) ──────────────────

    /** Build the rewards catalog screen — shows active rewards with redeem button. */
    public View buildRewardsCatalog() {
        ScrollView scroll = new ScrollView(context);
        scroll.setBackgroundColor(color(R.color.background));
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(24), dp(16), dp(24));
        scroll.addView(root);

        TextView backBtn = new TextView(context);
        backBtn.setText("← Volver al menú");
        backBtn.setTextSize(14);
        backBtn.setTextColor(color(R.color.gold));
        backBtn.setOnClickListener(v -> { if (backListener != null) backListener.onBack(); });
        root.addView(backBtn);

        TextView header = new TextView(context);
        header.setText("🎁 Premios Disponibles");
        header.setTextSize(24);
        header.setTextColor(color(R.color.gold));
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setGravity(Gravity.CENTER);
        header.setPadding(0, dp(8), 0, dp(16));
        root.addView(header);

        // Load rewards from Firestore
        com.google.firebase.firestore.FirebaseFirestore db = com.google.firebase.firestore.FirebaseFirestore.getInstance();
        db.collection("rewards")
                .whereEqualTo("activo", true)
                .orderBy("puntosRequeridos", com.google.firebase.firestore.Query.Direction.ASCENDING)
                .get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot.isEmpty()) {
                        TextView empty = new TextView(context);
                        empty.setText("No hay premios disponibles en este momento.");
                        empty.setTextSize(14);
                        empty.setTextColor(color(R.color.text_muted));
                        empty.setGravity(Gravity.CENTER);
                        root.addView(empty);
                        return;
                    }
                    for (com.google.firebase.firestore.QueryDocumentSnapshot doc : snapshot) {
                        Reward r = doc.toObject(Reward.class);
                        r.id = doc.getId();
                        root.addView(buildRewardCard(r));
                    }
                })
                .addOnFailureListener(e -> {
                    TextView error = new TextView(context);
                    error.setText("Error al cargar premios.");
                    error.setTextSize(14);
                    error.setTextColor(color(R.color.text_muted));
                    error.setGravity(Gravity.CENTER);
                    root.addView(error);
                });

        return scroll;
    }

    private View buildRewardCard(Reward reward) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setBackgroundResource(R.drawable.bg_card);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, 0, 0, dp(10));
        card.setLayoutParams(params);

        TextView nameTv = new TextView(context);
        nameTv.setText(safe(reward.nombre));
        nameTv.setTextSize(16);
        nameTv.setTextColor(color(R.color.text_primary));
        nameTv.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(nameTv);

        if (reward.descripcion != null && !reward.descripcion.isEmpty()) {
            TextView descTv = new TextView(context);
            descTv.setText(reward.descripcion);
            descTv.setTextSize(13);
            descTv.setTextColor(color(R.color.text_secondary));
            card.addView(descTv);
        }

        LinearLayout bottomRow = new LinearLayout(context);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        bottomRow.setGravity(Gravity.CENTER_VERTICAL);
        bottomRow.setPadding(0, dp(8), 0, 0);
        card.addView(bottomRow);

        TextView ptsTv = new TextView(context);
        ptsTv.setText(reward.puntosRequeridos + " pts");
        ptsTv.setTextSize(14);
        ptsTv.setTextColor(color(R.color.gold));
        ptsTv.setTypeface(Typeface.DEFAULT_BOLD);
        bottomRow.addView(ptsTv, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView redeemBtn = new TextView(context);
        redeemBtn.setText("Canjear");
        redeemBtn.setTextSize(13);
        redeemBtn.setTextColor(color(R.color.text_on_gold));
        redeemBtn.setTypeface(Typeface.DEFAULT_BOLD);
        redeemBtn.setPadding(dp(14), dp(6), dp(14), dp(6));
        redeemBtn.setBackgroundResource(R.drawable.bg_button_gold);
        redeemBtn.setClickable(true);
        redeemBtn.setFocusable(true);
        redeemBtn.setOnClickListener(v -> redeemReward(reward));
        bottomRow.addView(redeemBtn);

        return card;
    }

    private void redeemReward(Reward reward) {
        com.google.firebase.auth.FirebaseUser user = com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            Toast.makeText(context, "Debes iniciar sesión", Toast.LENGTH_SHORT).show();
            return;
        }
        String uid = user.getUid();
        com.google.firebase.firestore.FirebaseFirestore db = com.google.firebase.firestore.FirebaseFirestore.getInstance();

        // Check user points
        db.collection("usuarios").document(uid).get()
                .addOnSuccessListener(snapshot -> {
                    Long puntos = snapshot.getLong("puntos");
                    int userPts = puntos != null ? puntos.intValue() : 0;
                    if (userPts < reward.puntosRequeridos) {
                        Toast.makeText(context, "No tienes suficientes puntos. Te faltan " +
                                (reward.puntosRequeridos - userPts) + " pts.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    // Deduct points
                    int newPts = userPts - reward.puntosRequeridos;
                    java.util.Map<String, Object> updates = new java.util.HashMap<>();
                    updates.put("puntos", newPts);
                    db.collection("usuarios").document(uid).update(updates);

                    // Save redemption
                    java.util.Map<String, Object> redemption = new java.util.HashMap<>();
                    redemption.put("uid", uid);
                    redemption.put("rewardId", reward.id);
                    redemption.put("nombrePremio", reward.nombre);
                    redemption.put("puntosGastados", reward.puntosRequeridos);
                    redemption.put("fecha", new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                            .format(new java.util.Date()));
                    db.collection("reward_redemptions").add(redemption);

                    // Save points history
                    java.util.Map<String, Object> history = new java.util.HashMap<>();
                    history.put("uid", uid);
                    history.put("puntos", -reward.puntosRequeridos);
                    history.put("motivo", "canje");
                    history.put("fecha", new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
                            .format(new java.util.Date()));
                    db.collection("points_history").add(history);

                    // Update premiosCanjeados counter
                    Long canjeados = snapshot.getLong("premiosCanjeados");
                    int newCanjeados = (canjeados != null ? canjeados.intValue() : 0) + 1;
                    db.collection("usuarios").document(uid).update("premiosCanjeados", newCanjeados);

                    Toast.makeText(context, "¡Premio canjeado con éxito!", Toast.LENGTH_SHORT).show();
                })
                .addOnFailureListener(e -> Toast.makeText(context, "Error al verificar puntos", Toast.LENGTH_SHORT).show());
    }

    // ── Roulette (client view) ─────────────────────────

    /** Build the roulette screen. */
    public View buildRoulette() {
        ScrollView scroll = new ScrollView(context);
        scroll.setBackgroundColor(color(R.color.background));
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(24), dp(16), dp(24));
        scroll.addView(root);

        TextView backBtn = new TextView(context);
        backBtn.setText("← Volver al menú");
        backBtn.setTextSize(14);
        backBtn.setTextColor(color(R.color.gold));
        backBtn.setOnClickListener(v -> { if (backListener != null) backListener.onBack(); });
        root.addView(backBtn);

        TextView header = new TextView(context);
        header.setText("🎡 Ruleta de la Suerte");
        header.setTextSize(24);
        header.setTextColor(color(R.color.gold));
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setGravity(Gravity.CENTER);
        header.setPadding(0, dp(8), 0, dp(16));
        root.addView(header);

        // Load roulette rewards from Firestore
        com.google.firebase.firestore.FirebaseFirestore db = com.google.firebase.firestore.FirebaseFirestore.getInstance();
        db.collection("roulette_rewards")
                .get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot.isEmpty()) {
                        TextView empty = new TextView(context);
                        empty.setText("No hay recompensas configuradas para la ruleta.");
                        empty.setTextSize(14);
                        empty.setTextColor(color(R.color.text_muted));
                        empty.setGravity(Gravity.CENTER);
                        root.addView(empty);
                        return;
                    }

                    // Build prize list
                    java.util.List<RouletteReward> prizes = new java.util.ArrayList<>();
                    for (com.google.firebase.firestore.QueryDocumentSnapshot doc : snapshot) {
                        RouletteReward rr = doc.toObject(RouletteReward.class);
                        rr.id = doc.getId();
                        prizes.add(rr);
                    }

                    // Roulette wheel display (text-based prize list)
                    LinearLayout wheelLayout = new LinearLayout(context);
                    wheelLayout.setOrientation(LinearLayout.VERTICAL);
                    wheelLayout.setPadding(dp(16), dp(16), dp(16), dp(16));
                    wheelLayout.setBackgroundResource(R.drawable.bg_card);
                    LinearLayout.LayoutParams wheelParams = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    wheelParams.setMargins(0, 0, 0, dp(16));
                    root.addView(wheelLayout, wheelParams);

                    for (int i = 0; i < prizes.size(); i++) {
                        RouletteReward rr = prizes.get(i);
                        LinearLayout prizeRow = new LinearLayout(context);
                        prizeRow.setOrientation(LinearLayout.HORIZONTAL);
                        prizeRow.setPadding(dp(4), dp(6), dp(4), dp(6));
                        wheelLayout.addView(prizeRow);

                        String emoji = getRouletteEmoji(i);
                        TextView prizeTv = new TextView(context);
                        String label = emoji + " " + safe(rr.nombre);
                        if (rr.puntos > 0) label += " (+" + rr.puntos + " pts)";
                        if (rr.descuento > 0) label += " (" + rr.descuento + "% dto)";
                        prizeTv.setText(label);
                        prizeTv.setTextSize(14);
                        prizeTv.setTextColor(color(R.color.text_primary));
                        prizeRow.addView(prizeTv, new LinearLayout.LayoutParams(
                                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                        TextView probTv = new TextView(context);
                        int pct = (int)(rr.probabilidad * 100);
                        probTv.setText(pct + "%");
                        probTv.setTextSize(12);
                        probTv.setTextColor(color(R.color.gold));
                        prizeRow.addView(probTv);
                    }

                    // Spin button
                    TextView spinBtn = new TextView(context);
                    spinBtn.setText("🎰 ¡Girar!");
                    spinBtn.setTextSize(18);
                    spinBtn.setTextColor(color(R.color.text_on_gold));
                    spinBtn.setTypeface(Typeface.DEFAULT_BOLD);
                    spinBtn.setGravity(Gravity.CENTER);
                    spinBtn.setPadding(dp(24), dp(14), dp(24), dp(14));
                    spinBtn.setBackgroundResource(R.drawable.bg_button_gold);
                    spinBtn.setClickable(true);
                    spinBtn.setFocusable(true);
                    LinearLayout.LayoutParams spinParams = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    spinParams.setMargins(0, dp(8), 0, 0);
                    root.addView(spinBtn, spinParams);

                    TextView resultTv = new TextView(context);
                    resultTv.setGravity(Gravity.CENTER);
                    resultTv.setPadding(0, dp(12), 0, 0);
                    root.addView(resultTv);

                    spinBtn.setOnClickListener(v -> {
                        String result = spinRoulette(prizes);
                        resultTv.setText("🎉 " + result);
                        resultTv.setTextSize(16);
                        resultTv.setTextColor(color(R.color.gold));
                        resultTv.setTypeface(Typeface.DEFAULT_BOLD);
                    });
                })
                .addOnFailureListener(e -> {
                    TextView error = new TextView(context);
                    error.setText("Error al cargar la ruleta.");
                    error.setTextSize(14);
                    error.setTextColor(color(R.color.text_muted));
                    error.setGravity(Gravity.CENTER);
                    root.addView(error);
                });

        return scroll;
    }

    private String getRouletteEmoji(int index) {
        String[] emojis = {"⭐", "💎", "🔥", "🎯", "💫", "🌟", "✨", "🎲"};
        return emojis[index % emojis.length];
    }

    private String spinRoulette(java.util.List<RouletteReward> prizes) {
        double rand = Math.random();
        double cumulative = 0;
        for (RouletteReward rr : prizes) {
            cumulative += rr.probabilidad;
            if (rand <= cumulative) {
                // Award the prize
                com.google.firebase.auth.FirebaseUser user = com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser();
                if (user != null && rr.puntos > 0) {
                    String uid = user.getUid();
                    com.google.firebase.firestore.FirebaseFirestore db = com.google.firebase.firestore.FirebaseFirestore.getInstance();
                    db.collection("usuarios").document(uid).get()
                            .addOnSuccessListener(snapshot -> {
                                Long pts = snapshot.getLong("puntos");
                                int newPts = (pts != null ? pts.intValue() : 0) + rr.puntos;
                                db.collection("usuarios").document(uid).update("puntos", newPts);

                                java.util.Map<String, Object> history = new java.util.HashMap<>();
                                history.put("uid", uid);
                                history.put("puntos", rr.puntos);
                                history.put("motivo", "ruleta");
                                history.put("fecha", new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
                                        .format(new java.util.Date()));
                                db.collection("points_history").add(history);
                            });
                }
                return "¡Ganaste: " + safe(rr.nombre) + "!" + (rr.puntos > 0 ? " (+" + rr.puntos + " pts)" : "");
            }
        }
        // Fallback
        return "¡Inténtalo de nuevo!";
    }

    private String safe(String v) { return v == null ? "" : v; }

    // ── Helpers ────────────────────────────────────────

    private int color(int resId) {
        return ContextCompat.getColor(context, resId);
    }

    public interface OnBackListener {
        void onBack();
    }

    private OnBackListener backListener;

    public void setOnBackListener(OnBackListener listener) {
        this.backListener = listener;
    }
}
