package com.example.anime.auth;

import android.graphics.Bitmap;
import android.os.SystemClock;
import android.os.ParcelFileDescriptor;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.anime.R;
import com.example.anime.activities.LoginActivity;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class UsernameSuggestionsDeviceTest {
    @Test public void suggestsAvailableNamesAndPreservesEditsAndRotation() throws Exception {
        try (ActivityScenario<LoginActivity> scenario = ActivityScenario.launch(LoginActivity.class)) {
            scenario.onActivity(activity -> activity.findViewById(R.id.tabRegister).performClick());
            waitForSuggestion(scenario, "");
            AtomicReference<String> first = new AtomicReference<>();
            scenario.onActivity(activity -> {
                EditText username = activity.findViewById(R.id.etRegUser);
                ImageButton generate = activity.findViewById(R.id.btnGenerateUsername);
                first.set(username.getText().toString());
                assertTrue(username.isEnabled());
                assertTrue("Button must sit beside the text field", username.getRight() <= generate.getLeft());
                assertEquals(activity.getString(R.string.registration_generate_username), generate.getContentDescription());
            });
            Bitmap screenshot = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
            File output = new File(InstrumentationRegistry.getInstrumentation().getTargetContext().getExternalFilesDir(null), "username-suggestions.png");
            try (FileOutputStream stream = new FileOutputStream(output)) { screenshot.compress(Bitmap.CompressFormat.PNG, 100, stream); }
            screenshot.recycle();
            try (InputStream pipe = new ParcelFileDescriptor.AutoCloseInputStream(
                    InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand(
                            "cp " + output.getAbsolutePath() + " /sdcard/Download/username-suggestions.png"))) {
                while (pipe.read() != -1) {}
            }
            scenario.onActivity(activity -> {
                ImageButton generate = activity.findViewById(R.id.btnGenerateUsername);
                generate.performClick();
                assertFalse("Prevent duplicate in-flight requests", generate.isEnabled());
            });
            waitForSuggestion(scenario, first.get());
            scenario.onActivity(activity -> {
                ((EditText) activity.findViewById(R.id.etRegUser)).setText("ronaldpato");
                activity.findViewById(R.id.btnGenerateUsername).performClick();
                ((EditText) activity.findViewById(R.id.etRegUser)).setText("elgoatcr7");
            });
            waitUntilReady(scenario);
            scenario.onActivity(activity -> assertEquals("elgoatcr7", ((EditText) activity.findViewById(R.id.etRegUser)).getText().toString()));
            scenario.recreate();
            scenario.onActivity(activity -> {
                EditText username = activity.findViewById(R.id.etRegUser);
                assertEquals("elgoatcr7", username.getText().toString());
                username.setText("");
                activity.findViewById(R.id.btnRegister).performClick();
                assertNotNull("Empty fields must request a visible username", username.getError());
            });
        }
    }

    private static void waitForSuggestion(ActivityScenario<LoginActivity> scenario, String previous) {
        long deadline = SystemClock.elapsedRealtime() + 45000;
        AtomicBoolean ready = new AtomicBoolean();
        AtomicReference<String> status = new AtomicReference<>();
        while (SystemClock.elapsedRealtime() < deadline) {
            scenario.onActivity(activity -> {
                String name = ((EditText) activity.findViewById(R.id.etRegUser)).getText().toString();
                status.set(((TextView) activity.findViewById(R.id.tvUsernameSuggestion)).getText().toString());
                ready.set(UsernamePolicy.isValid(name) && !name.equals(previous) && activity.findViewById(R.id.btnGenerateUsername).isEnabled());
            });
            if (ready.get()) return;
            SystemClock.sleep(100);
        }
        fail("Username suggestion did not arrive: " + status.get());
    }

    private static void waitUntilReady(ActivityScenario<LoginActivity> scenario) {
        long deadline = SystemClock.elapsedRealtime() + 45000;
        AtomicBoolean ready = new AtomicBoolean();
        while (SystemClock.elapsedRealtime() < deadline) {
            scenario.onActivity(activity -> ready.set(activity.findViewById(R.id.btnGenerateUsername).isEnabled()));
            if (ready.get()) return;
            SystemClock.sleep(100);
        }
        fail("Generate button remained disabled");
    }
}
