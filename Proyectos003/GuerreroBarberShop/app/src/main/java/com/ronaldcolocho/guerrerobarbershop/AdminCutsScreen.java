package com.ronaldcolocho.guerrerobarbershop;

import android.content.Context;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Cuts screen: category tabs, upload button, list with ✏️ Destacar and 🗑️ Eliminar.
 * Feedback: toast on toggle featured, immediate visual refresh, delete removes from Firestore + Cloudinary.
 */
public final class AdminCutsScreen {

    private final Context context;
    private final int dp;
    private final FirebaseFirestore db;
    private final ImageLoader imageLoader;
    private final ExecutorService ioExecutor = Executors.newFixedThreadPool(2);
    private String currentCategory = "hombre";

    private static final String[] CATEGORIES = {"hombre", "mujer", "ninos", "rayas", "antes_despues"};
    private static final String[] CATEGORY_LABELS = {"Hombre", "Mujer", "Niños", "Rayas", "Antes/Después"};

    public AdminCutsScreen(Context context, ImageLoader imageLoader) {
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

        root.addView(headerText("✂️ Gestión de Cortes"));

        // Category tabs
        LinearLayout tabRow = new LinearLayout(context);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setPadding(0, dp(4), 0, dp(12));
        root.addView(tabRow);
        for (int i = 0; i < CATEGORIES.length; i++) {
            final String cat = CATEGORIES[i];
            final String label = CATEGORY_LABELS[i];
            TextView tab = new TextView(context);
            tab.setText(label);
            tab.setTextSize(12);
            tab.setTypeface(Typeface.DEFAULT_BOLD);
            tab.setPadding(dp(12), dp(8), dp(12), dp(8));
            tab.setGravity(Gravity.CENTER);
            tab.setClickable(true);
            tab.setFocusable(true);
            boolean isActive = cat.equals(currentCategory);
            tab.setTextColor(isActive ? color(R.color.text_on_gold) : color(R.color.text_primary));
            tab.setBackgroundResource(isActive ? R.drawable.bg_button_gold : R.drawable.bg_card);
            LinearLayout.LayoutParams tabParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tabParams.setMargins(dp(3), 0, dp(3), 0);
            tab.setLayoutParams(tabParams);
            tab.setOnClickListener(v -> {
                currentCategory = cat;
                rebuildFull(root, tabRow);
            });
            tabRow.addView(tab);
        }

        root.addView(uploadButton("+ Subir imágenes a " + getCurrentLabel()));

        LinearLayout listContainer = new LinearLayout(context);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setPadding(0, dp(4), 0, 0);
        root.addView(listContainer);

        loadImages(listContainer);
        return scroll;
    }

    private void rebuildFull(LinearLayout root, LinearLayout tabRow) {
        for (int i = 0; i < tabRow.getChildCount(); i++) {
            TextView tab = (TextView) tabRow.getChildAt(i);
            boolean isActive = CATEGORIES[i].equals(currentCategory);
            tab.setTextColor(isActive ? color(R.color.text_on_gold) : color(R.color.text_primary));
            tab.setBackgroundResource(isActive ? R.drawable.bg_button_gold : R.drawable.bg_card);
        }
        for (int i = 0; i < root.getChildCount(); i++) {
            if (root.getChildAt(i) instanceof TextView) {
                TextView tv = (TextView) root.getChildAt(i);
                if (tv.getText().toString().startsWith("+ Subir")) {
                    tv.setText("+ Subir imágenes a " + getCurrentLabel());
                    break;
                }
            }
        }
        LinearLayout listContainer = null;
        boolean foundTabRow = false;
        for (int i = 0; i < root.getChildCount(); i++) {
            View v = root.getChildAt(i);
            if (v == tabRow) { foundTabRow = true; continue; }
            if (foundTabRow && v instanceof LinearLayout && !(v instanceof ScrollView)) {
                listContainer = (LinearLayout) v;
                break;
            }
        }
        if (listContainer != null) loadImages(listContainer);
    }

    private void loadImages(LinearLayout listContainer) {
        listContainer.removeAllViews();
        db.collection("cortes")
                .whereEqualTo("categoria", currentCategory)
                .limit(50)
                .get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot.isEmpty()) {
                        listContainer.addView(emptyCard("No hay fotos en esta categoría. Sube imágenes usando el botón de arriba."));
                        return;
                    }
                    for (QueryDocumentSnapshot doc : snapshot) {
                        listContainer.addView(buildCutCard(doc, listContainer));
                    }
                })
                .addOnFailureListener(e -> listContainer.addView(emptyCard("Error al cargar imágenes.")));
    }

    private View buildCutCard(QueryDocumentSnapshot doc, final LinearLayout listContainer) {
        String id = doc.getId();
        String url = doc.getString("imagenUrl");
        Boolean featured = doc.getBoolean("destacado");

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setBackgroundResource(R.drawable.bg_card);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, 0, 0, dp(8));
        card.setLayoutParams(params);

        // Image left
        ImageView img = new ImageView(context);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setLayoutParams(new LinearLayout.LayoutParams(dp(120), dp(120)));
        if (!s(url).isEmpty()) imageLoader.load(url, img);
        card.addView(img);

        // Right column
        LinearLayout rightCol = new LinearLayout(context);
        rightCol.setOrientation(LinearLayout.VERTICAL);
        rightCol.setPadding(dp(10), dp(8), dp(10), dp(8));
        card.addView(rightCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Firebase doc id as tag for refresh
        card.setTag(id);

        // Category label
        TextView catLabel = new TextView(context);
        catLabel.setText(getCurrentLabel());
        catLabel.setTextSize(14);
        catLabel.setTextColor(color(R.color.text_primary));
        catLabel.setTypeface(Typeface.DEFAULT_BOLD);
        rightCol.addView(catLabel);

        // Featured badge
        final boolean isFeatured = featured != null && featured;
        final LinearLayout badgeRow = new LinearLayout(context);
        if (isFeatured) {
            TextView badge = new TextView(context);
            badge.setText("⭐ Destacado");
            badge.setTextSize(11);
            badge.setTextColor(color(R.color.text_on_gold));
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            badge.setPadding(dp(6), dp(2), dp(6), dp(2));
            badge.setBackgroundResource(R.drawable.bg_button_gold);
            badgeRow.addView(badge);
        }
        rightCol.addView(badgeRow);

        // Spacer
        View spacer = new View(context);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(1, 0, 1f));
        rightCol.addView(spacer);

        // Action buttons
        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, dp(4), 0, 0);
        rightCol.addView(actions);

        // ✏️ Toggle featured
        final String docId = id;
        final boolean wasFeatured = isFeatured;
        final LinearLayout finalListContainer = listContainer;
        final TextView editBtn = new TextView(context);
        editBtn.setText("✏️ " + (wasFeatured ? "Quitar destacado" : "Destacar"));
        editBtn.setTextSize(12);
        editBtn.setTextColor(color(R.color.gold));
        editBtn.setTypeface(Typeface.DEFAULT_BOLD);
        editBtn.setPadding(dp(8), dp(6), dp(8), dp(6));
        editBtn.setBackgroundResource(R.drawable.bg_card);
        editBtn.setClickable(true);
        editBtn.setOnClickListener(v -> {
            boolean newFeatured = !wasFeatured;
            db.collection("cortes").document(docId).update("destacado", newFeatured);
            // Refresh list to show/hide badge and update button text
            loadImages(finalListContainer);
            toast(newFeatured ? "✅ Foto destacada" : "Se quitó destaque");
        });
        actions.addView(editBtn);

        View sep = new View(context);
        sep.setLayoutParams(new LinearLayout.LayoutParams(dp(6), 1));
        actions.addView(sep);

        // 🗑️ Delete
        TextView deleteBtn = new TextView(context);
        deleteBtn.setText("🗑️ Eliminar");
        deleteBtn.setTextSize(12);
        deleteBtn.setTextColor(color(R.color.destructive));
        deleteBtn.setTypeface(Typeface.DEFAULT_BOLD);
        deleteBtn.setPadding(dp(8), dp(6), dp(8), dp(6));
        deleteBtn.setBackgroundResource(R.drawable.bg_card);
        deleteBtn.setClickable(true);
        deleteBtn.setOnClickListener(v -> {
            String publicId = doc.getString("cloudinaryPublicId");
            db.collection("cortes").document(docId).delete();
            if (!s(publicId).isEmpty()) {
                ioExecutor.execute(() -> {
                    try { deleteFromCloudinary(publicId); } catch (Exception ignored) {}
                });
            }
            ((ViewGroup) card.getParent()).removeView(card);
            toast("🗑️ Foto eliminada");
        });
        actions.addView(deleteBtn);

        return card;
    }

    private void deleteFromCloudinary(String publicId) throws Exception {
        String apiSecret = "", apiKey = "", cloudName = "";
        try {
            cloudName = Class.forName("com.ronaldcolocho.guerrerobarbershop.BuildConfig")
                    .getField("CLOUDINARY_CLOUD_NAME").get(null).toString();
            apiKey = Class.forName("com.ronaldcolocho.guerrerobarbershop.BuildConfig")
                    .getField("CLOUDINARY_API_KEY").get(null).toString();
            apiSecret = Class.forName("com.ronaldcolocho.guerrerobarbershop.BuildConfig")
                    .getField("CLOUDINARY_API_SECRET").get(null).toString();
        } catch (Exception ignored) {}
        if (s(apiSecret).isEmpty() || s(apiKey).isEmpty() || s(cloudName).isEmpty()) return;
        long ts = System.currentTimeMillis() / 1000L;
        String sig = sha1("public_id=" + publicId + "&timestamp=" + ts + apiSecret);
        String body = "public_id=" + java.net.URLEncoder.encode(publicId, "UTF-8")
                + "&timestamp=" + ts
                + "&api_key=" + java.net.URLEncoder.encode(apiKey, "UTF-8")
                + "&signature=" + sig;
        URL url = new URL("https://api.cloudinary.com/v1_1/" + cloudName + "/image/destroy");
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.getOutputStream().write(body.getBytes());
        conn.getInputStream().close();
    }

    private String sha1(String v) {
        try {
            java.security.MessageDigest d = java.security.MessageDigest.getInstance("SHA-1");
            byte[] h = d.digest(v.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : h) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) { return ""; }
    }

    public void uploadImages(List<Uri> uris) {
        if (uris == null || uris.isEmpty()) return;
        final int total = uris.size();
        final AtomicInteger completed = new AtomicInteger(0);
        Handler mainHandler = new Handler(Looper.getMainLooper());
        Runnable updateProgress = () -> {
            int done = completed.get();
            toast("Subiendo " + done + "/" + total + "...");
            if (uploadButtonRef != null) {
                uploadButtonRef.setText("Subiendo " + done + "/" + total + "...");
                uploadButtonRef.setEnabled(false);
            }
            if (done == total) {
                if (uploadButtonRef != null) {
                    uploadButtonRef.setText("✅ " + total + " imágenes subidas");
                    uploadButtonRef.setEnabled(true);
                    mainHandler.postDelayed(() -> {
                        if (uploadButtonRef != null)
                            uploadButtonRef.setText("+ Subir imágenes a " + getCurrentLabel());
                    }, 2000);
                }
                toast("✅ " + total + " imágenes subidas correctamente");
            }
        };
        for (Uri uri : uris) {
            ioExecutor.execute(() -> {
                try {
                    String boundary = "gbs" + System.currentTimeMillis();
                    String cloudName = "", uploadPreset = "";
                    try {
                        cloudName = Class.forName("com.ronaldcolocho.guerrerobarbershop.BuildConfig")
                                .getField("CLOUDINARY_CLOUD_NAME").get(null).toString();
                        uploadPreset = Class.forName("com.ronaldcolocho.guerrerobarbershop.BuildConfig")
                                .getField("CLOUDINARY_UPLOAD_PRESET").get(null).toString();
                    } catch (Exception ignored) {}
                    if (s(cloudName).isEmpty() || s(uploadPreset).isEmpty()) return;

                    URL url = new URL("https://api.cloudinary.com/v1_1/" + cloudName + "/image/upload");
                    HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("POST");
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);

                    java.io.OutputStream out = conn.getOutputStream();
                    out.write(("--" + boundary + "\r\n").getBytes());
                    out.write("Content-Disposition: form-data; name=\"upload_preset\"\r\n\r\n".getBytes());
                    out.write((uploadPreset + "\r\n").getBytes());
                    out.write(("--" + boundary + "\r\n").getBytes());
                    out.write("Content-Disposition: form-data; name=\"folder\"\r\n\r\n".getBytes());
                    out.write((currentCategory + "/\r\n").getBytes());
                    out.write(("--" + boundary + "\r\n").getBytes());
                    out.write(("Content-Disposition: form-data; name=\"file\"; filename=\"image.jpg\"\r\n").getBytes());
                    out.write("Content-Type: image/jpeg\r\n\r\n".getBytes());
                    InputStream in = context.getContentResolver().openInputStream(uri);
                    byte[] buf = new byte[8192];
                    int n;
                    while (in != null && (n = in.read(buf)) != -1) out.write(buf, 0, n);
                    if (in != null) in.close();
                    out.write(("\r\n--" + boundary + "--\r\n").getBytes());
                    out.close();

                    int code = conn.getResponseCode();
                    InputStream resp = code < 400 ? conn.getInputStream() : conn.getErrorStream();
                    String responseBody = new String(readAllBytes(resp));
                    if (code < 400 && responseBody.contains("secure_url")) {
                        org.json.JSONObject json = new org.json.JSONObject(responseBody);
                        String secureUrl = json.optString("secure_url", "");
                        String publicId = json.optString("public_id", "");
                        if (!s(secureUrl).isEmpty()) {
                            DocumentReference ref = db.collection("cortes").document();
                            Map<String, Object> data = new HashMap<>();
                            data.put("id", ref.getId());
                            data.put("categoria", currentCategory);
                            data.put("imagenUrl", secureUrl);
                            data.put("cloudinaryPublicId", publicId);
                            data.put("createdAt", Timestamp.now());
                            ref.set(data);
                        }
                    }
                } catch (Exception ignored) {}
                int done = completed.incrementAndGet();
                mainHandler.post(updateProgress);
            });
        }
    }

    private TextView uploadButtonRef;

    private View uploadButton(String label) {
        uploadButtonRef = new TextView(context);
        uploadButtonRef.setText(label);
        uploadButtonRef.setTextSize(14);
        uploadButtonRef.setTextColor(color(R.color.text_on_gold));
        uploadButtonRef.setTypeface(Typeface.DEFAULT_BOLD);
        uploadButtonRef.setGravity(Gravity.CENTER);
        uploadButtonRef.setPadding(dp(16), dp(12), dp(16), dp(12));
        uploadButtonRef.setBackgroundResource(R.drawable.bg_button_gold);
        uploadButtonRef.setClickable(true);
        uploadButtonRef.setFocusable(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, dp(4), 0, dp(12));
        uploadButtonRef.setLayoutParams(params);
        uploadButtonRef.setOnClickListener(v -> {
            if (pickerListener != null) pickerListener.onPickImages();
        });
        return uploadButtonRef;
    }

    private void toast(String msg) {
        android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show();
    }

    private View emptyCard(String text) {
        LinearLayout card = new LinearLayout(context);
        card.setPadding(dp(16), dp(20), dp(16), dp(20));
        card.setBackgroundResource(R.drawable.bg_card);
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTextColor(color(R.color.text_muted));
        tv.setGravity(Gravity.CENTER);
        card.addView(tv);
        return card;
    }

    private TextView headerText(String text) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(20);
        tv.setTextColor(color(R.color.gold));
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(0, dp(4), 0, dp(12));
        return tv;
    }

    private String getCurrentLabel() {
        for (int i = 0; i < CATEGORIES.length; i++) {
            if (CATEGORIES[i].equals(currentCategory)) return CATEGORY_LABELS[i];
        }
        return currentCategory;
    }

    private byte[] readAllBytes(InputStream input) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = input.read(buf)) != -1) out.write(buf, 0, n);
        return out.toByteArray();
    }

    public interface OnPickImagesListener { void onPickImages(); }
    private OnPickImagesListener pickerListener;
    public void setOnPickImagesListener(OnPickImagesListener listener) { this.pickerListener = listener; }
    private Runnable back;
    public void setOnBackListener(Runnable listener) { this.back = listener; }
    public String getCurrentCategory() { return currentCategory; }
}