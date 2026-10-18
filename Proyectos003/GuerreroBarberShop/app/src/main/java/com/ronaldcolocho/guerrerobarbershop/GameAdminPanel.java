package com.ronaldcolocho.guerrerobarbershop;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Admin configuration panel for the GAME loyalty system.
 * Handles rewards management, roulette rewards, and loyalty settings.
 */
public final class GameAdminPanel {

    private final Context context;
    private final int dp;
    private final FirebaseFirestore db;
    private final FirebaseAuth auth;

    public GameAdminPanel(Context context) {
        this.context = context;
        this.dp = (int) context.getResources().getDisplayMetrics().density;
        this.db = FirebaseFirestore.getInstance();
        this.auth = FirebaseAuth.getInstance();
    }

    private int dp(int value) { return Math.round(value * dp); }
    private int color(int res) { return ContextCompat.getColor(context, res); }
    private String safe(String v) { return v == null ? "" : v; }

    // ── Admin Loyalty Config Section ────────────────────

    /** Build the full admin config view for the GAME loyalty system. */
    public View buildAdminConfig() {
        ScrollView scroll = new ScrollView(context);
        scroll.setBackgroundColor(color(R.color.background));
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(24), dp(16), dp(24));
        scroll.addView(root);

        TextView header = new TextView(context);
        header.setText("GAME - Fidelización");
        header.setTextSize(22);
        header.setTextColor(color(R.color.gold));
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setPadding(0, 0, 0, dp(16));
        root.addView(header);

        // QR Scanner button
        root.addView(adminButton("📷 Escanear QR de Cliente", () -> {
            if (scanListener != null) scanListener.onScanRequested();
        }));
        // Seed data button (only visible if doc doesn't exist)
        root.addView(adminButton("Restaurar Niveles y Config Default", () -> seedInitialData()));
        // Configuration sections
        root.addView(adminButton("Administrar Premios", () -> loadAdminRewards(root)));
        root.addView(adminButton("Configurar Ruleta", () -> loadAdminRoulette(root)));
        root.addView(adminButton("Configurar Puntos/Visitas", () -> loadAdminSettings(root)));

        return scroll;
    }

    private View adminButton(String label, Runnable onClick) {
        TextView btn = new TextView(context);
        btn.setText(label);
        btn.setTextSize(15);
        btn.setTextColor(color(R.color.text_on_gold));
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(16), dp(14), dp(16), dp(14));
        btn.setBackgroundResource(R.drawable.bg_button_gold);
        btn.setClickable(true);
        btn.setFocusable(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, 0, 0, dp(10));
        btn.setLayoutParams(params);
        btn.setOnClickListener(v -> onClick.run());
        return btn;
    }

    // ── Admin Rewards ───────────────────────────────────

    private void loadAdminRewards(LinearLayout root) {
        root.removeAllViews();
        TextView title = new TextView(context);
        title.setText("Administrar Premios");
        title.setTextSize(18);
        title.setTextColor(color(R.color.gold));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        // Back button
        root.addView(smallButton("← Volver", () -> buildAdminConfigInto(root)));

        // Create reward button
        root.addView(adminButton("➕ Crear Premio", () -> showCreateRewardDialog(root)));

        db.collection("rewards")
                .orderBy("puntosRequeridos", Query.Direction.ASCENDING)
                .get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot.isEmpty()) {
                        root.addView(infoCard("No hay premios configurados. Usa el botón 'Crear Premio' para agregar uno."));
                        return;
                    }
                    for (QueryDocumentSnapshot doc : snapshot) {
                        String id = doc.getId();
                        String nombre = doc.getString("nombre");
                        Long pts = doc.getLong("puntosRequeridos");
                        Long cant = doc.getLong("cantidad");
                        Boolean activo = doc.getBoolean("activo");

                        LinearLayout card = new LinearLayout(context);
                        card.setPadding(dp(12), dp(10), dp(12), dp(10));
                        card.setBackgroundResource(R.drawable.bg_card);
                        card.setOrientation(LinearLayout.VERTICAL);
                        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        cardParams.setMargins(0, dp(6), 0, dp(6));
                        card.setLayoutParams(cardParams);

                        TextView nameTv = new TextView(context);
                        nameTv.setText(safe(nombre) + " — " + (pts != null ? pts : 0) + " pts");
                        nameTv.setTextSize(14);
                        nameTv.setTextColor(color(R.color.text_primary));
                        nameTv.setTypeface(Typeface.DEFAULT_BOLD);
                        card.addView(nameTv);

                        TextView infoTv = new TextView(context);
                        infoTv.setText("Disponibles: " + (cant != null ? cant : 0) + " | " +
                                (activo != null && activo ? "Activo" : "Inactivo"));
                        infoTv.setTextSize(12);
                        infoTv.setTextColor(color(R.color.text_muted));
                        card.addView(infoTv);

                        LinearLayout actions = new LinearLayout(context);
                        actions.setOrientation(LinearLayout.HORIZONTAL);
                        TextView toggleBtn = new TextView(context);
                        toggleBtn.setText(activo != null && activo ? "Desactivar" : "Activar");
                        toggleBtn.setTextSize(12);
                        toggleBtn.setTextColor(color(R.color.gold));
                        toggleBtn.setPadding(dp(8), dp(4), dp(8), dp(4));
                        toggleBtn.setOnClickListener(v ->
                                db.collection("rewards").document(id)
                                        .update("activo", activo == null || !activo));
                        actions.addView(toggleBtn);

                        TextView deleteBtn = new TextView(context);
                        deleteBtn.setText("Eliminar");
                        deleteBtn.setTextSize(12);
                        deleteBtn.setTextColor(color(R.color.destructive));
                        deleteBtn.setPadding(dp(12), dp(4), dp(8), dp(4));
                        deleteBtn.setOnClickListener(v ->
                                db.collection("rewards").document(id).delete());
                        actions.addView(deleteBtn);
                        card.addView(actions);
                        root.addView(card);
                    }
                });
    }

    private void showCreateRewardDialog(LinearLayout root) {
        LinearLayout form = new LinearLayout(context);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(8), dp(16), 0);

        EditText nameInput = new EditText(context);
        nameInput.setHint("Nombre del premio");
        nameInput.setHintTextColor(color(R.color.text_secondary));
        nameInput.setTextColor(color(R.color.text_primary));
        form.addView(nameInput);

        EditText descInput = new EditText(context);
        descInput.setHint("Descripción (opcional)");
        descInput.setHintTextColor(color(R.color.text_secondary));
        descInput.setTextColor(color(R.color.text_primary));
        form.addView(descInput);

        EditText ptsInput = new EditText(context);
        ptsInput.setHint("Puntos requeridos");
        ptsInput.setHintTextColor(color(R.color.text_secondary));
        ptsInput.setTextColor(color(R.color.text_primary));
        ptsInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        form.addView(ptsInput);

        EditText qtyInput = new EditText(context);
        qtyInput.setHint("Cantidad disponible");
        qtyInput.setHintTextColor(color(R.color.text_secondary));
        qtyInput.setTextColor(color(R.color.text_primary));
        qtyInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        form.addView(qtyInput);

        new AlertDialog.Builder(context)
                .setTitle("Crear Premio")
                .setView(form)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Guardar", (dialog, which) -> {
                    String nombre = nameInput.getText().toString().trim();
                    String ptsStr = ptsInput.getText().toString().trim();
                    String qtyStr = qtyInput.getText().toString().trim();
                    if (nombre.isEmpty() || ptsStr.isEmpty()) {
                        toast("Nombre y puntos son obligatorios.");
                        return;
                    }
                    Map<String, Object> data = new HashMap<>();
                    data.put("nombre", nombre);
                    data.put("descripcion", descInput.getText().toString().trim());
                    data.put("puntosRequeridos", Integer.parseInt(ptsStr));
                    data.put("cantidad", qtyStr.isEmpty() ? 1 : Integer.parseInt(qtyStr));
                    data.put("activo", true);
                    db.collection("rewards").add(data)
                            .addOnSuccessListener(ref -> {
                                toast("Premio creado correctamente.");
                                loadAdminRewards(root);
                            })
                            .addOnFailureListener(e -> toast("Error al crear premio: " + e.getMessage()));
                })
                .show();
    }

    // ── Admin Roulette ──────────────────────────────────

    private void loadAdminRoulette(LinearLayout root) {
        root.removeAllViews();
        TextView title = new TextView(context);
        title.setText("Configurar Ruleta");
        title.setTextSize(18);
        title.setTextColor(color(R.color.gold));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        // Back button
        root.addView(smallButton("← Volver", () -> buildAdminConfigInto(root)));

        // Create roulette reward button
        root.addView(adminButton("➕ Agregar a Ruleta", () -> showCreateRouletteRewardDialog(root)));

        db.collection("roulette_rewards")
                .get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot.isEmpty()) {
                        root.addView(infoCard("No hay recompensas de ruleta configuradas. Usa el botón 'Agregar a Ruleta'."));
                        return;
                    }
                    for (QueryDocumentSnapshot doc : snapshot) {
                        String id = doc.getId();
                        String nombre = doc.getString("nombre");
                        Double prob = doc.getDouble("probabilidad");
                        Long pts = doc.getLong("puntos");
                        Long max = doc.getLong("cantidadMaxima");
                        Long entregados = doc.getLong("entregados");

                        LinearLayout card = new LinearLayout(context);
                        card.setPadding(dp(12), dp(10), dp(12), dp(10));
                        card.setBackgroundResource(R.drawable.bg_card);
                        card.setOrientation(LinearLayout.VERTICAL);
                        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        cardParams.setMargins(0, dp(6), 0, dp(6));
                        card.setLayoutParams(cardParams);

                        TextView nameTv = new TextView(context);
                        nameTv.setText(safe(nombre) + " — Prob: " +
                                (prob != null ? (int)(prob * 100) : 0) + "%");
                        nameTv.setTextSize(14);
                        nameTv.setTextColor(color(R.color.text_primary));
                        nameTv.setTypeface(Typeface.DEFAULT_BOLD);
                        card.addView(nameTv);

                        String info = (pts != null && pts > 0 ? pts + " pts | " : "") +
                                "Máx: " + (max != null ? max : "∞") +
                                " | Entregados: " + (entregados != null ? entregados : 0);
                        TextView infoTv = new TextView(context);
                        infoTv.setText(info);
                        infoTv.setTextSize(12);
                        infoTv.setTextColor(color(R.color.text_muted));
                        card.addView(infoTv);

                        LinearLayout actions = new LinearLayout(context);
                        actions.setOrientation(LinearLayout.HORIZONTAL);

                        TextView deleteBtn = new TextView(context);
                        deleteBtn.setText("Eliminar");
                        deleteBtn.setTextSize(12);
                        deleteBtn.setTextColor(color(R.color.destructive));
                        deleteBtn.setPadding(dp(12), dp(4), dp(8), dp(4));
                        deleteBtn.setOnClickListener(v ->
                                db.collection("roulette_rewards").document(id).delete()
                                        .addOnSuccessListener(done -> {
                                            toast("Recompensa eliminada.");
                                            loadAdminRoulette(root);
                                        }));
                        actions.addView(deleteBtn);
                        card.addView(actions);
                        root.addView(card);
                    }
                });
    }

    private void showCreateRouletteRewardDialog(LinearLayout root) {
        LinearLayout form = new LinearLayout(context);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(8), dp(16), 0);

        EditText nameInput = new EditText(context);
        nameInput.setHint("Nombre del premio");
        nameInput.setHintTextColor(color(R.color.text_secondary));
        nameInput.setTextColor(color(R.color.text_primary));
        form.addView(nameInput);

        EditText probInput = new EditText(context);
        probInput.setHint("Probabilidad (%) — ej: 30");
        probInput.setHintTextColor(color(R.color.text_secondary));
        probInput.setTextColor(color(R.color.text_primary));
        probInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        form.addView(probInput);

        EditText ptsInput = new EditText(context);
        ptsInput.setHint("Puntos a otorgar (0 si no da puntos)");
        ptsInput.setHintTextColor(color(R.color.text_secondary));
        ptsInput.setTextColor(color(R.color.text_primary));
        ptsInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        form.addView(ptsInput);

        EditText maxInput = new EditText(context);
        maxInput.setHint("Cantidad máxima (dejar vacío = ilimitado)");
        maxInput.setHintTextColor(color(R.color.text_secondary));
        maxInput.setTextColor(color(R.color.text_primary));
        maxInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        form.addView(maxInput);

        new AlertDialog.Builder(context)
                .setTitle("Agregar a Ruleta")
                .setView(form)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Guardar", (dialog, which) -> {
                    String nombre = nameInput.getText().toString().trim();
                    String probStr = probInput.getText().toString().trim();
                    if (nombre.isEmpty() || probStr.isEmpty()) {
                        toast("Nombre y probabilidad son obligatorios.");
                        return;
                    }
                    double probabilidad = Double.parseDouble(probStr) / 100.0;
                    Map<String, Object> data = new HashMap<>();
                    data.put("nombre", nombre);
                    data.put("probabilidad", probabilidad);
                    String ptsStr = ptsInput.getText().toString().trim();
                    data.put("puntos", ptsStr.isEmpty() ? 0 : Integer.parseInt(ptsStr));
                    data.put("descuento", 0);
                    String maxStr = maxInput.getText().toString().trim();
                    data.put("cantidadMaxima", maxStr.isEmpty() ? 999999 : Integer.parseInt(maxStr));
                    data.put("entregados", 0);
                    db.collection("roulette_rewards").add(data)
                            .addOnSuccessListener(ref -> {
                                toast("Recompensa de ruleta creada.");
                                loadAdminRoulette(root);
                            })
                            .addOnFailureListener(e -> toast("Error: " + e.getMessage()));
                })
                .show();
    }

    // ── Admin Settings ──────────────────────────────────

    private void loadAdminSettings(LinearLayout root) {
        root.removeAllViews();
        TextView title = new TextView(context);
        title.setText("Configurar Puntos/Visitas");
        title.setTextSize(18);
        title.setTextColor(color(R.color.gold));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        root.addView(smallButton("← Volver", () -> buildAdminConfigInto(root)));

        db.collection("settings_loyalty").document("default")
                .get()
                .addOnSuccessListener(snapshot -> {
                    Long primera = snapshot.getLong("visitas.primera");
                    Long segunda = snapshot.getLong("visitas.segundaDelMes");
                    Long tercera = snapshot.getLong("visitas.terceraDelMes");

                    addEditableField(root, "Primera visita (pts)", String.valueOf(primera != null ? primera : 10),
                            v -> {
                                EditText et = (EditText) ((ViewGroup) v).getChildAt(1);
                                String val = et.getText().toString().trim();
                                saveSetting("visitas.primera", val.isEmpty() ? 10 : Integer.parseInt(val));
                            });
                    addEditableField(root, "Segunda visita del mes (pts)", String.valueOf(segunda != null ? segunda : 15),
                            v -> {
                                EditText et = (EditText) ((ViewGroup) v).getChildAt(1);
                                String val = et.getText().toString().trim();
                                saveSetting("visitas.segundaDelMes", val.isEmpty() ? 15 : Integer.parseInt(val));
                            });
                    addEditableField(root, "Tercera visita del mes (pts)", String.valueOf(tercera != null ? tercera : 20),
                            v -> {
                                EditText et = (EditText) ((ViewGroup) v).getChildAt(1);
                                String val = et.getText().toString().trim();
                                saveSetting("visitas.terceraDelMes", val.isEmpty() ? 20 : Integer.parseInt(val));
                            });
                });
    }

    private void addEditableField(LinearLayout root, String label, String value, View.OnClickListener saveHandler) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(8), 0, dp(8));
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        row.setLayoutParams(params);

        TextView labelTv = new TextView(context);
        labelTv.setText(label);
        labelTv.setTextSize(13);
        labelTv.setTextColor(color(R.color.text_primary));
        row.addView(labelTv, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        EditText edit = new EditText(context);
        edit.setText(value);
        edit.setTextSize(13);
        edit.setTextColor(color(R.color.gold));
        edit.setPadding(dp(8), dp(4), dp(8), dp(4));
        edit.setBackgroundResource(R.drawable.bg_card);
        edit.setGravity(Gravity.CENTER);
        row.addView(edit, new LinearLayout.LayoutParams(dp(80), ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView saveBtn = new TextView(context);
        saveBtn.setText("💾");
        saveBtn.setTextSize(16);
        saveBtn.setPadding(dp(8), dp(4), dp(4), dp(4));
        saveBtn.setOnClickListener(saveHandler);
        row.addView(saveBtn);

        root.addView(row);
    }

    private void saveSetting(String field, int value) {
        Map<String, Object> updates = new HashMap<>();
        updates.put(field, value);
        db.collection("settings_loyalty").document("default")
                .update(updates)
                .addOnSuccessListener(done -> toast("Configuración guardada"))
                .addOnFailureListener(e -> toast("Error al guardar"));
    }

    private void toast(String msg) {
        android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show();
    }

    private View infoCard(String text) {
        LinearLayout card = new LinearLayout(context);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackgroundResource(R.drawable.bg_card);
        card.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTextColor(color(R.color.text_muted));
        tv.setGravity(Gravity.CENTER);
        card.addView(tv);
        return card;
    }

    private View smallButton(String label, Runnable onClick) {
        TextView btn = new TextView(context);
        btn.setText(label);
        btn.setTextSize(13);
        btn.setTextColor(color(R.color.gold));
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setPadding(dp(4), dp(4), dp(4), dp(4));
        btn.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btn.setLayoutParams(params);
        return btn;
    }

    private void buildAdminConfigInto(LinearLayout root) {
        // Replace root content with the main admin config view
        ScrollView scroll = new ScrollView(context);
        scroll.setBackgroundColor(color(R.color.background));
        LinearLayout newRoot = new LinearLayout(context);
        newRoot.setOrientation(LinearLayout.VERTICAL);
        newRoot.setPadding(dp(16), dp(24), dp(16), dp(24));
        scroll.addView(newRoot);

        // Copy the same content as buildAdminConfig
        TextView header = new TextView(context);
        header.setText("GAME - Fidelización");
        header.setTextSize(22);
        header.setTextColor(color(R.color.gold));
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setPadding(0, 0, 0, dp(16));
        newRoot.addView(header);

        newRoot.addView(adminButton("📷 Escanear QR de Cliente", () -> {
            if (scanListener != null) scanListener.onScanRequested();
        }));
        newRoot.addView(adminButton("Restaurar Niveles y Config Default", () -> seedInitialData()));
        newRoot.addView(adminButton("Administrar Premios", () -> loadAdminRewards(newRoot)));
        newRoot.addView(adminButton("Configurar Ruleta", () -> loadAdminRoulette(newRoot)));
        newRoot.addView(adminButton("Configurar Puntos/Visitas", () -> loadAdminSettings(newRoot)));

        ViewGroup parent = (ViewGroup) root.getParent();
        if (parent != null) {
            parent.removeAllViews();
            parent.addView(scroll);
        }
    }

    // ── Scan Listener ───────────────────────────────────

    public interface OnScanRequestListener {
        void onScanRequested();
    }

    private OnScanRequestListener scanListener;

    public void setOnScanRequestListener(OnScanRequestListener listener) {
        this.scanListener = listener;
    }

    // ── Seed Initial Data ───────────────────────────────

    /** Create default levels, settings_loyalty, rewards, and roulette rewards if they don't exist. */
    public void seedInitialData() {
        // Check if levels already exist
        db.collection("levels").limit(1).get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot.isEmpty()) {
                        // Create 4 levels
                        db.collection("levels").document("bronce").set(new java.util.HashMap<String, Object>() {{
                            put("nombre", "Bronce");
                            put("rangoMin", 0);
                            put("rangoMax", 199);
                            put("descuento", 5);
                            put("color", "#CD7F32");
                            put("icono", "bronze");
                        }});
                        db.collection("levels").document("plata").set(new java.util.HashMap<String, Object>() {{
                            put("nombre", "Plata");
                            put("rangoMin", 200);
                            put("rangoMax", 499);
                            put("descuento", 10);
                            put("color", "#C0C0C0");
                            put("icono", "silver");
                        }});
                        db.collection("levels").document("oro").set(new java.util.HashMap<String, Object>() {{
                            put("nombre", "Oro");
                            put("rangoMin", 500);
                            put("rangoMax", 999);
                            put("descuento", 15);
                            put("color", "#D4AF37");
                            put("icono", "gold");
                        }});
                        db.collection("levels").document("diamante").set(new java.util.HashMap<String, Object>() {{
                            put("nombre", "Diamante");
                            put("rangoMin", 1000);
                            put("rangoMax", 99999);
                            put("descuento", 20);
                            put("color", "#B9F2FF");
                            put("icono", "diamond");
                        }});
                    }
                });

        // Check if settings_loyalty exists
        db.collection("settings_loyalty").document("default").get()
                .addOnSuccessListener(snapshot -> {
                    if (!snapshot.exists()) {
                        Map<String, Object> settings = new HashMap<>();
                        Map<String, Object> visitas = new HashMap<>();
                        visitas.put("primera", 10);
                        visitas.put("segundaDelMes", 15);
                        visitas.put("terceraDelMes", 20);
                        settings.put("visitas", visitas);
                        Map<String, Object> bonificaciones = new HashMap<>();
                        bonificaciones.put("2visitas", 5);
                        bonificaciones.put("4visitas", 15);
                        bonificaciones.put("8visitas", 30);
                        settings.put("bonificaciones", bonificaciones);
                        Map<String, Object> eventos = new HashMap<>();
                        eventos.put("cumpleaños", 50);
                        eventos.put("promociones", 25);
                        settings.put("eventos", eventos);
                        Map<String, Object> ruleta = new HashMap<>();
                        ruleta.put("girosPorDia", 1);
                        ruleta.put("girosPorSemana", 3);
                        ruleta.put("girosPorMes", 10);
                        settings.put("ruleta", ruleta);
                        db.collection("settings_loyalty").document("default").set(settings);
                    }
                });

        // Seed initial rewards if none exist
        db.collection("rewards").limit(1).get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot.isEmpty()) {
                        Map<String, Object> reward1 = new HashMap<>();
                        reward1.put("nombre", "Descuento 15%");
                        reward1.put("descripcion", "15% de descuento en tu próximo servicio");
                        reward1.put("puntosRequeridos", 100);
                        reward1.put("cantidad", 50);
                        reward1.put("activo", true);
                        db.collection("rewards").add(reward1);

                        Map<String, Object> reward2 = new HashMap<>();
                        reward2.put("nombre", "Corte gratis");
                        reward2.put("descripcion", "Un corte de cabello completamente gratis");
                        reward2.put("puntosRequeridos", 250);
                        reward2.put("cantidad", 20);
                        reward2.put("activo", true);
                        db.collection("rewards").add(reward2);

                        Map<String, Object> reward3 = new HashMap<>();
                        reward3.put("nombre", "Producto capilar");
                        reward3.put("descripcion", "Producto capilar de nuestra tienda");
                        reward3.put("puntosRequeridos", 150);
                        reward3.put("cantidad", 30);
                        reward3.put("activo", true);
                        db.collection("rewards").add(reward3);
                    }
                });

        // Seed initial roulette rewards if none exist
        db.collection("roulette_rewards").limit(1).get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot.isEmpty()) {
                        Map<String, Object> rr1 = new HashMap<>();
                        rr1.put("nombre", "+5 Puntos");
                        rr1.put("probabilidad", 0.35);
                        rr1.put("puntos", 5);
                        rr1.put("descuento", 0);
                        rr1.put("cantidadMaxima", 999999);
                        rr1.put("entregados", 0);
                        db.collection("roulette_rewards").add(rr1);

                        Map<String, Object> rr2 = new HashMap<>();
                        rr2.put("nombre", "+10 Puntos");
                        rr2.put("probabilidad", 0.25);
                        rr2.put("puntos", 10);
                        rr2.put("descuento", 0);
                        rr2.put("cantidadMaxima", 999999);
                        rr2.put("entregados", 0);
                        db.collection("roulette_rewards").add(rr2);

                        Map<String, Object> rr3 = new HashMap<>();
                        rr3.put("nombre", "5% Descuento");
                        rr3.put("probabilidad", 0.20);
                        rr3.put("puntos", 0);
                        rr3.put("descuento", 5);
                        rr3.put("cantidadMaxima", 100);
                        rr3.put("entregados", 0);
                        db.collection("roulette_rewards").add(rr3);

                        Map<String, Object> rr4 = new HashMap<>();
                        rr4.put("nombre", "Corte Gratis");
                        rr4.put("probabilidad", 0.05);
                        rr4.put("puntos", 0);
                        rr4.put("descuento", 100);
                        rr4.put("cantidadMaxima", 5);
                        rr4.put("entregados", 0);
                        db.collection("roulette_rewards").add(rr4);

                        Map<String, Object> rr5 = new HashMap<>();
                        rr5.put("nombre", "Sigue participando");
                        rr5.put("probabilidad", 0.15);
                        rr5.put("puntos", 0);
                        rr5.put("descuento", 0);
                        rr5.put("cantidadMaxima", 999999);
                        rr5.put("entregados", 0);
                        db.collection("roulette_rewards").add(rr5);

                        toast("Datos iniciales creados: niveles, configuración, premios y ruleta.");
                    }
                });
    }
}