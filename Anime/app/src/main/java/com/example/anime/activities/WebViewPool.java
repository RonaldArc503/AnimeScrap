package com.example.anime.activities;

import android.content.Context;
import android.webkit.WebView;
import android.util.Log;
import java.util.ArrayList;
import java.util.List;

/**
 * Pool de WebViews reutilizables para optimizar performance
 * Evita crear/destruir WebViews constantemente al cambiar servidores
 */
public class WebViewPool {
    private static final String TAG = "WebViewPool";
    private static final int POOL_SIZE = 2;
    
    private List<WebView> availableViews = new ArrayList<>();
    private List<WebView> inUseViews = new ArrayList<>();
    private Context context;
    
    public WebViewPool(Context context) {
        this.context = context.getApplicationContext();
        // Pre-crear instancias de WebView
        for (int i = 0; i < POOL_SIZE; i++) {
            WebView webView = createNewWebView();
            availableViews.add(webView);
        }
        Log.d(TAG, "WebViewPool initialized with " + POOL_SIZE + " views");
    }
    
    /**
     * Obtiene un WebView del pool o crea uno nuevo si ninguno está disponible
     */
    public synchronized WebView acquire() {
        WebView webView;
        if (!availableViews.isEmpty()) {
            webView = availableViews.remove(0);
            Log.d(TAG, "Acquired WebView from pool, available: " + availableViews.size());
        } else {
            webView = createNewWebView();
            Log.d(TAG, "Pool exhausted, created new WebView");
        }
        inUseViews.add(webView);
        return webView;
    }
    
    /**
     * Devuelve un WebView al pool para reutilización
     */
    public synchronized void release(WebView webView) {
        if (webView != null && inUseViews.remove(webView)) {
            resetWebView(webView);
            availableViews.add(webView);
            Log.d(TAG, "Released WebView to pool, available: " + availableViews.size());
        }
    }
    
    /**
     * Limpia completamente el pool (llamar en onDestroy)
     */
    public synchronized void destroy() {
        for (WebView view : availableViews) {
            if (view != null) {
                view.destroy();
            }
        }
        for (WebView view : inUseViews) {
            if (view != null) {
                view.destroy();
            }
        }
        availableViews.clear();
        inUseViews.clear();
        Log.d(TAG, "WebViewPool destroyed");
    }
    
    /**
     * Crea una nueva instancia de WebView con configuración estándar
     */
    private WebView createNewWebView() {
        WebView webView = new WebView(context);
        configureWebView(webView);
        return webView;
    }
    
    /**
     * Configura un WebView con parámetros estándar
     */
    private void configureWebView(WebView webView) {
        android.webkit.WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setMixedContentMode(android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        settings.setCacheMode(android.webkit.WebSettings.LOAD_DEFAULT);
        settings.setUserAgentString("Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36");
        webView.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null);
    }
    
    /**
     * Limpia un WebView para reutilización segura
     */
    private void resetWebView(WebView webView) {
        if (webView != null) {
            try {
                webView.stopLoading();
                webView.clearCache(true);
                webView.clearHistory();
                webView.loadUrl("about:blank");
                Log.d(TAG, "WebView reset for reuse");
            } catch (Exception e) {
                Log.e(TAG, "Error resetting WebView: " + e.getMessage());
            }
        }
    }
    
    public synchronized int getAvailableCount() {
        return availableViews.size();
    }
    
    public synchronized int getInUseCount() {
        return inUseViews.size();
    }
}
