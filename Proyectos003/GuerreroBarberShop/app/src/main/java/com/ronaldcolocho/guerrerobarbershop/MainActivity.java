package com.ronaldcolocho.guerrerobarbershop;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.HorizontalScrollView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.tasks.Task;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.firestore.AggregateSource;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreSettings;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private static final int NAV_HOME = 0;
    private static final int NAV_SERVICES = 1;
    private static final int NAV_GALLERY = 2;
    private static final int NAV_APPOINTMENTS = 3;
    private static final int NAV_ACCOUNT = 4;
    private static final int NAV_ADMIN = 5;
    private static final int NAV_GAME = 6;

    private static final String ROLE_ADMIN = "Admin";
    private static final String ROLE_CLIENT = "Cliente";
    private static final String[] CUT_CATEGORIES = {"hombre", "mujer", "ninos", "rayas", "antes_despues"};
    private static final String[] APPOINTMENT_STATES = {"pendiente", "confirmada", "completada", "cancelada"};

    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private GoogleSignInClient googleSignInClient;
    private ActivityResultLauncher<Intent> googleLoginLauncher;
    private ActivityResultLauncher<String> imagePickerLauncher;
    private ActivityResultLauncher<String> multiImageLauncher;
    private final ExecutorService ioExecutor = Executors.newFixedThreadPool(4);
    private ImageCache imageCache;
    private ImageLoader imageLoader;
    private DataCache dataCache;
    private ImageLightbox imageLightbox;

    private FrameLayout contentHost;
    private LinearLayout bottomNavigation;
    private int selectedNav = NAV_HOME;
    private boolean currentUserIsAdmin;
    private ImageSelectionHandler imageSelectionHandler;
    private ListenerRegistration userListener;
    private final List<ListenerRegistration> screenListeners = new ArrayList<>();

    private interface ImageSelectionHandler {
        void onImageSelected(Uri uri);
    }

    private interface OperationCallback {
        void onSuccess();

        void onError(String message);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        getWindow().setStatusBarColor(color(R.color.status_bar));
        getWindow().setNavigationBarColor(color(R.color.background));

        contentHost = findViewById(R.id.content_host);
        bottomNavigation = findViewById(R.id.bottom_navigation);
        auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        imageCache = new ImageCache(this);
        imageLoader = new ImageLoader(imageCache);
        dataCache = new DataCache(this);
        imageLightbox = new ImageLightbox(this, imageCache);

        int webClientId = getResources().getIdentifier("default_web_client_id", "string", getPackageName());
        GoogleSignInOptions signInOptions = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(webClientId == 0 ? "" : getString(webClientId))
                .requestEmail()
                .build();
        googleSignInClient = GoogleSignIn.getClient(this, signInOptions);

        googleLoginLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    Task<GoogleSignInAccount> task = GoogleSignIn.getSignedInAccountFromIntent(result.getData());
                    try {
                        GoogleSignInAccount account = task.getResult(ApiException.class);
                        signInWithGoogle(account.getIdToken());
                    } catch (ApiException error) {
                        toast("No se pudo iniciar sesión con Google.");
                    }
                });

        // Camera permission request launcher (field-level for reuse)
        this.cameraPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                isGranted -> {
                    if (isGranted) {
                        ScanOptions options = new ScanOptions();
                        options.setDesiredBarcodeFormats(ScanOptions.QR_CODE);
                        options.setPrompt("Escanea el código QR del cliente");
                        options.setBeepEnabled(false);
                        options.setOrientationLocked(true);
                        qrScanLauncher.launch(options);
                    } else {
                        toast("Permiso de cámara denegado. No se puede escanear QR.");
                    }
                });

        // QR scanner launcher (ZXing) — assigned to field so launchQRScanner can use it
        this.qrScanLauncher = registerForActivityResult(
                new ScanContract(),
                result -> {
                    if (result.getContents() != null) {
                        processScanResult(result.getContents());
                    } else {
                        toast("Escaneo cancelado.");
                    }
                });

        imagePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.GetContent(),
                uri -> {
                    if (uri != null && imageSelectionHandler != null) {
                        ImageSelectionHandler handler = imageSelectionHandler;
                        imageSelectionHandler = null;
                        handler.onImageSelected(uri);
                    }
                });

        // Multi-image picker for AdminCutsScreen (registered in onCreate to avoid crash)
        final java.util.List<Uri>[] pendingImages = new java.util.List[1];
        multiImageLauncher = registerForActivityResult(
                new ActivityResultContracts.GetMultipleContents(),
                uris -> {
                    if (uris != null && !uris.isEmpty()) {
                        if (pendingImages[0] != null) {
                            pendingImages[0].clear();
                            pendingImages[0].addAll(uris);
                        }
                        // Pass URIs directly to current cuts screen for upload
                        if (currentCutsScreen != null) {
                            currentCutsScreen.uploadImages(uris);
                        }
                    }
                });

        auth.addAuthStateListener(firebaseAuth -> {
            FirebaseUser user = firebaseAuth.getCurrentUser();
            clearScreenListener();
            if (user == null) {
                currentUserIsAdmin = false;
                detachUserListener();
                showLogin();
            } else {
                observeUserProfile(user);
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        clearScreenListener();
        detachUserListener();
        ioExecutor.shutdownNow();
    }

    private void observeUserProfile(FirebaseUser user) {
        createUserDocumentIfNeeded(user);
        detachUserListener();
        userListener = db.collection("usuarios").document(user.getUid())
                .addSnapshotListener((snapshot, error) -> {
                    if (error != null) {
                        toast("No se pudo cargar la cuenta.");
                        return;
                    }
                    currentUserIsAdmin = snapshot != null && isAdminRole(snapshot.getString("rol"));
                    if (selectedNav == NAV_ADMIN && !currentUserIsAdmin) {
                        selectedNav = NAV_HOME;
                    }
                    buildBottomNavigation();
                    showSection(selectedNav);
                });
    }

    private void createUserDocumentIfNeeded(FirebaseUser user) {
        DocumentReference ref = db.collection("usuarios").document(user.getUid());
        ref.get().addOnSuccessListener(snapshot -> {
            if (snapshot.exists()) {
                return;
            }
            Map<String, Object> data = new HashMap<>();
            data.put("uid", user.getUid());
            data.put("nombre", user.getDisplayName() == null ? "" : user.getDisplayName());
            data.put("email", user.getEmail() == null ? "" : user.getEmail());
            data.put("foto", user.getPhotoUrl() == null ? "" : user.getPhotoUrl().toString());
            data.put("rol", ROLE_CLIENT);
            data.put("createdAt", Timestamp.now());
            ref.set(data);
        });
    }

    private void signInWithGoogle(@Nullable String idToken) {
        if (idToken == null || idToken.trim().isEmpty()) {
            toast("Google no devolvió credenciales válidas.");
            return;
        }
        AuthCredential credential = GoogleAuthProvider.getCredential(idToken, null);
        auth.signInWithCredential(credential)
                .addOnFailureListener(error -> toast("No se pudo autenticar con Firebase."));
    }

    private void showLogin() {
        bottomNavigation.setVisibility(View.GONE);
        contentHost.removeAllViews();
        LinearLayout root = baseContentLayout();
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(color(R.color.background));

        TextView title = text("Iniciar Sesión", 30, R.color.text_primary, true);
        title.setGravity(Gravity.CENTER);
        root.addView(title, matchWrap());

        TextView button = button("Continuar con Google", false);
        LinearLayout.LayoutParams params = matchWrap();
        params.setMargins(0, dp(24), 0, 0);
        root.addView(button, params);
        button.setOnClickListener(v -> googleLoginLauncher.launch(googleSignInClient.getSignInIntent()));

        contentHost.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void buildBottomNavigation() {
        if (auth.getCurrentUser() == null) {
            bottomNavigation.setVisibility(View.GONE);
            return;
        }
        bottomNavigation.setVisibility(View.VISIBLE);
        bottomNavigation.removeAllViews();
        addNavItem(NAV_HOME, R.drawable.ic_home, "Inicio");
        addNavItem(NAV_GAME, R.drawable.ic_game, "GAME");
        addNavItem(NAV_SERVICES, R.drawable.ic_services, "Servicios");
        addNavItem(NAV_GALLERY, R.drawable.ic_styles, "Galería");
        addNavItem(NAV_APPOINTMENTS, R.drawable.ic_booking, "Citas");
        addNavItem(NAV_ACCOUNT, R.drawable.ic_profile, "Cuenta");
        if (currentUserIsAdmin) {
            addNavItem(NAV_ADMIN, R.drawable.ic_profile, "Administración");
        }
    }

    private void addNavItem(int navId, int iconRes, String label) {
        LinearLayout item = new LinearLayout(this);
        item.setGravity(Gravity.CENTER);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(dp(2), dp(3), dp(2), dp(2));
        item.setClickable(true);
        item.setFocusable(true);
        bottomNavigation.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter(color(navId == selectedNav ? R.color.gold : R.color.text_primary));
        item.addView(icon, new LinearLayout.LayoutParams(dp(21), dp(21)));

        TextView text = text(label, currentUserIsAdmin ? 8 : 10, navId == selectedNav ? R.color.gold : R.color.text_primary, true);
        text.setGravity(Gravity.CENTER);
        text.setSingleLine(false);
        item.addView(text, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        item.setBackgroundColor(navId == selectedNav ? color(R.color.gold_alpha_15) : color(R.color.transparent));
        item.setOnClickListener(v -> showSection(navId));
    }

    private void showSection(int navId) {
        if (auth.getCurrentUser() == null) {
            showLogin();
            return;
        }
        if (navId == NAV_ADMIN && !currentUserIsAdmin) {
            selectedNav = NAV_HOME;
            navId = NAV_HOME;
        }
        selectedNav = navId;
        buildBottomNavigation();
        clearScreenListener();
        contentHost.removeAllViews();

        switch (navId) {
            case NAV_GAME:
                showGame();
                break;
            case NAV_SERVICES:
                showServices();
                break;
            case NAV_GALLERY:
                showGallery();
                break;
            case NAV_APPOINTMENTS:
                showAppointments();
                break;
            case NAV_ACCOUNT:
                showAccount();
                break;
            case NAV_ADMIN:
                showAdmin();
                break;
            case NAV_HOME:
            default:
                showHome();
                break;
        }
    }

    private void showHome() {
        ScrollView scroll = baseScrollView();
        LinearLayout root = column();
        root.setBackgroundColor(color(R.color.background));
        scroll.addView(root);
        contentHost.addView(scroll);

        // ── Header ──────────────────────────────────────────────
        LinearLayout header = column();
        header.setPadding(dp(20), dp(52), dp(20), dp(24));
        header.setBackgroundColor(color(R.color.background_header));
        root.addView(header, matchWrap());

        // Welcome row with gold accent
        LinearLayout welcomeRow = row();
        welcomeRow.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(welcomeRow, matchWrap());

        LinearLayout titles = column();
        welcomeRow.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView welcomeLabel = text("BIENVENIDO", 11, R.color.gold, true);
        welcomeLabel.setLetterSpacing(0.12f);
        titles.addView(welcomeLabel);

        TextView shopTitle = text("Guerrero Barber Shop", 28, R.color.text_primary, true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleParams.setMargins(0, dp(2), 0, 0);
        shopTitle.setLayoutParams(titleParams);
        titles.addView(shopTitle);

        // Bell icon with notification dot
        FrameLayout bellWrap = new FrameLayout(this);
        ImageView bell = new ImageView(this);
        bell.setImageResource(R.drawable.ic_bell);
        bell.setColorFilter(color(R.color.gold));
        bell.setPadding(dp(10), dp(10), dp(10), dp(10));
        bell.setBackgroundResource(R.drawable.bg_circle_border);
        bellWrap.addView(bell, new FrameLayout.LayoutParams(dp(44), dp(44)));

        View dot = new View(this);
        dot.setBackgroundResource(R.drawable.bg_notification_dot);
        FrameLayout.LayoutParams dotParams = new FrameLayout.LayoutParams(dp(10), dp(10));
        dotParams.gravity = Gravity.TOP | Gravity.END;
        dotParams.setMargins(0, dp(8), dp(8), 0);
        bellWrap.addView(dot, dotParams);
        welcomeRow.addView(bellWrap, new LinearLayout.LayoutParams(dp(44), dp(44)));

        // ── Hero banner ────────────────────────────────────────
        FrameLayout hero = homeHero();
        LinearLayout.LayoutParams heroParams = matchWrap();
        heroParams.setMargins(0, dp(20), 0, 0);
        header.addView(hero, heroParams);

        // ── Body ───────────────────────────────────────────────
        LinearLayout body = baseContentLayout();
        body.setPadding(dp(20), dp(24), dp(20), dp(28));
        root.addView(body, matchWrap());

        // Quick actions
        LinearLayout quickActions = row();
        LinearLayout.LayoutParams quickParams = matchWrap();
        quickParams.setMargins(0, 0, 0, dp(20));
        body.addView(quickActions, quickParams);

        LinearLayout appointmentCard = homeQuickCard("Próxima Cita", "Cargando...", R.drawable.ic_clock);
        LinearLayout galleryCard = homeQuickCard("Galería", "Cargando...", R.drawable.ic_styles);

        quickActions.addView(appointmentCard, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams galleryParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        galleryParams.setMargins(dp(10), 0, 0, 0);
        quickActions.addView(galleryCard, galleryParams);

        loadNextAppointment((TextView) ((LinearLayout) ((LinearLayout) appointmentCard.getChildAt(0)).getChildAt(1)).getChildAt(1));
        db.collection("cortes").count().get(AggregateSource.SERVER)
                .addOnSuccessListener(count -> {
                    TextView val = (TextView) ((LinearLayout) ((LinearLayout) galleryCard.getChildAt(0)).getChildAt(1)).getChildAt(1);
                    val.setText(count.getCount() + " fotos");
                })
                .addOnFailureListener(error -> {
                    TextView val = (TextView) ((LinearLayout) ((LinearLayout) galleryCard.getChildAt(0)).getChildAt(1)).getChildAt(1);
                    val.setText("0 fotos");
                });

        // Services section
        body.addView(homeSectionHeader("Servicios", () -> showSection(NAV_SERVICES)));
        LinearLayout servicesRow = horizontalRow(body);
        db.collection("servicios")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(12)
                .get()
                .addOnSuccessListener(snapshot -> renderHorizontalServices(servicesRow, snapshot))
                .addOnFailureListener(error -> {
                    servicesRow.removeAllViews();
                    servicesRow.addView(infoCard("No se pudieron cargar los servicios.", ""));
                });

        // Popular cuts section
        View cutsHeader = homeSectionHeader("Cortes destacados", () -> showSection(NAV_GALLERY));
        body.addView(cutsHeader);
        LinearLayout popularHost = horizontalRow(body);
        loadPopularCuts(popularHost);

        // Barbers section
        body.addView(homeSectionHeader("Nuestros Barberos", null));
        LinearLayout barbersRow = row();
        body.addView(barbersRow, matchWrap());
        loadBarbers(barbersRow);
    }

    private LinearLayout homeQuickCard(String title, String subtitle, int iconRes) {
        LinearLayout card = column();
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setBackgroundResource(R.drawable.bg_card);
        LinearLayout.LayoutParams cardParams = matchWrap();
        cardParams.setMargins(0, 0, 0, 0);
        card.setLayoutParams(cardParams);

        LinearLayout row = row();
        row.setGravity(Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter(color(R.color.gold));
        row.addView(icon, new LinearLayout.LayoutParams(dp(20), dp(20)));

        LinearLayout textCol = column();
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textParams.setMargins(dp(10), 0, 0, 0);
        row.addView(textCol, textParams);

        TextView titleView = text(title, 13, R.color.text_primary, true);
        textCol.addView(titleView);
        TextView subtitleView = text(subtitle, 11, R.color.gold, false);
        textCol.addView(subtitleView);

        card.addView(row, matchWrap());
        return card;
    }

    private FrameLayout homeHero() {
        FrameLayout hero = new FrameLayout(this);
        hero.setBackgroundResource(R.drawable.bg_card_accent);
        hero.setPadding(0, 0, 0, 0);
        hero.setMinimumHeight(dp(180));

        ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setAlpha(0.45f);
        image.setBackgroundColor(color(R.color.card));
        hero.addView(image, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(180)));
        db.collection("cortes")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(1)
                .get()
                .addOnSuccessListener(snapshot -> {
                    if (!snapshot.isEmpty()) {
                        imageLoader.load(value(snapshot.getDocuments().get(0).getString("imagenUrl")), image);
                    }
                });

        LinearLayout copy = column();
        copy.setPadding(dp(16), dp(16), dp(16), dp(16));
        FrameLayout.LayoutParams copyParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        copyParams.gravity = Gravity.BOTTOM;
        hero.addView(copy, copyParams);
        copy.addView(text("AGENDA", 10, R.color.gold, true));
        copy.addView(text("Reserva tu próxima cita", 20, R.color.text_primary, true));

        TextView reserve = button("Reservar", false);
        reserve.setTextSize(10);
        reserve.setOnClickListener(v -> showSection(NAV_APPOINTMENTS));
        FrameLayout.LayoutParams reserveParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        reserveParams.gravity = Gravity.TOP | Gravity.END;
        reserveParams.setMargins(0, dp(16), dp(16), 0);
        hero.addView(reserve, reserveParams);
        return hero;
    }

    private View homeSectionHeader(String title, @Nullable Runnable action) {
        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams params = matchWrap();
        params.setMargins(0, dp(10), 0, dp(12));
        header.setLayoutParams(params);
        header.addView(text(title, 18, R.color.text_primary, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (action != null) {
            TextView seeAll = text("Ver todo", 12, R.color.gold, true);
            seeAll.setGravity(Gravity.CENTER_VERTICAL);
            seeAll.setCompoundDrawablesWithIntrinsicBounds(0, 0, R.drawable.ic_chevron_right, 0);
            seeAll.setCompoundDrawablePadding(dp(4));
            seeAll.setOnClickListener(v -> action.run());
            header.addView(seeAll);
        }
        return header;
    }

    private LinearLayout horizontalRow(LinearLayout parent) {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout row = row();
        scroll.addView(row);
        LinearLayout.LayoutParams params = matchWrap();
        params.setMargins(0, 0, 0, dp(18));
        parent.addView(scroll, params);
        return row;
    }

    private void loadNextAppointment(TextView target) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            target.setText("No hay citas registradas.");
            return;
        }
        db.collection("citas")
                .whereEqualTo("clienteId", user.getUid())
                .limit(10)
                .get()
                .addOnSuccessListener(snapshot -> {
                    for (DocumentSnapshot doc : snapshot.getDocuments()) {
                        if ("pendiente".equals(safe(doc.getString("estado"))) || "confirmada".equals(safe(doc.getString("estado")))) {
                            target.setText(safe(doc.getString("fecha")) + "  " + safe(doc.getString("hora")));
                            return;
                        }
                    }
                    target.setText("No hay citas registradas.");
                })
                .addOnFailureListener(error -> target.setText("No hay citas registradas."));
    }

    private void renderHorizontalServices(LinearLayout row, QuerySnapshot snapshot) {
        row.removeAllViews();
        int rendered = 0;
        for (QueryDocumentSnapshot doc : snapshot) {
            Service service = Service.from(doc);
            if (!service.activo) {
                continue;
            }
            LinearLayout card = infoCard(service.nombre, formatPrice(service.precio));
            if (!service.imagen.isEmpty()) {
                card.addView(remoteImage(service.imagen, dp(94)), 0);
            }
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(178), ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMargins(0, 0, dp(12), 0);
            row.addView(card, params);
            rendered++;
        }
        if (rendered == 0) {
            row.addView(infoCard("No hay servicios registrados.", ""));
        }
    }

    private void loadBarbers(LinearLayout row) {
        row.removeAllViews();
        db.collection("barberos")
                .whereEqualTo("activo", true)
                .limit(3)
                .get()
                .addOnSuccessListener(snapshot -> {
                    row.removeAllViews();
                    if (snapshot.isEmpty()) {
                        row.addView(infoCard("No hay barberos registrados.", ""), matchWrap());
                        return;
                    }
                    for (QueryDocumentSnapshot doc : snapshot) {
                        LinearLayout item = barberCard(Barber.from(doc));
                        row.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    }
                })
                .addOnFailureListener(error -> row.addView(infoCard("No se pudieron cargar los barberos.", ""), matchWrap()));
    }

    private LinearLayout barberCard(Barber barber) {
        LinearLayout item = column();
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        item.setPadding(dp(6), dp(8), dp(6), dp(8));
        ImageView avatar = new ImageView(this);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatar.setBackgroundResource(R.drawable.bg_avatar_border);
        imageLoader.load(barber.foto, avatar);
        item.addView(avatar, new LinearLayout.LayoutParams(dp(64), dp(64)));
        item.addView(text(barber.nombre, 12, R.color.text_primary, true));
        if (!barber.especialidad.isEmpty()) {
            item.addView(text(barber.especialidad, 10, R.color.gold, false));
        }
        return item;
    }

    private void addStatCards(LinearLayout stats) {
        addCountStat(stats, "Servicios registrados", "servicios");
        addCountStat(stats, "Fotos registradas", "cortes");
        addCountStat(stats, "Clientes registrados", "usuarios");
        addCountStat(stats, "Citas registradas", "citas");
    }

    private void addCountStat(LinearLayout stats, String label, String collection) {
        LinearLayout card = infoCard(label, "...");
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        params.setMargins(dp(4), 0, dp(4), 0);
        stats.addView(card, params);
        TextView value = (TextView) card.getChildAt(1);
        db.collection(collection).count().get(AggregateSource.SERVER)
                .addOnSuccessListener(count -> value.setText(String.valueOf(count.getCount())))
                .addOnFailureListener(error -> value.setText("0"));
    }

    private void loadPopularCuts(LinearLayout host) {
        host.removeAllViews();
        host.addView(progress());
        db.collection("cortes")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(100)
                .get()
                .addOnSuccessListener(snapshot -> {
                    Map<String, Integer> perCategory = new HashMap<>();
                    List<Cut> cuts = new ArrayList<>();
                    Set<String> allowed = new HashSet<>();
                    for (String category : CUT_CATEGORIES) {
                        allowed.add(category);
                    }
                    for (QueryDocumentSnapshot doc : snapshot) {
                        Cut cut = Cut.from(doc);
                        if (!allowed.contains(cut.categoria)) {
                            continue;
                        }
                        int count = perCategory.containsKey(cut.categoria) ? perCategory.get(cut.categoria) : 0;
                        if (count < 2) {
                            cuts.add(cut);
                            perCategory.put(cut.categoria, count + 1);
                        }
                    }
                    renderPopularCuts(host, cuts);
                })
                .addOnFailureListener(error -> renderPopularCuts(host, new ArrayList<>()));
    }

    private void showServices() {
        ScrollView scroll = baseScrollView();
        LinearLayout root = baseContentLayout();
        scroll.addView(root);
        contentHost.addView(scroll);

        root.addView(text("Servicios", 26, R.color.text_primary, true));
        root.addView(text("Todos los servicios activos se cargan desde Firestore.", 13, R.color.text_secondary, false));

        LinearLayout servicesHost = column();
        LinearLayout.LayoutParams params = matchWrap();
        params.setMargins(0, dp(14), 0, 0);
        root.addView(servicesHost, params);
        addScreenListener(db.collection("servicios")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .addSnapshotListener((snapshot, error) -> renderServiceList(servicesHost, snapshot, true, error)));
    }

    private void renderServiceList(LinearLayout host, @Nullable QuerySnapshot snapshot, boolean emptyMessage, @Nullable Exception error) {
        host.removeAllViews();
        if (error != null) {
            host.addView(infoCard("No se pudieron cargar los servicios.", ""));
            return;
        }
        if (snapshot == null || snapshot.isEmpty()) {
            if (emptyMessage) {
                host.addView(infoCard("No hay servicios registrados.", ""));
            }
            return;
        }
        int rendered = 0;
        for (QueryDocumentSnapshot doc : snapshot) {
            Service service = Service.from(doc);
            if (!service.activo) {
                continue;
            }
            LinearLayout card = infoCard(service.nombre, formatPrice(service.precio));
            if (!service.descripcion.isEmpty()) {
                card.addView(text(service.descripcion, 12, R.color.text_secondary, false));
            }
            if (!service.imagen.isEmpty()) {
                ImageView image = remoteImage(service.imagen, dp(140));
                card.addView(image, 0);
            }
            host.addView(card);
            rendered++;
        }
        if (rendered == 0 && emptyMessage) {
            host.addView(infoCard("No hay servicios registrados.", ""));
        }
    }

    private void showGallery() {
        LinearLayout root = baseContentLayout();
        root.setPadding(dp(12), dp(20), dp(12), 0);
        contentHost.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        root.addView(text("Galería", 26, R.color.text_primary, true));
        Spinner filter = spinnerWithAllCategories();
        LinearLayout.LayoutParams filterParams = matchWrap();
        filterParams.setMargins(0, dp(12), 0, dp(12));
        root.addView(filter, filterParams);

        RecyclerView recycler = new RecyclerView(this);
        recycler.setLayoutManager(new GridLayoutManager(this, 2));
        CutAdapter adapter = new CutAdapter();
        recycler.setAdapter(adapter);
        root.addView(recycler, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        GalleryPager pager = new GalleryPager(adapter);
        filter.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String category = position == 0 ? null : CUT_CATEGORIES[position - 1];
                pager.reset(category);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        recycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                GridLayoutManager manager = (GridLayoutManager) recyclerView.getLayoutManager();
                if (manager != null && manager.findLastVisibleItemPosition() >= adapter.getItemCount() - 4) {
                    pager.loadMore();
                }
            }
        });
    }

    private void renderCutGrid(LinearLayout host, List<Cut> cuts) {
        host.removeAllViews();
        if (cuts.isEmpty()) {
            host.addView(infoCard("No hay cortes registrados.", ""));
            return;
        }
        LinearLayout row = null;
        for (int i = 0; i < cuts.size(); i++) {
            if (i % 2 == 0) {
                row = row();
                host.addView(row);
            }
            row.addView(cutCard(cuts.get(i)), new LinearLayout.LayoutParams(0, dp(170), 1f));
        }
    }

    private void renderPopularCuts(LinearLayout host, List<Cut> cuts) {
        host.removeAllViews();
        if (cuts.isEmpty()) {
            host.addView(infoCard("No hay cortes registrados.", ""));
            return;
        }
        for (Cut cut : cuts) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(150), dp(170));
            params.setMargins(0, 0, dp(12), 0);
            host.addView(cutCard(cut), params);
        }
    }

    private View cutCard(Cut cut) {
        FrameLayout card = new FrameLayout(this);
        card.setPadding(dp(4), dp(4), dp(4), dp(4));
        ImageView image = remoteImage(cut.imagenUrl, ViewGroup.LayoutParams.MATCH_PARENT);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(image, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TextView badge = text(categoryLabel(cut.categoria), 12, R.color.text_on_gold, true);
        badge.setPadding(dp(12), dp(6), dp(12), dp(6));
        badge.setBackgroundResource(R.drawable.bg_button_gold);
        FrameLayout.LayoutParams badgeParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        badgeParams.leftMargin = dp(12);
        badgeParams.topMargin = dp(12);
        card.addView(badge, badgeParams);
        card.setOnClickListener(v -> imageLightbox.show(cut.imagenUrl, categoryLabel(cut.categoria)));
        return card;
    }

    private void showAppointments() {
        ScrollView scroll = baseScrollView();
        LinearLayout root = baseContentLayout();
        scroll.addView(root);
        contentHost.addView(scroll);

        root.addView(text("Citas", 26, R.color.text_primary, true));
        TextView create = button("Crear cita", false);
        LinearLayout.LayoutParams createParams = matchWrap();
        createParams.setMargins(0, dp(12), 0, dp(12));
        root.addView(create, createParams);
        create.setOnClickListener(v -> openAppointmentDialog());

        LinearLayout appointmentsHost = column();
        root.addView(appointmentsHost);
        Query query = db.collection("citas").orderBy("createdAt", Query.Direction.DESCENDING);
        FirebaseUser user = auth.getCurrentUser();
        if (!currentUserIsAdmin && user != null) {
            query = db.collection("citas")
                    .whereEqualTo("clienteId", user.getUid());
        }
        addScreenListener(query.addSnapshotListener((snapshot, error) -> renderAppointments(appointmentsHost, snapshot, error)));
    }

    private void renderAppointments(LinearLayout host, @Nullable QuerySnapshot snapshot, @Nullable Exception error) {
        host.removeAllViews();
        if (error != null) {
            host.addView(infoCard("No se pudieron cargar las citas.", ""));
            return;
        }
        if (snapshot == null || snapshot.isEmpty()) {
            host.addView(infoCard("No hay citas registradas.", ""));
            return;
        }
        for (QueryDocumentSnapshot doc : snapshot) {
            String title = safe(doc.getString("servicioNombre"));
            String subtitle = safe(doc.getString("fecha")) + "  " + safe(doc.getString("hora")) + "  " + safe(doc.getString("estado"));
            LinearLayout card = infoCard(title.isEmpty() ? "Cita" : title, subtitle);
            if (currentUserIsAdmin) {
                card.addView(text(safe(doc.getString("clienteNombre")), 12, R.color.text_secondary, false));
                card.setOnClickListener(v -> openAppointmentStatusDialog(doc.getId(), safe(doc.getString("estado"))));
            }
            host.addView(card);
        }
    }

    private void openAppointmentDialog() {
        db.collection("servicios")
                .orderBy("nombre")
                .get()
                .addOnSuccessListener(snapshot -> {
                    List<Service> services = new ArrayList<>();
                    for (QueryDocumentSnapshot doc : snapshot) {
                        Service service = Service.from(doc);
                        if (service.activo) {
                            services.add(service);
                        }
                    }
                    if (services.isEmpty()) {
                        toast("No hay servicios registrados.");
                        return;
                    }
                    showAppointmentForm(services);
                })
                .addOnFailureListener(error -> toast("No se pudieron cargar los servicios."));
    }

    private void showAppointmentForm(List<Service> services) {
        LinearLayout form = dialogForm();
        Spinner serviceSpinner = new Spinner(this);
        List<String> names = new ArrayList<>();
        for (Service service : services) {
            names.add(service.nombre);
        }
        serviceSpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names));
        form.addView(label("Servicio"));
        form.addView(serviceSpinner);
        EditText date = edit("Fecha", false);
        EditText time = edit("Hora", false);
        EditText notes = edit("Notas", false);
        form.addView(date);
        form.addView(time);
        form.addView(notes);

        new AlertDialog.Builder(this)
                .setTitle("Crear cita")
                .setView(form)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Guardar", (dialog, which) -> {
                    FirebaseUser user = auth.getCurrentUser();
                    if (user == null) {
                        return;
                    }
                    Service service = services.get(serviceSpinner.getSelectedItemPosition());
                    Map<String, Object> data = new HashMap<>();
                    DocumentReference ref = db.collection("citas").document();
                    data.put("id", ref.getId());
                    data.put("clienteId", user.getUid());
                    data.put("clienteNombre", user.getDisplayName() == null ? "" : user.getDisplayName());
                    data.put("servicioId", service.id);
                    data.put("servicioNombre", service.nombre);
                    data.put("fecha", date.getText().toString().trim());
                    data.put("hora", time.getText().toString().trim());
                    data.put("estado", "pendiente");
                    data.put("notas", notes.getText().toString().trim());
                    data.put("createdAt", Timestamp.now());
                    ref.set(data).addOnFailureListener(error -> toast("No se pudo guardar la cita."));
                })
                .show();
    }

    private void openAppointmentStatusDialog(String id, String currentState) {
        new AlertDialog.Builder(this)
                .setTitle("Estado de cita")
                .setSingleChoiceItems(APPOINTMENT_STATES, indexOf(APPOINTMENT_STATES, currentState), (dialog, which) -> {
                    db.collection("citas").document(id).update("estado", APPOINTMENT_STATES[which]);
                    dialog.dismiss();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void showAccount() {
        ScrollView scroll = baseScrollView();
        LinearLayout root = baseContentLayout();
        scroll.addView(root);
        contentHost.addView(scroll);

        FirebaseUser user = auth.getCurrentUser();
        root.addView(text("Cuenta", 26, R.color.text_primary, true));
        if (user != null) {
            root.addView(infoCard(user.getDisplayName() == null ? "" : user.getDisplayName(), user.getEmail() == null ? "" : user.getEmail()));
            root.addView(infoCard("Rol", currentUserIsAdmin ? ROLE_ADMIN : ROLE_CLIENT));
        }
        if (currentUserIsAdmin) {
            root.addView(sectionTitle("Accesos administrativos"));
            TextView uploadCut = button("Subir Corte", false);
            TextView createService = button("Crear Servicio", false);
            TextView createBarber = button("Crear Barbero", false);
            TextView adminGallery = button("Administrar Galeria", false);
            TextView adminServices = button("Administrar Servicios", false);
            TextView adminBarbers = button("Administrar Barberos", false);
            root.addView(uploadCut, spacedButtonParams());
            root.addView(createService, spacedButtonParams());
            root.addView(createBarber, spacedButtonParams());
            root.addView(adminGallery, spacedButtonParams());
            root.addView(adminServices, spacedButtonParams());
            root.addView(adminBarbers, spacedButtonParams());
            uploadCut.setOnClickListener(v -> openCutCategoryDialog());
            createService.setOnClickListener(v -> openServiceDialog(null));
            createBarber.setOnClickListener(v -> openBarberDialog(null));
            adminGallery.setOnClickListener(v -> showSection(NAV_ADMIN));
            adminServices.setOnClickListener(v -> showSection(NAV_ADMIN));
            adminBarbers.setOnClickListener(v -> showSection(NAV_ADMIN));
        }
        TextView logout = button("Cerrar Sesión", true);
        LinearLayout.LayoutParams params = matchWrap();
        params.setMargins(0, dp(18), 0, 0);
        root.addView(logout, params);
        logout.setOnClickListener(v -> {
            googleSignInClient.signOut();
            auth.signOut();
        });
    }

    // ── QR Scanner ──────────────────────────────────────

    /** Request camera permission and launch the scanner using the pre-registered launcher. */
    private void launchQRScanner() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
        } else {
            ScanOptions options = new ScanOptions();
            options.setDesiredBarcodeFormats(ScanOptions.QR_CODE);
            options.setPrompt("Escanea el código QR del cliente");
            options.setBeepEnabled(false);
            options.setOrientationLocked(true);
            qrScanLauncher.launch(options);
        }
    }

    /** Process the QR scan result — validate token and register visit. */
    private void processScanResult(String scanData) {
        try {
            JSONObject json = new JSONObject(scanData);
            String uid = json.optString("uid", "");
            String nombre = json.optString("nombre", "");
            String fecha = json.optString("fecha", "");
            String hora = json.optString("hora", "");
            String token = json.optString("token", "");
            long expiracion = json.optLong("expiracion", 0);

            // Validate expiration
            if (System.currentTimeMillis() > expiracion) {
                toast("❌ El código QR ha expirado.");
                return;
            }

            // Check if token already used
            String finalToken = token;
            db.collection("visits")
                    .whereEqualTo("tokenQR", token)
                    .limit(1)
                    .get()
                    .addOnSuccessListener(tokenSnapshot -> {
                        if (!tokenSnapshot.isEmpty()) {
                            toast("❌ Este código QR ya fue utilizado.");
                            return;
                        }
                        // Check if already visited today
                        db.collection("visits")
                                .whereEqualTo("uid", uid)
                                .whereEqualTo("fecha", fecha)
                                .limit(1)
                                .get()
                                .addOnSuccessListener(visitSnapshot -> {
                                    if (!visitSnapshot.isEmpty()) {
                                        toast("❌ El cliente ya registró visita hoy.");
                                        return;
                                    }
                                    // Register visit
                                    String today = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
                                            .format(new java.util.Date());
                                    String now = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                                            .format(new java.util.Date());

                                    Map<String, Object> visitData = new HashMap<>();
                                    visitData.put("uid", uid);
                                    visitData.put("nombre", nombre);
                                    visitData.put("fecha", today);
                                    visitData.put("hora", now);
                                    visitData.put("puntosOtorgados", 10);
                                    visitData.put("tokenQR", finalToken);
                                    visitData.put("adminQueValido", auth.getCurrentUser() != null ? auth.getCurrentUser().getUid() : "");
                                    visitData.put("createdAt", com.google.firebase.Timestamp.now());

                                    db.collection("visits").add(visitData)
                                            .addOnSuccessListener(ref -> {
                                                // Add points to user
                                                db.collection("usuarios").document(uid).get()
                                                        .addOnSuccessListener(userSnap -> {
                                                            Long pts = userSnap.getLong("puntos");
                                                            int newPts = (pts != null ? pts.intValue() : 0) + 10;
                                                            Long visitasTotales = userSnap.getLong("visitasTotales");
                                                            int newVisitas = (visitasTotales != null ? visitasTotales.intValue() : 0) + 1;
                                                            Long visitasMes = userSnap.getLong("visitasDelMes");
                                                            int newVisitasMes = (visitasMes != null ? visitasMes.intValue() : 0) + 1;

                                                            Map<String, Object> userUpdates = new HashMap<>();
                                                            userUpdates.put("puntos", newPts);
                                                            userUpdates.put("visitasTotales", newVisitas);
                                                            userUpdates.put("visitasDelMes", newVisitasMes);
                                                            db.collection("usuarios").document(uid).update(userUpdates);

                                                            // Save points history
                                                            Map<String, Object> history = new HashMap<>();
                                                            history.put("uid", uid);
                                                            history.put("puntos", 10);
                                                            history.put("motivo", "visita");
                                                            history.put("fecha", today);
                                                            db.collection("points_history").add(history);

                                                            toast("✅ Visita confirmada. +10 puntos para " + nombre);
                                                        });
                                            });
                                });
                    });
        } catch (Exception e) {
            toast("❌ Error al procesar el código QR.");
        }
    }

    // ── QR Scanner launchers (field) ────────────────────

    private ActivityResultLauncher<ScanOptions> qrScanLauncher;
    private ActivityResultLauncher<String> cameraPermissionLauncher;
    private final java.util.List<Uri> pendingImages = new java.util.ArrayList<>();
    private AdminCutsScreen currentCutsScreen;

    private void showGame() {
        GameViewModel vm = new GameViewModel();
        GameScreen gameScreen = new GameScreen(this, vm, imageLoader);
        GameAdminScreen adminScreen = new GameAdminScreen(this, imageLoader);
        gameScreen.setOnMenuClickListener(index -> {
            switch (index) {
                case 1: // Mis Puntos
                    contentHost.removeAllViews();
                    contentHost.addView(gameScreen.buildMyPoints());
                    break;
                case 2: // Ranking
                    contentHost.removeAllViews();
                    contentHost.addView(adminScreen.buildRanking());
                    break;
                case 4: // Visité la Barbería
                    contentHost.removeAllViews();
                    contentHost.addView(adminScreen.buildVisitQR());
                    break;
                case 0: // Ruleta de la Suerte
                    contentHost.removeAllViews();
                    contentHost.addView(gameScreen.buildRoulette());
                    break;
                case 3: // Premios Disponibles
                    contentHost.removeAllViews();
                    contentHost.addView(gameScreen.buildRewardsCatalog());
                    break;
            }
        });
        gameScreen.setOnBackListener(() -> showSection(NAV_GAME));
        adminScreen.setOnBackListener(() -> showSection(NAV_GAME));
        contentHost.addView(gameScreen.buildMainMenu());
    }

    private void showAdmin() {
        if (!requireAdmin()) {
            showSection(NAV_HOME);
            return;
        }
        ScrollView scroll = baseScrollView();
        LinearLayout root = baseContentLayout();
        scroll.addView(root);
        contentHost.addView(scroll);

        root.addView(text("Administración", 26, R.color.text_primary, true));
        root.addView(text("Panel Administrativo — Accesos directos", 14, R.color.gold, true));

        // Dashboard grid of access buttons
        addDashboardButton(root, "🧑 Gestión de Barberos", () -> {
            AdminBarbersScreen barbersScreen = new AdminBarbersScreen(this, imageLoader);
            barbersScreen.setOnBackListener(() -> showSection(NAV_ADMIN));
            contentHost.removeAllViews();
            contentHost.addView(barbersScreen.build());
        });
        addDashboardButton(root, "💈 Gestión de Servicios", () -> {
            AdminServicesScreen servicesScreen = new AdminServicesScreen(this, imageLoader);
            servicesScreen.setOnBackListener(() -> showSection(NAV_ADMIN));
            contentHost.removeAllViews();
            contentHost.addView(servicesScreen.build());
        });
        addDashboardButton(root, "✂️ Gestión de Cortes", () -> {
            currentCutsScreen = new AdminCutsScreen(this, imageLoader);
            currentCutsScreen.setOnBackListener(() -> showSection(NAV_ADMIN));
            currentCutsScreen.setOnPickImagesListener(() -> {
                this.pendingImages.clear();
                this.multiImageLauncher.launch("image/*");
            });
            contentHost.removeAllViews();
            contentHost.addView(currentCutsScreen.build());
        });
        addDashboardButton(root, "🏆 GAME - Fidelización", () -> {
            GameAdminPanel panel = new GameAdminPanel(this);
            panel.setOnScanRequestListener(() -> launchQRScanner());
            contentHost.removeAllViews();
            contentHost.addView(panel.buildAdminConfig());
        });
        addDashboardButton(root, "👥 Clientes", () -> {
            // Quick client list
            ScrollView clientScroll = baseScrollView();
            LinearLayout clientRoot = baseContentLayout();
            clientScroll.addView(clientRoot);
            clientRoot.addView(text("Clientes", 22, R.color.text_primary, true));
            LinearLayout clientsHost = column();
            clientRoot.addView(clientsHost);
            db.collection("usuarios").orderBy("nombre").get()
                    .addOnSuccessListener(snapshot -> {
                        for (QueryDocumentSnapshot doc : snapshot) {
                            String role = safe(doc.getString("rol"));
                            String name = safe(doc.getString("nombre"));
                            String email = safe(doc.getString("email"));
                            clientsHost.addView(infoCard(name.isEmpty() ? "Cliente" : name, email + " | " + role));
                        }
                    });
            contentHost.removeAllViews();
            contentHost.addView(clientScroll);
        });
        addDashboardButton(root, "⚙️ Configuración General", () -> {
            String status = !isCloudinaryUploadConfigured()
                    ? "Cloudinary no configurado"
                    : "Cloudinary configurado";
            toast(status + " | Roles: usuarios/{uid}.rol");
        });
    }

    private void addDashboardButton(LinearLayout root, String label, Runnable onClick) {
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextSize(15);
        btn.setTextColor(color(R.color.text_on_gold));
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(20), dp(16), dp(20), dp(16));
        btn.setBackgroundResource(R.drawable.bg_button_gold);
        btn.setClickable(true);
        btn.setFocusable(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, 0, 0, dp(10));
        btn.setLayoutParams(params);
        btn.setOnClickListener(v -> onClick.run());
        root.addView(btn);
    }

    private void addAdminStat(LinearLayout row, String label, String collection) {
        addCountStat(row, label, collection);
    }

    private void renderAdminServices(LinearLayout host, @Nullable QuerySnapshot snapshot, @Nullable Exception error) {
        host.removeAllViews();
        if (error != null) {
            host.addView(infoCard("No se pudieron cargar los servicios.", ""));
            return;
        }
        if (snapshot == null || snapshot.isEmpty()) {
            host.addView(infoCard("No hay servicios registrados.", ""));
            return;
        }
        for (QueryDocumentSnapshot doc : snapshot) {
            Service service = Service.from(doc);
            LinearLayout card = infoCard(service.nombre, formatPrice(service.precio) + "  " + (service.activo ? "Activo" : "Inactivo"));
            if (!service.imagen.isEmpty()) {
                card.addView(remoteImage(service.imagen, dp(120)), 0);
            }
            LinearLayout actions = row();
            TextView edit = smallButton("Editar");
            TextView toggle = smallButton(service.activo ? "Desactivar" : "Activar");
            TextView delete = smallButton("Eliminar");
            actions.addView(edit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            actions.addView(toggle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            actions.addView(delete, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            card.addView(actions);
            edit.setOnClickListener(v -> openServiceDialog(service));
            toggle.setOnClickListener(v -> {
                if (requireAdmin()) {
                    db.collection("servicios").document(service.id).update("activo", !service.activo, "updatedAt", Timestamp.now());
                }
            });
            delete.setOnClickListener(v -> confirmDeleteService(service));
            host.addView(card);
        }
    }

    private void renderAdminCuts(LinearLayout host, @Nullable QuerySnapshot snapshot, @Nullable Exception error) {
        host.removeAllViews();
        if (error != null) {
            host.addView(infoCard("No se pudieron cargar los cortes.", ""));
            return;
        }
        if (snapshot == null || snapshot.isEmpty()) {
            host.addView(infoCard("No hay cortes registrados.", ""));
            return;
        }
        for (QueryDocumentSnapshot doc : snapshot) {
            Cut cut = Cut.from(doc);
            Boolean featured = doc.getBoolean("destacado");
            LinearLayout card = infoCard(categoryLabel(cut.categoria), Boolean.TRUE.equals(featured) ? "Destacado" : "Galeria");
            card.addView(remoteImage(cut.imagenUrl, dp(130)), 0);
            LinearLayout actions = row();
            TextView toggleFeatured = smallButton(Boolean.TRUE.equals(featured) ? "Quitar destacado" : "Destacar");
            TextView delete = smallButton("Eliminar");
            actions.addView(toggleFeatured, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            actions.addView(delete, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            card.addView(actions);
            toggleFeatured.setOnClickListener(v -> {
                if (requireAdmin()) {
                    db.collection("cortes").document(cut.id).update("destacado", !Boolean.TRUE.equals(featured), "updatedAt", Timestamp.now());
                }
            });
            delete.setOnClickListener(v -> confirmDeleteCut(cut));
            host.addView(card);
        }
    }

    private void renderAdminBarbers(LinearLayout host, @Nullable QuerySnapshot snapshot, @Nullable Exception error) {
        host.removeAllViews();
        if (error != null) {
            host.addView(infoCard("No se pudieron cargar los barberos.", ""));
            return;
        }
        if (snapshot == null || snapshot.isEmpty()) {
            host.addView(infoCard("No hay barberos registrados.", ""));
            return;
        }
        for (QueryDocumentSnapshot doc : snapshot) {
            Barber barber = Barber.from(doc);
            LinearLayout card = infoCard(barber.nombre, barber.especialidad + "  " + (barber.activo ? "Activo" : "Inactivo"));
            if (!barber.foto.isEmpty()) {
                card.addView(remoteImage(barber.foto, dp(130)), 0);
            }
            if (!barber.descripcion.isEmpty()) {
                card.addView(text(barber.descripcion, 12, R.color.text_secondary, false));
            }
            if (!barber.experiencia.isEmpty()) {
                card.addView(text(barber.experiencia, 12, R.color.gold, false));
            }
            LinearLayout actions = row();
            TextView edit = smallButton("Editar");
            TextView toggle = smallButton(barber.activo ? "Desactivar" : "Activar");
            TextView delete = smallButton("Eliminar");
            actions.addView(edit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            actions.addView(toggle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            actions.addView(delete, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            card.addView(actions);
            edit.setOnClickListener(v -> openBarberDialog(barber));
            toggle.setOnClickListener(v -> {
                if (requireAdmin()) {
                    db.collection("barberos").document(barber.id).update("activo", !barber.activo, "updatedAt", Timestamp.now());
                }
            });
            delete.setOnClickListener(v -> confirmDeleteBarber(barber));
            host.addView(card);
        }
    }

    private void renderAdminClients(LinearLayout host, @Nullable QuerySnapshot snapshot, @Nullable Exception error) {
        host.removeAllViews();
        if (error != null) {
            host.addView(infoCard("No se pudieron cargar los clientes.", ""));
            return;
        }
        if (snapshot == null || snapshot.isEmpty()) {
            host.addView(infoCard("No hay clientes registrados.", ""));
            return;
        }
        for (QueryDocumentSnapshot doc : snapshot) {
            String role = safe(doc.getString("rol"));
            String name = safe(doc.getString("nombre"));
            String email = safe(doc.getString("email"));
            host.addView(infoCard(name.isEmpty() ? "Cliente" : name, email + "  " + role));
        }
    }

    private void openServiceDialog(@Nullable Service service) {
        if (!requireAdmin()) {
            return;
        }
        LinearLayout form = dialogForm();
        EditText name = edit("Nombre", false);
        EditText price = edit("Precio", true);
        EditText description = edit("Descripción", false);
        final Uri[] selectedImage = new Uri[1];
        TextView selectImage = smallButton(service == null ? "Seleccionar imagen" : "Cambiar imagen");
        TextView imageStatus = text(service == null || service.imagen.isEmpty() ? "Sin imagen seleccionada" : "Imagen actual registrada", 12, R.color.text_secondary, false);
        if (service != null) {
            name.setText(service.nombre);
            price.setText(String.valueOf(service.precio));
            description.setText(service.descripcion);
        }
        form.addView(name);
        form.addView(price);
        form.addView(description);
        form.addView(selectImage, spacedButtonParams());
        form.addView(imageStatus);
        selectImage.setOnClickListener(v -> {
            imageSelectionHandler = uri -> {
                selectedImage[0] = uri;
                imageStatus.setText("Imagen seleccionada: " + getFileName(uri));
            };
            imagePickerLauncher.launch("image/*");
        });

        new AlertDialog.Builder(this)
                .setTitle(service == null ? "Crear servicio" : "Editar servicio")
                .setView(form)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Guardar", (dialog, which) -> {
                    String serviceName = name.getText().toString().trim();
                    String priceText = price.getText().toString().trim();
                    if (serviceName.isEmpty() || priceText.isEmpty()) {
                        toast("Nombre y precio son obligatorios.");
                        return;
                    }
                    double parsedPrice;
                    try {
                        parsedPrice = Double.parseDouble(priceText);
                    } catch (NumberFormatException error) {
                        toast("Precio inválido.");
                        return;
                    }
                    saveService(service, serviceName, parsedPrice, description.getText().toString().trim(), selectedImage[0]);
                })
                .show();
    }

    private void saveService(@Nullable Service service, String name, double price, String description, @Nullable Uri imageUri) {
        if (!requireAdmin()) {
            return;
        }
        if (service == null && imageUri == null) {
            toast("La imagen del servicio es obligatoria.");
            return;
        }
        if (imageUri != null && !isCloudinaryUploadConfigured()) {
            toast("Cloudinary no esta configurado.");
            return;
        }
        toast(imageUri == null ? "Guardando servicio..." : "Subiendo imagen...");
        ioExecutor.execute(() -> {
            try {
                CloudinaryUpload upload = imageUri == null ? null : uploadToCloudinary("servicios", imageUri);
                runOnUiThread(() -> saveServiceDocument(service, name, price, description, upload));
            } catch (Exception error) {
                runOnUiThread(() -> toast("Error de Cloudinary: " + safe(error.getMessage())));
            }
        });
    }

    private void saveServiceDocument(@Nullable Service service, String name, double price, String description, @Nullable CloudinaryUpload upload) {
        DocumentReference ref = service == null ? db.collection("servicios").document() : db.collection("servicios").document(service.id);
        Map<String, Object> data = new HashMap<>();
        data.put("id", ref.getId());
        data.put("nombre", name);
        data.put("descripcion", description);
        data.put("precio", price);
        data.put("imagen", upload == null && service != null ? service.imagen : upload == null ? "" : upload.secureUrl);
        data.put("cloudinaryPublicId", upload == null && service != null ? service.cloudinaryPublicId : upload == null ? "" : upload.publicId);
        data.put("activo", service == null || service.activo);
        data.put("updatedAt", Timestamp.now());
        if (service == null) {
            data.put("createdAt", Timestamp.now());
            ref.set(data).addOnFailureListener(error -> toast("No se pudo guardar el servicio."));
        } else {
            ref.update(data).addOnFailureListener(error -> toast("No se pudo actualizar el servicio."));
        }
    }

    private void confirmDeleteService(Service service) {
        if (!requireAdmin()) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Eliminar servicio")
                .setMessage("Esta acción eliminará el servicio de Firestore.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Eliminar", (dialog, which) -> {
                    if (requireAdmin()) {
                        deleteFirestoreThenCloudinary("servicios", service.id, service.cloudinaryPublicId);
                    }
                })
                .show();
    }

    private void openBarberDialog(@Nullable Barber barber) {
        if (!requireAdmin()) {
            return;
        }
        LinearLayout form = dialogForm();
        EditText name = edit("Nombre", false);
        EditText specialty = edit("Especialidad", false);
        EditText description = edit("Descripcion", false);
        EditText experience = edit("Experiencia", false);
        final Uri[] selectedImage = new Uri[1];
        TextView selectImage = smallButton(barber == null ? "Seleccionar foto" : "Cambiar foto");
        TextView imageStatus = text(barber == null || barber.foto.isEmpty() ? "Sin foto seleccionada" : "Foto actual registrada", 12, R.color.text_secondary, false);
        if (barber != null) {
            name.setText(barber.nombre);
            specialty.setText(barber.especialidad);
            description.setText(barber.descripcion);
            experience.setText(barber.experiencia);
        }
        form.addView(name);
        form.addView(specialty);
        form.addView(description);
        form.addView(experience);
        form.addView(selectImage, spacedButtonParams());
        form.addView(imageStatus);
        selectImage.setOnClickListener(v -> {
            imageSelectionHandler = uri -> {
                selectedImage[0] = uri;
                imageStatus.setText("Imagen seleccionada: " + getFileName(uri));
            };
            imagePickerLauncher.launch("image/*");
        });

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(barber == null ? "Crear barbero" : "Editar barbero")
                .setView(form)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Guardar", null)
                .create();
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                    String barberName = name.getText().toString().trim();
                    if (barberName.isEmpty()) {
                        toast("El nombre es obligatorio.");
                        return;
                    }
                    if (barber == null && selectedImage[0] == null) {
                        toast("La foto del barbero es obligatoria.");
                        return;
                    }
                    ProgressBar uploadProgress = progress();
                    uploadProgress.setIndeterminate(true);
                    if (uploadProgress.getParent() == null) {
                        form.addView(uploadProgress, spacedButtonParams());
                    }
                    imageStatus.setText(selectedImage[0] == null ? "Guardando barbero..." : "Subiendo imagen...");
                    selectImage.setEnabled(false);
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                    dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
                    saveBarber(
                            barber,
                            barberName,
                            specialty.getText().toString().trim(),
                            description.getText().toString().trim(),
                            experience.getText().toString().trim(),
                            selectedImage[0],
                            new OperationCallback() {
                                @Override
                                public void onSuccess() {
                                    imageStatus.setText("Imagen subida correctamente.");
                                    toast("Barbero guardado.");
                                    dialog.dismiss();
                                }

                                @Override
                                public void onError(String message) {
                                    form.removeView(uploadProgress);
                                    imageStatus.setText(message);
                                    toast(message);
                                    selectImage.setEnabled(true);
                                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                                    dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);
                                }
                            });
                }));
        dialog.show();
    }

    private void saveBarber(@Nullable Barber barber, String name, String specialty, String description, String experience, @Nullable Uri imageUri, OperationCallback callback) {
        if (!requireAdmin()) {
            callback.onError("No tienes permisos de administrador.");
            return;
        }
        if (barber == null && imageUri == null) {
            callback.onError("La foto del barbero es obligatoria.");
            return;
        }
        if (imageUri != null && !isCloudinaryUploadConfigured()) {
            callback.onError("Cloudinary no esta configurado.");
            return;
        }
        ioExecutor.execute(() -> {
            try {
                CloudinaryUpload upload = imageUri == null ? null : uploadToCloudinary("barberos", imageUri);
                runOnUiThread(() -> saveBarberDocument(barber, name, specialty, description, experience, upload, callback));
            } catch (Exception error) {
                runOnUiThread(() -> callback.onError("Error de Cloudinary: " + safe(error.getMessage())));
            }
        });
    }

    private void saveBarberDocument(@Nullable Barber barber, String name, String specialty, String description, String experience, @Nullable CloudinaryUpload upload, OperationCallback callback) {
        DocumentReference ref = barber == null ? db.collection("barberos").document() : db.collection("barberos").document(barber.id);
        Map<String, Object> data = new HashMap<>();
        data.put("id", ref.getId());
        data.put("nombre", name);
        data.put("especialidad", specialty);
        data.put("descripcion", description);
        data.put("experiencia", experience);
        data.put("foto", upload == null && barber != null ? barber.foto : upload == null ? "" : upload.secureUrl);
        data.put("cloudinaryPublicId", upload == null && barber != null ? barber.cloudinaryPublicId : upload == null ? "" : upload.publicId);
        data.put("activo", barber == null || barber.activo);
        data.put("updatedAt", Timestamp.now());
        if (barber == null) {
            data.put("createdAt", Timestamp.now());
            ref.set(data)
                    .addOnSuccessListener(done -> callback.onSuccess())
                    .addOnFailureListener(error -> callback.onError("No se pudo guardar el barbero."));
        } else {
            ref.update(data)
                    .addOnSuccessListener(done -> callback.onSuccess())
                    .addOnFailureListener(error -> callback.onError("No se pudo actualizar el barbero."));
        }
    }

    private void confirmDeleteCut(Cut cut) {
        if (!requireAdmin()) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Eliminar corte")
                .setMessage("Esta accion eliminara la foto de Firestore y Cloudinary.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Eliminar", (dialog, which) -> {
                    if (requireAdmin()) {
                        deleteFirestoreThenCloudinary("cortes", cut.id, cut.cloudinaryPublicId);
                    }
                })
                .show();
    }

    private void confirmDeleteBarber(Barber barber) {
        if (!requireAdmin()) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Eliminar barbero")
                .setMessage("Esta accion eliminara el barbero y su imagen de Cloudinary.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Eliminar", (dialog, which) -> {
                    if (requireAdmin()) {
                        deleteFirestoreThenCloudinary("barberos", barber.id, barber.cloudinaryPublicId);
                    }
                })
                .show();
    }

    private void openCutCategoryDialog() {
        if (!requireAdmin()) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Seleccionar categoría")
                .setItems(categoryLabels(), (dialog, which) -> {
                    String category = CUT_CATEGORIES[which];
                    imageSelectionHandler = uri -> uploadCutImage(category, uri);
                    imagePickerLauncher.launch("image/*");
                })
                .show();
    }

    private void uploadCutImage(String category, Uri uri) {
        if (!requireAdmin()) {
            return;
        }
        if (!isCloudinaryUploadConfigured()) {
            toast("Cloudinary no está configurado.");
            return;
        }
        toast("Subiendo imagen...");
        ioExecutor.execute(() -> {
            try {
                CloudinaryUpload upload = uploadToCloudinary(category, uri);
                DocumentReference ref = db.collection("cortes").document();
                Map<String, Object> data = new HashMap<>();
                data.put("id", ref.getId());
                data.put("categoria", category);
                data.put("imagenUrl", upload.secureUrl);
                data.put("cloudinaryPublicId", upload.publicId);
                data.put("createdAt", Timestamp.now());
                runOnUiThread(() -> ref.set(data)
                        .addOnSuccessListener(done -> {
                            toast("Imagen subida correctamente.");
                            if (selectedNav == NAV_GALLERY) {
                                showGallery();
                            }
                        })
                        .addOnFailureListener(error -> toast("No se pudo guardar la foto.")));
            } catch (Exception error) {
                runOnUiThread(() -> toast("Error de Cloudinary: " + safe(error.getMessage())));
            }
        });
    }

    private CloudinaryUpload uploadToCloudinary(String category, Uri uri) throws Exception {
        String boundary = "gbs" + System.currentTimeMillis();
        URL url = new URL("https://api.cloudinary.com/v1_1/" + BuildConfig.CLOUDINARY_CLOUD_NAME + "/image/upload");
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(30000);
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        try (OutputStream output = connection.getOutputStream()) {
            String folder = category + "/";
            writeFormField(output, boundary, "folder", folder);
            if (usesUnsignedCloudinaryUpload()) {
                writeFormField(output, boundary, "upload_preset", BuildConfig.CLOUDINARY_UPLOAD_PRESET);
            } else {
                long timestamp = System.currentTimeMillis() / 1000L;
                writeFormField(output, boundary, "timestamp", String.valueOf(timestamp));
                writeFormField(output, boundary, "api_key", BuildConfig.CLOUDINARY_API_KEY);
                writeFormField(output, boundary, "signature", sha1("folder=" + folder + "&timestamp=" + timestamp + BuildConfig.CLOUDINARY_API_SECRET));
            }
            writeFileField(output, boundary, "file", uri);
            output.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        }
        int responseCode = connection.getResponseCode();
        InputStream response = responseCode >= 400 ? connection.getErrorStream() : connection.getInputStream();
        String body = readAll(response);
        if (responseCode >= 400) {
            throw new IllegalStateException(cloudinaryErrorMessage(body));
        }
        JSONObject json = new JSONObject(body);
        String secureUrl = json.optString("secure_url");
        String publicId = json.optString("public_id");
        if (secureUrl.trim().isEmpty() || publicId.trim().isEmpty()) {
            throw new IllegalStateException("Cloudinary no devolvio URL o publicId.");
        }
        return new CloudinaryUpload(secureUrl, publicId);
    }

    private void deleteFirestoreThenCloudinary(String collection, String documentId, String publicId) {
        toast("Eliminando...");
        db.collection(collection).document(documentId).delete()
                .addOnSuccessListener(done -> ioExecutor.execute(() -> {
                    try {
                        deleteFromCloudinary(publicId);
                        runOnUiThread(() -> toast("Registro e imagen eliminados."));
                    } catch (Exception error) {
                        runOnUiThread(() -> toast("No se pudo eliminar la imagen de Cloudinary."));
                    }
                }))
                .addOnFailureListener(error -> toast("No se pudo eliminar el registro."));
    }

    private void deleteFromCloudinary(String publicId) throws Exception {
        if (safe(publicId).trim().isEmpty()) {
            throw new IllegalStateException("cloudinaryPublicId vacio.");
        }
        if (!isCloudinaryDestroyConfigured()) {
            throw new IllegalStateException("Cloudinary destroy no configurado.");
        }
        long timestamp = System.currentTimeMillis() / 1000L;
        String signature = sha1("public_id=" + publicId + "&timestamp=" + timestamp + BuildConfig.CLOUDINARY_API_SECRET);
        String requestBody = "public_id=" + urlEncode(publicId)
                + "&timestamp=" + timestamp
                + "&api_key=" + urlEncode(BuildConfig.CLOUDINARY_API_KEY)
                + "&signature=" + signature;
        URL url = new URL("https://api.cloudinary.com/v1_1/" + BuildConfig.CLOUDINARY_CLOUD_NAME + "/image/destroy");
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(30000);
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        try (OutputStream output = connection.getOutputStream()) {
            output.write(requestBody.getBytes(StandardCharsets.UTF_8));
        }
        int responseCode = connection.getResponseCode();
        String responseBody = readAll(responseCode >= 400 ? connection.getErrorStream() : connection.getInputStream());
        if (responseCode >= 400) {
            throw new IllegalStateException(cloudinaryErrorMessage(responseBody));
        }
        String result = new JSONObject(responseBody).optString("result");
        if (!"ok".equals(result) && !"not found".equals(result)) {
            throw new IllegalStateException("Cloudinary destroy result: " + result);
        }
    }

    private boolean isCloudinaryUploadConfigured() {
        return !BuildConfig.CLOUDINARY_CLOUD_NAME.trim().isEmpty()
                && (usesUnsignedCloudinaryUpload()
                || (!BuildConfig.CLOUDINARY_API_KEY.trim().isEmpty()
                && !BuildConfig.CLOUDINARY_API_SECRET.trim().isEmpty()
                && !BuildConfig.CLOUDINARY_API_SECRET.contains("<")));
    }

    private boolean usesUnsignedCloudinaryUpload() {
        return !BuildConfig.CLOUDINARY_UPLOAD_PRESET.trim().isEmpty();
    }

    private boolean isCloudinaryDestroyConfigured() {
        return !BuildConfig.CLOUDINARY_CLOUD_NAME.trim().isEmpty()
                && !BuildConfig.CLOUDINARY_API_KEY.trim().isEmpty()
                && !BuildConfig.CLOUDINARY_API_SECRET.trim().isEmpty();
    }

    private String cloudinaryErrorMessage(String body) {
        try {
            JSONObject error = new JSONObject(body).optJSONObject("error");
            if (error != null) {
                String message = error.optString("message");
                if (!message.trim().isEmpty()) {
                    return message;
                }
            }
        } catch (Exception ignored) {
        }
        return body == null || body.trim().isEmpty() ? "Error al subir la imagen." : body;
    }

    private String sha1(String value) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-1");
        byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
        StringBuilder result = new StringBuilder();
        for (byte item : bytes) {
            result.append(String.format(Locale.US, "%02x", item));
        }
        return result.toString();
    }

    private String urlEncode(String value) throws Exception {
        return URLEncoder.encode(value, StandardCharsets.UTF_8.name());
    }

    private void writeFormField(OutputStream output, String boundary, String name, String value) throws Exception {
        output.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        output.write(("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        output.write((value + "\r\n").getBytes(StandardCharsets.UTF_8));
    }

    private void writeFileField(OutputStream output, String boundary, String name, Uri uri) throws Exception {
        String filename = getFileName(uri);
        output.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        output.write(("Content-Disposition: form-data; name=\"" + name + "\"; filename=\"" + filename + "\"\r\n").getBytes(StandardCharsets.UTF_8));
        output.write("Content-Type: image/jpeg\r\n\r\n".getBytes(StandardCharsets.UTF_8));
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            byte[] buffer = new byte[8192];
            int read;
            while (input != null && (read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
        }
        output.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }

    private String getFileName(Uri uri) {
        try (android.database.Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) {
                    return cursor.getString(index);
                }
            }
        } catch (Exception ignored) {
        }
        return "imagen.jpg";
    }

    private Spinner spinnerWithAllCategories() {
        Spinner spinner = new Spinner(this);
        List<String> labels = new ArrayList<>();
        labels.add("Todas");
        for (String category : CUT_CATEGORIES) {
            labels.add(categoryLabel(category));
        }
        spinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, labels));
        return spinner;
    }

    private String[] categoryLabels() {
        String[] labels = new String[CUT_CATEGORIES.length];
        for (int i = 0; i < CUT_CATEGORIES.length; i++) {
            labels[i] = categoryLabel(CUT_CATEGORIES[i]);
        }
        return labels;
    }

    private String categoryLabel(String category) {
        switch (category) {
            case "hombre":
                return "Hombre";
            case "mujer":
                return "Mujer";
            case "ninos":
                return "Niños";
            case "rayas":
                return "Rayas";
            case "antes_despues":
                return "Antes y después";
            default:
                return category;
        }
    }

    private LinearLayout baseContentLayout() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(28), dp(20), dp(28));
        root.setBackgroundColor(color(R.color.background));
        return root;
    }

    private ScrollView baseScrollView() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(color(R.color.background));
        return scroll;
    }

    private LinearLayout infoCard(String title, String subtitle) {
        LinearLayout card = column();
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackgroundResource(R.drawable.bg_card);
        LinearLayout.LayoutParams params = matchWrap();
        params.setMargins(0, dp(10), 0, 0);
        card.setLayoutParams(params);
        if (!title.isEmpty()) {
            card.addView(text(title, 15, R.color.text_primary, true));
        }
        if (!subtitle.isEmpty()) {
            card.addView(text(subtitle, 13, R.color.text_secondary, false));
        }
        return card;
    }

    private TextView sectionTitle(String value) {
        TextView title = text(value, 18, R.color.text_primary, true);
        LinearLayout.LayoutParams params = matchWrap();
        params.setMargins(0, dp(18), 0, dp(6));
        title.setLayoutParams(params);
        return title;
    }

    private TextView text(String value, int sp, int colorRes, boolean bold) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(sp);
        text.setTextColor(color(colorRes));
        text.setIncludeFontPadding(true);
        if (bold) {
            text.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return text;
    }

    private TextView button(String value, boolean destructive) {
        TextView button = text(value, 14, destructive ? R.color.text_primary : R.color.text_on_gold, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(16), dp(12), dp(16), dp(12));
        button.setBackgroundResource(destructive ? R.drawable.bg_card : R.drawable.bg_button_gold);
        button.setClickable(true);
        button.setFocusable(true);
        return button;
    }

    private TextView smallButton(String value) {
        TextView button = button(value, false);
        button.setTextSize(11);
        button.setPadding(dp(8), dp(8), dp(8), dp(8));
        return button;
    }

    private TextView label(String value) {
        TextView label = text(value, 13, R.color.text_primary, true);
        LinearLayout.LayoutParams params = matchWrap();
        params.setMargins(0, dp(8), 0, dp(4));
        label.setLayoutParams(params);
        return label;
    }

    private EditText edit(String hint, boolean decimal) {
        EditText edit = new EditText(this);
        edit.setHint(hint);
        edit.setHintTextColor(color(R.color.text_secondary));
        edit.setTextColor(color(R.color.text_primary));
        edit.setSingleLine(true);
        edit.setInputType(decimal ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL : InputType.TYPE_CLASS_TEXT);
        return edit;
    }

    private LinearLayout dialogForm() {
        LinearLayout form = column();
        form.setPadding(dp(16), dp(8), dp(16), 0);
        return form;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);
        return row;
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private ProgressBar progress() {
        ProgressBar progress = new ProgressBar(this);
        progress.getIndeterminateDrawable().setTint(color(R.color.gold));
        return progress;
    }

    private ImageView remoteImage(String url, int height) {
        ImageView image = new ImageView(this);
        image.setBackgroundColor(color(R.color.surface));
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (height > 0) {
            image.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height));
        }
        imageLoader.load(url, image);
        return image;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams spacedButtonParams() {
        LinearLayout.LayoutParams params = matchWrap();
        params.setMargins(0, dp(10), 0, 0);
        return params;
    }

    private LinearLayout.LayoutParams sectionBlockParams() {
        LinearLayout.LayoutParams params = matchWrap();
        params.setMargins(0, dp(12), 0, dp(4));
        return params;
    }

    private int color(int res) {
        return ContextCompat.getColor(this, res);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private String formatPrice(double price) {
        return String.format(Locale.US, "$%.2f", price);
    }

    private String safe(@Nullable String value) {
        return value == null ? "" : value;
    }

    private int indexOf(String[] values, String value) {
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(value)) {
                return i;
            }
        }
        return 0;
    }

    private String readAll(InputStream input) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while (input != null && (read = input.read(buffer)) != -1) {
            output.write(buffer, 0, read);
        }
        return output.toString(StandardCharsets.UTF_8.name());
    }

    private boolean requireAdmin() {
        if (currentUserIsAdmin) {
            return true;
        }
        toast("No tienes permisos de administrador.");
        return false;
    }

    private boolean isAdminRole(@Nullable String role) {
        return ROLE_ADMIN.equalsIgnoreCase(safe(role).trim());
    }

    private void addScreenListener(@Nullable ListenerRegistration listener) {
        if (listener != null) {
            screenListeners.add(listener);
        }
    }

    private void clearScreenListener() {
        for (ListenerRegistration listener : screenListeners) {
            listener.remove();
        }
        screenListeners.clear();
    }

    private void detachUserListener() {
        if (userListener != null) {
            userListener.remove();
            userListener = null;
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private static final class Service {
        final String id;
        final String nombre;
        final String descripcion;
        final double precio;
        final String imagen;
        final String cloudinaryPublicId;
        final boolean activo;

        Service(String id, String nombre, String descripcion, double precio, String imagen, String cloudinaryPublicId, boolean activo) {
            this.id = id;
            this.nombre = nombre;
            this.descripcion = descripcion;
            this.precio = precio;
            this.imagen = imagen;
            this.cloudinaryPublicId = cloudinaryPublicId;
            this.activo = activo;
        }

        static Service from(DocumentSnapshot doc) {
            Double price = doc.getDouble("precio");
            Boolean active = doc.getBoolean("activo");
            return new Service(
                    doc.getId(),
                    value(doc.getString("nombre")),
                    value(doc.getString("descripcion")),
                    price == null ? 0 : price,
                    value(doc.getString("imagen")),
                    value(doc.getString("cloudinaryPublicId")),
                    active == null || active
            );
        }
    }

    private static final class Barber {
        final String id;
        final String nombre;
        final String especialidad;
        final String descripcion;
        final String experiencia;
        final String foto;
        final String cloudinaryPublicId;
        final boolean activo;

        Barber(String id, String nombre, String especialidad, String descripcion, String experiencia, String foto, String cloudinaryPublicId, boolean activo) {
            this.id = id;
            this.nombre = nombre;
            this.especialidad = especialidad;
            this.descripcion = descripcion;
            this.experiencia = experiencia;
            this.foto = foto;
            this.cloudinaryPublicId = cloudinaryPublicId;
            this.activo = activo;
        }

        static Barber from(DocumentSnapshot doc) {
            Boolean active = doc.getBoolean("activo");
            return new Barber(
                    doc.getId(),
                    value(doc.getString("nombre")),
                    value(doc.getString("especialidad")),
                    value(doc.getString("descripcion")),
                    value(doc.getString("experiencia")),
                    optimizedCloudinaryUrl(value(doc.getString("foto"))),
                    value(doc.getString("cloudinaryPublicId")),
                    active == null || active
            );
        }
    }

    private static final class Cut {
        final String id;
        final String categoria;
        final String imagenUrl;
        final String cloudinaryPublicId;

        Cut(String id, String categoria, String imagenUrl, String cloudinaryPublicId) {
            this.id = id;
            this.categoria = categoria;
            this.imagenUrl = imagenUrl;
            this.cloudinaryPublicId = cloudinaryPublicId;
        }

        static Cut from(DocumentSnapshot doc) {
            return new Cut(
                    doc.getId(),
                    value(doc.getString("categoria")),
                    optimizedCloudinaryUrl(value(doc.getString("imagenUrl"))),
                    value(doc.getString("cloudinaryPublicId"))
            );
        }
    }

    private static final class CloudinaryUpload {
        final String secureUrl;
        final String publicId;

        CloudinaryUpload(String secureUrl, String publicId) {
            this.secureUrl = secureUrl;
            this.publicId = publicId;
        }
    }

    private final class GalleryPager {
        private final CutAdapter adapter;
        private DocumentSnapshot last;
        private boolean loading;
        private boolean finished;
        private String category;

        GalleryPager(CutAdapter adapter) {
            this.adapter = adapter;
        }

        void reset(@Nullable String category) {
            this.category = category;
            this.last = null;
            this.loading = false;
            this.finished = false;
            adapter.setCuts(new ArrayList<>());
            loadMore();
        }

        void loadMore() {
            if (loading || finished) {
                return;
            }
            loading = true;
            Query query = db.collection("cortes").orderBy("createdAt", Query.Direction.DESCENDING).limit(12);
            if (category != null) {
                query = db.collection("cortes").whereEqualTo("categoria", category).limit(12);
            }
            if (last != null) {
                query = query.startAfter(last);
            }
            query.get()
                    .addOnSuccessListener(snapshot -> {
                        loading = false;
                        if (snapshot.isEmpty()) {
                            finished = true;
                            if (adapter.getItemCount() == 0) {
                                toast("No hay cortes registrados.");
                            }
                            return;
                        }
                        last = snapshot.getDocuments().get(snapshot.size() - 1);
                        List<Cut> next = new ArrayList<>();
                        for (QueryDocumentSnapshot doc : snapshot) {
                            next.add(Cut.from(doc));
                        }
                        adapter.addCuts(next);
                    })
                    .addOnFailureListener(error -> {
                        loading = false;
                        toast("No se pudo cargar la galería.");
                    });
        }
    }

    private final class CutAdapter extends RecyclerView.Adapter<CutAdapter.Holder> {
        private final List<Cut> cuts = new ArrayList<>();

        void setCuts(List<Cut> values) {
            cuts.clear();
            cuts.addAll(values);
            notifyDataSetChanged();
        }

        void addCuts(List<Cut> values) {
            int start = cuts.size();
            cuts.addAll(values);
            notifyItemRangeInserted(start, values.size());
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(cutCard(new Cut("", "", "", "")));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            holder.bind(cuts.get(position));
        }

        @Override
        public int getItemCount() {
            return cuts.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            private final FrameLayout card;
            private final ImageView image;
            private final TextView badge;

            Holder(@NonNull View itemView) {
                super(itemView);
                card = (FrameLayout) itemView;
                image = (ImageView) card.getChildAt(0);
                badge = (TextView) card.getChildAt(1);
                RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(190));
                params.setMargins(dp(4), dp(4), dp(4), dp(4));
                card.setLayoutParams(params);
            }

            void bind(Cut cut) {
                badge.setText(categoryLabel(cut.categoria));
                imageLoader.load(cut.imagenUrl, image);
                card.setOnClickListener(v -> imageLightbox.show(cut.imagenUrl, categoryLabel(cut.categoria)));
            }
        }
    }

    public static String optimizedCloudinaryUrl(String url) {
        if (url.contains("/upload/") && !url.contains("/upload/f_auto")) {
            return url.replace("/upload/", "/upload/f_auto,q_auto,w_900/");
        }
        return url;
    }

    private static String value(@Nullable String value) {
        return value == null ? "" : value;
    }
}
