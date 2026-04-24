package com.example.anime.player;

import android.annotation.SuppressLint;
import android.content.Context;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.view.ViewGroup;

/**
 * WebView Player Controller
 * Maneja WebView como fallback cuando ExoPlayer falla
 * 
 * REFACTOR FASE 2: Extraer WebView logic de PlayerActivity
 * 
 * Problemas extraídos:
 * - WebView memory leak: mantiene referencia fuerte a Activity
 * - customViewCallback nunca se limpiaba
 * - WebChromeClient sin onDestroy
 */
public class WebViewPlayerController {
    
    private WebView webView;
    private WebChromeClient.CustomViewCallback customViewCallback;
    private final Context context;
    private boolean isFullscreen = false;
    
    public WebViewPlayerController(Context context) {
        this.context = context;
    }
    
    /**
     * Crea WebView con configuración de seguridad
     */
    @SuppressLint("SetJavaScriptEnabled")
    public WebView createWebView() {
        webView = new WebView(context);
        
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        
        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient());
        
        return webView;
    }
    
    /**
     * Carga URL en el WebView
     */
    public void loadUrl(String url) {
        if (webView != null) {
            webView.loadUrl(url);
        }
    }
    
    /**
     * Ejecuta JavaScript
     */
    public void evaluateJavaScript(String js) {
        if (webView != null) {
            webView.evaluateJavascript(js, null);
        }
    }
    
    /**
     * Entra en fullscreen
     */
    public void enterFullscreen(android.webkit.WebChromeClient.CustomViewCallback callback) {
        this.customViewCallback = callback;
        this.isFullscreen = true;
    }
    
    /**
     * Sale de fullscreen
     */
    public void exitFullscreen() {
        if (customViewCallback != null) {
            customViewCallback.onCustomViewHidden();
            customViewCallback = null;
        }
        this.isFullscreen = false;
    }
    
    /**
     * Libera WebView y callbacks
     * CRÍTICO: Llamar en onDestroy() para evitar memory leaks
     */
    public void release() {
        // Limpia callbacks de fullscreen
        if (customViewCallback != null) {
            try {
                customViewCallback.onCustomViewHidden();
            } catch (Exception e) {
                // Ignorar errores
            }
            customViewCallback = null;
        }
        
        // Limpia WebView
        if (webView != null) {
            ViewGroup parent = (ViewGroup) webView.getParent();
            if (parent != null) {
                parent.removeView(webView);
            }
            webView.stopLoading();
            webView.clearHistory();
            webView.clearCache(true);
            
            // FIX CRITICAL: Destroy WebView para evitar memory leak
            webView.destroy();
            webView = null;
        }
    }
    
    /**
     * Obtiene el WebView
     */
    public WebView getWebView() {
        return webView;
    }
    
    /**
     * Verifica si está en fullscreen
     */
    public boolean isFullscreen() {
        return isFullscreen;
    }
}
