package com.example.anime.utils;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

/**
 * Singleton de Gson para toda la aplicación
 * 
 * PROBLEM FIX: Gson se instanciaba en múltiples archivos (SearchActivity, CacheRepository, etc)
 * - Cada instancia crea overhead innecesario
 * - Caché interna de reflection se duplicaba
 * 
 * SOLUTION: Singleton con lazy initialization
 * - Una sola instancia en memoria
 * - Caché de reflection compartida
 * - Más rápido en operaciones JSON repetidas
 */
public class GsonInstance {
    
    private static volatile Gson INSTANCE;
    
    private GsonInstance() {
        // Prevent instantiation
    }
    
    public static Gson getInstance() {
        if (INSTANCE == null) {
            synchronized (GsonInstance.class) {
                if (INSTANCE == null) {
                    INSTANCE = createGson();
                }
            }
        }
        return INSTANCE;
    }
    
    /**
     * Crea una instancia optimizada de Gson
     * - serializeNulls: No serializar nulos (ahorra bytes)
     * - setPrettyPrinting: Deshabilitado en release (ahorra bytes)
     */
    private static Gson createGson() {
        return new GsonBuilder()
                .setLenient()
                .create();
    }
}
