package com.example.anime.utils;

import com.example.anime.models.AnimeItem;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Utility class para deduplicar resultados de búsqueda
 * Evita mostrar el mismo anime múltiples veces de diferentes fuentes
 * 
 * PROBLEM FIX: SearchActivity buscaba en 3 fuentes paralelas sin deduplicar
 * - Impacto: 3x ancho de banda innecesario + UI cluttered con duplicados
 * 
 * SOLUTION: Este deduplicador usa un Set<String> con keys basados en:
 * 1. URL del anime (más confiable - único por fuente)
 * 2. Título normalizado (fallback si no hay URL)
 */
public class SearchDeduplicator {
    
    /**
     * Deduplica una lista de resultados de búsqueda basándose en URL y título
     * Preserva el primer item encontrado y descarta duplicados posteriores
     * 
     * @param results Lista de AnimeItem que puede contener duplicados
     * @return Lista deduplicada preservando orden
     */
    public static List<AnimeItem> deduplicate(List<AnimeItem> results) {
        if (results == null || results.isEmpty()) {
            return results;
        }
        
        List<AnimeItem> deduped = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        
        for (AnimeItem item : results) {
            String key = generateDeduplicationKey(item);
            
            if (!seen.contains(key)) {
                seen.add(key);
                deduped.add(item);
            }
        }
        
        return deduped;
    }
    
    /**
     * Genera una clave única para deduplicación
     * Usa detailUrl si está disponible (más confiable), sino usa título normalizado
     */
    private static String generateDeduplicationKey(AnimeItem item) {
        if (item == null) {
            return "";
        }
        
        // Preferir detailUrl (más confiable - única por fuente)
        if (item.getDetailUrl() != null && !item.getDetailUrl().isEmpty()) {
            return "url:" + item.getDetailUrl().toLowerCase();
        }
        
        // Fallback: usar título normalizado
        String title = item.getTitulo();
        if (title != null && !title.isEmpty()) {
            return "title:" + normalizeTitleForComparison(title);
        }
        
        return "unknown:" + System.nanoTime();
    }
    
    /**
     * Normaliza títulos para comparación
     * Elimina espacios extras, caracteres especiales, y convierte a lowercase
     */
    private static String normalizeTitleForComparison(String title) {
        return title.toLowerCase()
                    .replaceAll("[^a-z0-9]", "")  // Elimina caracteres especiales
                    .trim();
    }
}
