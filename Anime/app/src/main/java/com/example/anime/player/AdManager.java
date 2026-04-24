package com.example.anime.player;

import com.example.anime.network.JKAnimeScraper;
import java.util.HashSet;
import java.util.Set;

/**
 * Ad Manager
 * Centraliza lógica de bloqueo de ads
 * 
 * REFACTOR FASE 2: Extraer logica de ads de PlayerActivity
 */
public class AdManager {
    
    /**
     * Dominios de publicidad bloqueados
     * Se actualiza cuando se detectan nuevos ads
     */
    private static final Set<String> BLOCKED_AD_DOMAINS = new HashSet<>();
    
    static {
        // Dominios bloqueados conocidos
        BLOCKED_AD_DOMAINS.add("analytics.google.com");
        BLOCKED_AD_DOMAINS.add("pagead2.googlesyndication.com");
        BLOCKED_AD_DOMAINS.add("doubleclick.net");
        BLOCKED_AD_DOMAINS.add("adserver.adtechus.com");
        BLOCKED_AD_DOMAINS.add("ads.thexyz.com");
        BLOCKED_AD_DOMAINS.add("adserver.cpmstar.com");
    }
    
    /**
     * Verifica si una URL es una publicidad
     */
    public static boolean isAdUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        
        String urlLower = url.toLowerCase();
        for (String domain : BLOCKED_AD_DOMAINS) {
            if (urlLower.contains(domain)) {
                return true;
            }
        }
        return false;
    }
    
    /**
     * Agrega un nuevo dominio bloqueado
     * Útil cuando se detectan nuevos ads
     */
    public static void addBlockedDomain(String domain) {
        if (domain != null && !domain.isEmpty()) {
            BLOCKED_AD_DOMAINS.add(domain.toLowerCase());
        }
    }
    
    /**
     * Obtiene los dominios bloqueados (para logging/debugging)
     */
    public static Set<String> getBlockedDomains() {
        return new HashSet<>(BLOCKED_AD_DOMAINS);
    }
}
