package com.example.anime.updates;

import android.content.Context;
import android.text.Spanned;

import io.noties.markwon.Markwon;
import io.noties.markwon.SoftBreakAddsNewLinePlugin;

final class UpdateNotes {
    private UpdateNotes() {}

    static Spanned render(Context context, String markdown) {
        return Markwon.builder(context)
                .usePlugin(SoftBreakAddsNewLinePlugin.create())
                .build()
                .toMarkdown(markdown);
    }
}
