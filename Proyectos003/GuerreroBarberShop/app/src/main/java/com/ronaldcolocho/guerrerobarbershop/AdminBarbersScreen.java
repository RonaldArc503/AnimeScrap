package com.ronaldcolocho.guerrerobarbershop;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import java.util.HashMap;
import java.util.Map;

/**
 * Standalone screen for managing barbers (CRUD + toggle active).
 */
public final class AdminBarbersScreen {

    private final Context context;
    private final int dp;
    private final FirebaseFirestore db;
    private final ImageLoader imageLoader;

    public AdminBarbersScreen(Context context, ImageLoader imageLoader) {
        this.context = context;
        this.dp = (int) context.getResources().getDisplayMetrics().density;
        this.db = FirebaseFirestore.getInstance();
        this.imageLoader = imageLoader;
    }

    private int dp(int v) { return Math.round(v * dp); }
    private int color(int res) { return ContextCompat.getColor(context, res); }
    private String s(String v) { return v == null ? "" : v; }

    public View build() {
        ScrollView scroll = new ScrollView(context);
        scroll.setBackgroundColor(color(R.color.background));
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(24), dp(16), dp(24));
        scroll.addView(root);

        TextView backBtn = new TextView(context);
        backBtn.setText("← Volver a Administración");
        backBtn.setTextSize(14);
        backBtn.setTextColor(color(R.color.gold));
        backBtn.setOnClickListener(v -> { if (back != null) back.run(); });
        root.addView(backBtn);

        root.addView(sectionText("🧑 Gestión de Barberos"));
        root.addView(buttonGold("+ Crear Barbero", () -> openBarberDialog(null, "", "", "", "", "", true)));

        LinearLayout host = new LinearLayout(context);
        host.setOrientation(LinearLayout.VERTICAL);
        root.addView(host);

        db.collection("barberos")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .addSnapshotListener((snapshot, error) -> {
                    host.removeAllViews();
                    if (error != null) { host.addView(infoCard("Error al cargar barberos.")); return; }
                    if (snapshot == null || snapshot.isEmpty()) {
                        host.addView(infoCard("No hay barberos registrados."));
                        return;
                    }
                    for (QueryDocumentSnapshot doc : snapshot) {
                        host.addView(buildBarberCard(doc));
                    }
                });

        return scroll;
    }

    private View buildBarberCard(QueryDocumentSnapshot doc) {
        String id = doc.getId();
        String nombre = doc.getString("nombre");
        String especialidad = doc.getString("especialidad");
        String descripcion = doc.getString("descripcion");
        String experiencia = doc.getString("experiencia");
        String foto = doc.getString("foto");
        boolean activo = doc.getBoolean("activo") != null && doc.getBoolean("activo");

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackgroundResource(R.drawable.bg_card);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, 0, 0, dp(8));
        card.setLayoutParams(params);

        // Photo + name row
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(row);

        ImageView avatar = new ImageView(context);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatar.setBackgroundResource(R.drawable.bg_avatar_border);
        avatar.setPadding(dp(2), dp(2), dp(2), dp(2));
        FrameLayout wrap = new FrameLayout(context);
        wrap.addView(avatar, new FrameLayout.LayoutParams(dp(50), dp(50)));
        row.addView(wrap);
        if (!s(foto).isEmpty()) imageLoader.load(foto, avatar);

        LinearLayout info = new LinearLayout(context);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(12), 0, 0, 0);
        row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        info.addView(textView(nombre, 15, true));
        if (!s(especialidad).isEmpty()) info.addView(textView(especialidad, 12, false));
        info.addView(textView(activo ? "🟢 Activo" : "🔴 Inactivo", 11, false));

        // Actions
        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, dp(8), 0, 0);
        actions.addView(actionBtn("Editar", () -> openBarberDialog(id, nombre, especialidad, descripcion, experiencia, foto, activo)));
        actions.addView(actionBtn(activo ? "Desactivar" : "Activar", () ->
                db.collection("barberos").document(id).update("activo", !activo)));
        actions.addView(actionBtn("Eliminar", () ->
                new AlertDialog.Builder(context)
                        .setTitle("Eliminar barbero")
                        .setMessage("¿Eliminar a " + nombre + "?")
                        .setNegativeButton("Cancelar", null)
                        .setPositiveButton("Eliminar", (d, w) -> db.collection("barberos").document(id).delete())
                        .show()));
        card.addView(actions);

        return card;
    }

    private void openBarberDialog(String existingId, String nombre, String especialidad, String descripcion, String experiencia, String foto, boolean activo) {
        LinearLayout form = new LinearLayout(context);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(8), dp(16), 0);

        EditText nameInput = new EditText(context);
        nameInput.setHint("Nombre");
        nameInput.setText(nombre != null ? nombre : "");
        nameInput.setTextColor(color(R.color.text_primary));
        form.addView(nameInput);

        EditText specInput = new EditText(context);
        specInput.setHint("Especialidad");
        specInput.setText(especialidad != null ? especialidad : "");
        specInput.setTextColor(color(R.color.text_primary));
        form.addView(specInput);

        EditText descInput = new EditText(context);
        descInput.setHint("Descripción");
        descInput.setText(descripcion != null ? descripcion : "");
        descInput.setTextColor(color(R.color.text_primary));
        form.addView(descInput);

        EditText expInput = new EditText(context);
        expInput.setHint("Experiencia (ej: 5 años)");
        expInput.setText(experiencia != null ? experiencia : "");
        expInput.setTextColor(color(R.color.text_primary));
        form.addView(expInput);

        new AlertDialog.Builder(context)
                .setTitle(existingId == null ? "Crear Barbero" : "Editar Barbero")
                .setView(form)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Guardar", (dialog, which) -> {
                    String name = nameInput.getText().toString().trim();
                    if (name.isEmpty()) { toast("Nombre obligatorio"); return; }
                    saveBarber(existingId, name, specInput.getText().toString().trim(),
                            descInput.getText().toString().trim(), expInput.getText().toString().trim(), foto, activo);
                })
                .show();
    }

    private void saveBarber(String existingId, String name, String specialty, String desc, String exp, String foto, boolean active) {
        DocumentReference ref = existingId == null ? db.collection("barberos").document()
                : db.collection("barberos").document(existingId);
        Map<String, Object> data = new HashMap<>();
        data.put("id", ref.getId());
        data.put("nombre", name);
        data.put("especialidad", specialty);
        data.put("descripcion", desc);
        data.put("experiencia", exp);
        data.put("foto", foto != null ? foto : "");
        data.put("activo", existingId == null || active);
        data.put("updatedAt", Timestamp.now());
        if (existingId == null) data.put("createdAt", Timestamp.now());
        if (existingId == null) ref.set(data);
        else ref.update(data);
        toast("Barbero guardado");
    }

    // ── Helpers ─────────────────────────────────────────

    private View buttonGold(String label, Runnable onClick) {
        TextView btn = new TextView(context);
        btn.setText(label);
        btn.setTextSize(14);
        btn.setTextColor(color(R.color.text_on_gold));
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(16), dp(12), dp(16), dp(12));
        btn.setBackgroundResource(R.drawable.bg_button_gold);
        btn.setClickable(true); btn.setFocusable(true);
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