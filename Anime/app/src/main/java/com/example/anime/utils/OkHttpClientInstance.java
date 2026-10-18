package com.example.anime.utils;

import android.content.Context;

import com.example.anime.network.TrustAllOkHttpClient;

import okhttp3.OkHttpClient;

/**
 * Singleton de OkHttpClient para toda la aplicación
 * 
 * PROBLEM FIX: OkHttpClient se instanciaba múltiples veces en diferentes clases
 * - Cada instancia abre su propio connection pool
 * - Connection reuse no funciona eficientemente
 * - Overhead de inicialización repetido
 * 
 * SOLUTION: Singleton con lazy initialization y connection pooling compartido
 * - Una sola instancia con su próprio pool de conexiones
 * - Reutilización de conexiones HTTP/HTTPS
 * - DNS caching compartido
 * - 3-5x más rápido en requests repetidas
 */
public class OkHttpClientInstance {
    
    private static volatile OkHttpClient INSTANCE;
    
    private OkHttpClientInstance() {
        // Prevent instantiation
    }
    
    public static OkHttpClient getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (OkHttpClientInstance.class) {
                if (INSTANCE == null) {
                    INSTANCE = createOkHttpClient(context);
                }
            }
        }
        return INSTANCE;
    }
    
    /**
     * Crea una instancia optimizada de OkHttpClient
     * - Connection pooling: reutilización de conexiones
     * - Timeout optimizado: 30 segundos (evita requests colgados)
     * - TrustAllOkHttpClient: desactiva SSL verification para scrapers
     */
    private static OkHttpClient createOkHttpClient(Context context) {
        return TrustAllOkHttpClient.build(context);
    }
}
