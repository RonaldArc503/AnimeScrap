package com.example.anime.updates;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.text.Spanned;
import android.text.TextUtils;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import io.noties.markwon.core.spans.BulletListItemSpan;
import io.noties.markwon.core.spans.HeadingSpan;
import io.noties.markwon.core.spans.StrongEmphasisSpan;

@RunWith(AndroidJUnit4.class)
public final class UpdateNotesDeviceTest {
    @Test public void messageKeepsHeadingBoldAndBullets() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Spanned notes = UpdateNotes.render(context,
                "## ✨ ¡Nuevas mejoras!\n\n- **Descargas offline:** ahora disponibles.\n- Historial mejorado.\n\n**¡Actualiza!** 🍿");
        Spanned message = (Spanned) TextUtils.concat("Otaku Verso\n\n", notes, "\n\nActualización opcional.");

        assertEquals(1, message.getSpans(0, message.length(), HeadingSpan.class).length);
        assertEquals(2, message.getSpans(0, message.length(), BulletListItemSpan.class).length);
        assertEquals(2, message.getSpans(0, message.length(), StrongEmphasisSpan.class).length);
        assertTrue(message.toString().contains("¡Actualiza! 🍿"));
        assertFalse(message.toString().contains("**"));
        assertEquals("Correcciones\nMejoras", UpdateNotes.render(context, "Correcciones\nMejoras").toString());
    }
}
