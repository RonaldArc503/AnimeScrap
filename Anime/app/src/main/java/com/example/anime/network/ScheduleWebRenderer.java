package com.example.anime.network;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.ViewGroup;
import android.webkit.ValueCallback;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.annotation.NonNull;

import com.example.anime.AnimeApp;
import com.example.anime.models.AnimeSchedule;

import java.util.List;
import java.util.Map;

/**
 * Renderiza la página con un WebView oculto, extrae el HTML renderizado y lo parsea con Jsoup.
 * Uso: ScheduleWebRenderer.render(activity, "https://jkanime.net/horario", 20000, callback);
 */
public class ScheduleWebRenderer {
    private static final String TAG = "ScheduleWebRenderer";

    public interface DataCallback {
        void onResult(Map<String, List<AnimeSchedule>> groupedSchedule, String rawHtml);
        void onError(Exception e);
    }

    public interface RawCallback {
        void onHtml(String rawHtml);
        void onError(Exception e);
    }

    /**
     * Renderiza la URL en un WebView oculto, obtiene document.documentElement.outerHTML y lo parsea.
     * @param activity Activity que actuará como contexto/ventana para el WebView (obligatorio)
     * @param url URL a cargar
     * @param timeoutMs timeout en ms antes de fallar
     * @param callback callback con resultado o error
     */
    public static void render(@NonNull Activity activity, @NonNull String url, long timeoutMs, @NonNull DataCallback callback) {
        Log.d(TAG, "Starting render for: " + url);
        Handler handler = new Handler(Looper.getMainLooper());

        activity.runOnUiThread(() -> {
            final WebView webView = new WebView(activity);
            try {
                WebSettings s = webView.getSettings();
                s.setJavaScriptEnabled(true);
                s.setDomStorageEnabled(true);
                s.setLoadsImagesAutomatically(false);
                s.setBlockNetworkImage(true);
                s.setCacheMode(WebSettings.LOAD_DEFAULT);
                s.setUserAgentString("Mozilla/5.0 (Android) Chrome/120.0.0 Mobile");

                webView.setVisibility(WebView.GONE);

                ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
                decor.addView(webView, new ViewGroup.LayoutParams(1, 1));

                Runnable timeoutRunnable = () -> {
                    removeWebView(decor, webView);
                    callback.onError(new Exception("Render timeout after " + timeoutMs + "ms"));
                };

                handler.postDelayed(timeoutRunnable, timeoutMs);

                webView.setWebViewClient(new WebViewClient() {
                    @Override
                    public void onPageFinished(WebView view, String finishedUrl) {
                        try {
                            view.evaluateJavascript(
                                    "(function(){return document.documentElement.outerHTML;})();",
                                    new ValueCallback<String>() {
                                        @Override
                                        public void onReceiveValue(String value) {
                                            handler.removeCallbacks(timeoutRunnable);
                                            removeWebView(decor, webView);

                                            AnimeApp.APP_IO.execute(() -> {
                                                try {
                                                    String html = unescapeJsString(value);
                                                    Log.d(TAG, "Rendered HTML length: " + (html != null ? html.length() : 0));
                                                    Map<String, List<AnimeSchedule>> grouped = ScheduleParser.parseHtml(html);

                                                    handler.post(() -> {
                                                        if (grouped.size() >= 5) {
                                                            callback.onResult(grouped, html);
                                                        } else {
                                                            callback.onError(new Exception("Insufficient days detected: " + grouped.size()));
                                                        }
                                                    });
                                                } catch (Exception e) {
                                                    handler.post(() -> callback.onError(e));
                                                }
                                            });
                                        }
                                    }
                            );
                        } catch (Exception e) {
                            handler.removeCallbacks(timeoutRunnable);
                            removeWebView(decor, webView);
                            callback.onError(e);
                        }
                    }

                    @Override
                    public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                        handler.removeCallbacksAndMessages(null);
                        removeWebView(decor, webView);
                        callback.onError(new Exception("WebView error " + errorCode + ": " + description));
                    }
                });

                webView.loadUrl(url);

            } catch (Exception e) {
                removeWebView(decorFrom(activity), webView);
                callback.onError(e);
            }
        });
    }

    private static ViewGroup decorFrom(Activity activity) {
        try { return (ViewGroup) activity.getWindow().getDecorView(); } catch (Exception e) { return null; }
    }

    private static void removeWebView(ViewGroup decor, WebView webView) {
        try { if (decor != null) decor.removeView(webView); } catch (Exception ignored) {}
        try { webView.destroy(); } catch (Exception ignored) {}
    }

    private static String unescapeJsString(String value) {
        if (value == null) return null;
        if (value.length() >= 2 && value.charAt(0) == '"' && value.charAt(value.length()-1) == '"') {
            value = value.substring(1, value.length()-1);
        }
        return value.replace("\\n", "\n")
                .replace("\\r", "")
                .replace("\\\"", "\"")
                .replace("\\u003C", "<")
                .replace("\\u003E", ">")
                .replace("\\u0026", "&")
                .replace("\\/", "/")
                .replace("\\\\", "\\");
    }

    /**
     * Renderiza la URL y devuelve el HTML renderizado sin parsear.
     */
    public static void renderRaw(@NonNull Activity activity, @NonNull String url, long timeoutMs, @NonNull RawCallback callback) {
        Log.d(TAG, "Starting raw render for: " + url);
        Handler handler = new Handler(Looper.getMainLooper());

        activity.runOnUiThread(() -> {
            final WebView webView = new WebView(activity);
            try {
                WebSettings s = webView.getSettings();
                s.setJavaScriptEnabled(true);
                s.setDomStorageEnabled(true);
                s.setLoadsImagesAutomatically(false);
                s.setBlockNetworkImage(true);
                s.setCacheMode(WebSettings.LOAD_DEFAULT);
                s.setUserAgentString("Mozilla/5.0 (Android) Chrome/120.0.0 Mobile");

                webView.setVisibility(WebView.GONE);
                ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
                decor.addView(webView, new ViewGroup.LayoutParams(1, 1));

                Runnable timeoutRunnable = () -> {
                    removeWebView(decor, webView);
                    callback.onError(new Exception("Render timeout after " + timeoutMs + "ms"));
                };

                handler.postDelayed(timeoutRunnable, timeoutMs);

                webView.setWebViewClient(new WebViewClient() {
                    @Override
                    public void onPageFinished(WebView view, String url) {
                        try {
                            view.evaluateJavascript("(function(){return document.documentElement.outerHTML;})();", new ValueCallback<String>() {
                                @Override
                                public void onReceiveValue(String value) {
                                    handler.removeCallbacks(timeoutRunnable);
                                    removeWebView(decor, webView);
                                    AnimeApp.APP_IO.execute(() -> {
                                        try {
                                            String html = unescapeJsString(value);
                                            Log.d(TAG, "Rendered raw HTML length: " + (html != null ? html.length() : 0));
                                            callback.onHtml(html);
                                        } catch (Exception e) {
                                            handler.post(() -> callback.onError(e));
                                        }
                                    });
                                }
                            });
                        } catch (Exception e) {
                            handler.removeCallbacks(timeoutRunnable);
                            removeWebView(decor, webView);
                            callback.onError(e);
                        }
                    }

                    @Override
                    public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                        handler.removeCallbacksAndMessages(null);
                        removeWebView(decor, webView);
                        callback.onError(new Exception("WebView error " + errorCode + ": " + description));
                    }
                });

                webView.loadUrl(url);

            } catch (Exception e) {
                removeWebView(decorFrom(activity), webView);
                callback.onError(e);
            }
        });
    }
}
