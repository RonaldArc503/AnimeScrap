package com.ronaldcolocho.guerrerobarbershop;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.Timestamp;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Standalone screen for managing services (CRUD + toggle active).
 * Handles: listing, creating, editing, deleting, activating/deactivating services.
 */
public final class AdminServicesScreen {

    private final Context context;
    private final int dp;
    private final FirebaseFirestore db;
    private final ImageLoader imageLoader;

    public AdminServicesScreen(Context context, ImageLoader imageLoader) {
        this.context = context;
        this.dp = (int) context.getResources().getDisplayMetrics().density;
        this.db = FirebaseFirestore.getInstance();
        this.imageLoader = imageLoader;
    }

    private int dp(int v) { return Math.round(v * dp); }
    private int color(int res) { return ContextCompat.getColor(context, res); }
    private String s(String v) { return v == null ? "" : v; }

    /** Build the full services management view. */
    public View build() {
        ScrollView scroll = new ScrollView(context);
        scroll.setBackgroundColor(color(R.color.background));
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(24), dp(16), dp(24));
        scroll.addView(root);

        // Back
        TextView backBtn = new TextView(context);
        backBtn.setText("← Volver a Administración");
        backBtn.setTextSize(14);
        backBtn.setTextColor(color(R.color.gold));
        backBtn.setOnClickListener(v -> { if (back != null) back.run(); });
        root.addView(backBtn);

        // Header
        root.addView(sectionText("💈 Gestión de Servicios"));

        // Create button
        root.addView(buttonGold("+ Crear Servicio", () -> openServiceDialog(null, root)));

        // Services list
        LinearLayout host = new LinearLayout(context);
        host.setOrientation(LinearLayout.VERTICAL);
        root.addView(host);

        db.collection("servicios")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .addSnapshotListener((snapshot, error) -> render(host, snapshot, error));

        return scroll;
    }

    private void render(LinearLayout host, com.google.firebase.firestore.QuerySnapshot snapshot, Exception error) {
        host.removeAllViews();
        if (error != null) { host.addView(infoCard("Error al cargar servicios.")); return; }
        if (snapshot == null || snapshot.isEmpty()) { host.addView(infoCard("No hay servicios registrados.")); return; }

        for (QueryDocumentSnapshot doc : snapshot) {
            String id = doc.getId();
            String nombre = doc.getString("nombre");
            String desc = doc.getString("descripcion");
            String imagen = doc.getString("imagen");
            Object precioObj = doc.get("precio");
            double precio = precioObj instanceof Number ? ((Number) precioObj).doubleValue() : 0;
            boolean activo = doc.getBoolean("activo") != null && doc.getBoolean("activo");

            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(14), dp(12), dp(14), dp(12));
            card.setBackgroundResource(R.drawable.bg_card);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMargins(0, 0, 0, dp(6));
            card.setLayoutParams(params);

            if (!s(imagen).isEmpty()) {
                android.widget.ImageView img = new android.widget.ImageView(context);
                img.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                img.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(120)));
                img.setPadding(0, 0, 0, dp(8));
                imageLoader.load(imagen, img);
                card.addView(img);
            }

            card.addView(textView(nombre, 15, true));
            if (!s(desc).isEmpty()) card.addView(textView(desc, 12, false));

            LinearLayout infoRow = new LinearLayout(context);
            infoRow.setOrientation(LinearLayout.HORIZONTAL);
            infoRow.setGravity(Gravity.CENTER_VERTICAL);
            infoRow.setPadding(0, dp(4), 0, 0);

            card.addView(infoRow);
            infoRow.addView(textView("$" + String.format("%.2f", precio), 13, true), new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            infoRow.addView(textView(activo ? "🟢 Activo" : "🔴 Inactivo", 11, false));

            // Actions
            LinearLayout actions = new LinearLayout(context);
            actions.setOrientation(LinearLayout.HORIZONTAL);

            actions.addView(actionBtn("Editar", () -> {
                if (id != null && !id.isEmpty()) openServiceDialog(new ServiceData(id, nombre, desc, precio, imagen, activo), host);
            }));
            actions.addView(actionBtn(activo ? "Desactivar" : "Activar", () ->
                    db.collection("servicios").document(id).update("activo", !activo)));
            actions.addView(actionBtn("Eliminar", () ->
                    new AlertDialog.Builder(context)
                            .setTitle("Eliminar servicio")
                            .setMessage("¿Eliminar " + nombre + "?")
                            .setNegativeButton("Cancelar", null)
                            .setPositiveButton("Eliminar", (d, w) -> db.collection("servicios").document(id).delete())
                            .show()));

            card.addView(actions);
            host.addView(card);
        }
    }

    // ── Dialog ──────────────────────────────────────────

    private void openServiceDialog(ServiceData existing, LinearLayout hostRef) {
        LinearLayout form = new LinearLayout(context);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(8), dp(16), 0);

        EditText nameInput = new EditText(context);
        nameInput.setHint("Nombre del servicio");
        nameInput.setText(existing != null ? existing.nombre : "");
        nameInput.setTextColor(color(R.color.text_primary));
        form.addView(nameInput);

        EditText priceInput = new EditText(context);
        priceInput.setHint("Precio");
        priceInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        priceInput.setText(existing != null ? String.valueOf(existing.precio) : "");
        priceInput.setTextColor(color(R.color.text_primary));
        form.addView(priceInput);

        EditText descInput = new EditText(context);
        descInput.setHint("Descripción");
        descInput.setText(existing != null ? existing.descripcion : "");
        descInput.setTextColor(color(R.color.text_primary));
        form.addView(descInput);

        new AlertDialog.Builder(context)
                .setTitle(existing == null ? "Crear Servicio" : "Editar Servicio")
                .setView(form)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Guardar", (dialog, which) -> {
                    String name = nameInput.getText().toString().trim();
                    String priceTxt = priceInput.getText().toString().trim();
                    if (name.isEmpty() || priceTxt.isEmpty()) { toast("Nombre y precio obligatorios"); return; }
                    double p;
                    try { p = Double.parseDouble(priceTxt); } catch (NumberFormatException e) { toast("Precio inválido"); return; }
                    String desc = descInput.getText().toString().trim();
                    saveService(existing, name, p, desc);
                })
                .show();
    }

    private void saveService(ServiceData existing, String name, double price, String description) {
        DocumentReference ref = existing == null ? db.collection("servicios").document()
                : db.collection("servicios").document(existing.id);
        Map<String, Object> data = new HashMap<>();
        data.put("id", ref.getId());
        data.put("nombre", name);
        data.put("descripcion", description);
        data.put("precio", price);
        data.put("imagen", existing != null ? existing.imagen : "");
        data.put("activo", existing == null || existing.activo);
        data.put("updatedAt", Timestamp.now());
        if (existing == null) data.put("createdAt", Timestamp.now());
        if (existing == null) ref.set(data).addOnFailureListener(e -> toast("Error al guardar"));
        else ref.update(data).addOnFailureListener(e -> toast("Error al actualizar"));
        toast("Servicio guardado");
    }

    // ── Helpers ─────────────────────────────────────────

    private static class ServiceData {
        String id, nombre, descripcion, imagen;
        double precio;
        boolean activo;
        ServiceData(String id, String nombre, String descripcion, double precio, String imagen, boolean activo) {
            this.id = id; this.nombre = nombre; this.descripcion = descripcion;
            this.precio = precio; this.imagen = imagen; this.activo = activo;
        }
    }

    private View buttonGold(String label, Runnable onClick) {
        TextView btn = new TextView(context);
        btn.setText(label);
        btn.setTextSize(14);
        btn.setTextColor(color(R.color.text_on_gold));
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(16), dp(12), dp(16), dp(12));
        btn.setBackgroundResource(R.drawable.bg_button_gold);
        btn.setClickable(true);
        btn.setFocusable(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, 0, 0, dp(12));
        btn.setLayoutParams(params);
        btn.setOnClickListener(v -> onClick.run());
        return btn;
    }

    private View actionBtn(String label, Runnable onClick) {
        TextView btn = new TextView(context);
        btn.setText(label);
        btn.setTextSize(12);
        btn.setTextColor(color(R.color.gold));
        btn.setPadding(dp(10), dp(6), dp(10), dp(6));
        btn.setOnClickListener(v -> onClick.run());
        return btn;
    }

    private TextView textView(String text, int size, boolean bold) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(size);
        tv.setTextColor(color(R.color.text_primary));
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private TextView sectionText(String text) {
        TextView tv = textView(text, 20, true);
        tv.setTextColor(color(R.color.gold));
        tv.setPadding(0, dp(4), 0, dp(14));
        return tv;
    }

    private View infoCard(String text) {
        LinearLayout card = new LinearLayout(context);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackgroundResource(R.drawable.bg_card);
        card.addView(textView(text, 13, false));
        return card;
    }

    private void toast(String msg) {
        android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show();
    }

    private Runnable back;

    public void setOnBackListener(Runnable listener) { this.back = listener; }
}