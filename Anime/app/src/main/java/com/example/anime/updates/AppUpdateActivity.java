package com.example.anime.updates;

import android.app.Application;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModelProvider;
import com.example.anime.R;
import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Private screen: downloads survive rotation, installation always needs user confirmation. */
public final class AppUpdateActivity extends AppCompatActivity {
    public static final String EXTRA_RELEASE = "release";
    private DownloadModel model;
    private Button action;
    private TextView status;
    private ProgressBar progress;
    private boolean installRequested;
    private final ActivityResultLauncher<Intent> installPermission = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (getPackageManager().canRequestPackageInstalls()) requestInstall();
                else status.setText("Para instalar, permite las actualizaciones de Otaku Verso en Ajustes y vuelve a intentarlo.");
            });

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UpdateRelease release;
        try { release = UpdateRelease.fromJson(getIntent().getStringExtra(EXTRA_RELEASE)); }
        catch (RuntimeException invalid) { finish(); return; }
        setContentView(R.layout.activity_app_update);
        ((TextView) findViewById(R.id.updateRelease)).setText("Otaku Verso " + release.version + " · compilación " + release.versionCode);
        ((TextView) findViewById(R.id.updateNotes)).setText(UpdateNotes.render(this, release.releaseNotes));
        action = findViewById(R.id.updateAction);
        status = findViewById(R.id.updateStatus);
        progress = findViewById(R.id.updateProgress);
        findViewById(R.id.updateClose).setOnClickListener(v -> finish());
        model = new ViewModelProvider(this).get(DownloadModel.class);
        model.state.observe(this, this::render);
        action.setOnClickListener(v -> {
            State state = model.state.getValue();
            if (state != null && state.stage == State.ERROR) model.start(release);
            else requestInstall();
        });
        if (!model.started) model.start(release);
    }

    @Override protected void onResume() {
        super.onResume();
        if (model != null && model.state.getValue() != null) render(model.state.getValue());
    }

    private void render(State state) {
        status.setText(state.message);
        boolean busy = state.stage == State.DOWNLOADING || state.stage == State.VERIFYING;
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        progress.setIndeterminate(state.stage == State.VERIFYING);
        progress.setProgress(state.percent);
        action.setVisibility(busy ? View.GONE : View.VISIBLE);
        action.setText(state.stage == State.ERROR ? "Reintentar descarga" : "Instalar actualización");
        if (state.stage == State.INSTALL_READY && installRequested
                && getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) {
            installRequested = false;
            openInstaller(state.apk);
        }
    }

    private void requestInstall() {
        if (!getPackageManager().canRequestPackageInstalls()) {
            status.setText("Android necesita tu permiso para instalar esta actualización.");
            try {
                installPermission.launch(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName())));
            } catch (ActivityNotFoundException unavailable) {
                status.setText("Abre Ajustes de Android y permite instalar aplicaciones desde Otaku Verso.");
            }
            return;
        }
        installRequested = true;
        model.verifyForInstall();
    }

    private void openInstaller(File apk) {
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".updates", apk);
            Intent intent = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(intent);
            status.setText("Confirma la actualización en el instalador de Android. Si cancelas, puedes volver a instalarla.");
        } catch (ActivityNotFoundException | IllegalArgumentException failure) {
            status.setText("No se pudo abrir el instalador de Android. Puedes volver a intentarlo.");
        }
    }

    private static final class State {
        static final int DOWNLOADING = 0, VERIFYING = 1, READY = 2, ERROR = 3, INSTALL_READY = 4;
        final int stage, percent;
        final String message;
        final File apk;
        State(int stage, int percent, String message, File apk) {
            this.stage = stage; this.percent = percent; this.message = message; this.apk = apk;
        }
    }

    public static final class DownloadModel extends AndroidViewModel {
        final MutableLiveData<State> state = new MutableLiveData<>();
        final ExecutorService executor = Executors.newSingleThreadExecutor();
        final UpdateRepository repository;
        boolean started;
        private UpdateRelease release;
        private File downloaded;
        private volatile boolean cleared;

        public DownloadModel(@NonNull Application app) { super(app); repository = new UpdateRepository(app); }

        void start(UpdateRelease release) {
            this.release = release;
            started = true;
            state.setValue(new State(State.DOWNLOADING, 0, "Iniciando descarga…", null));
            executor.execute(() -> {
                try {
                    downloaded = repository.download(release, new UpdateRepository.Progress() {
                        public void onProgress(int percent) { post(new State(State.DOWNLOADING, percent, "Descargando actualización · " + percent + "%", null)); }
                        public void onVerifying() { post(new State(State.VERIFYING, 100, "Verificando integridad y firma…", null)); }
                    });
                    post(new State(State.READY, 100, "Descarga verificada. Tus datos se conservarán al actualizar.", downloaded));
                } catch (Exception failure) { failed(failure); }
            });
        }

        void verifyForInstall() {
            state.setValue(new State(State.VERIFYING, 100, "Comprobando el APK antes de instalar…", null));
            executor.execute(() -> {
                try {
                    if (downloaded == null || !release.isNewerThan(repository.installedCode())) throw new SecurityException("Not a newer APK");
                    repository.verify(downloaded, release);
                    post(new State(State.INSTALL_READY, 100, "APK verificado. Listo para instalar.", downloaded));
                } catch (Exception failure) { failed(failure); }
            });
        }

        private void failed(Exception failure) {
            post(new State(State.ERROR, 0, failure instanceof SecurityException
                    ? "El APK no superó la verificación de seguridad. No se instalará. Vuelve a comprobar la versión oficial."
                    : "No se pudo descargar o verificar la actualización. Revisa la conexión y el espacio disponible e inténtalo de nuevo.", null));
        }

        private void post(State next) { if (!cleared) state.postValue(next); }
        @Override protected void onCleared() { cleared = true; repository.cancel(); executor.shutdownNow(); }
    }
}
