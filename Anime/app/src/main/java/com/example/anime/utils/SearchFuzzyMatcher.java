package com.example.anime.utils;

import com.example.anime.models.AnimeItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Búsqueda difusa (Fuzzy Search) con Levenshtein Distance
 * 
 * Permite encontrar resultados incluso con typos:
 * - "Neko" encontrará "Neco", "Neka", "Nekko"
 * - "Atack" encontrará "Attack"
 * - "Jujutu" encontrará "Jujutsu"
 */
public class SearchFuzzyMatcher {
    
    /**
     * Clase auxiliar para almacenar anime + relevancia
     */
    static class SearchResult {
        AnimeItem anime;
        int score;
        
        SearchResult(AnimeItem anime, int score) {
            this.anime = anime;
            this.score = score;
        }
    }
    
    /**
     * Filtra y ordena resultados con tolerancia a typos
     * 
     * @param query      Búsqueda del usuario
     * @param options    Lista de opciones disponibles
     * @param tolerance  Máxima distancia aceptada (0-2 es recomendado)
     * @return           Lista ordenada por relevancia
     */
    public static List<AnimeItem> fuzzySearch(String query, List<AnimeItem> options, int tolerance) {
        List<SearchResult> results = new ArrayList<>();
        
        query = query.toLowerCase();
        
        for (AnimeItem anime : options) {
            String title = getTituloSafe(anime).toLowerCase();
            
            // Score de relevancia
            int score = calculateRelevance(query, title);
            
            // Si está dentro de la tolerancia, agregar a resultados
            if (score <= tolerance) {
                results.add(new SearchResult(anime, score));
            }
        }
        
        // Ordenar por score ascendente (menor = mejor match)
        Collections.sort(results, (a, b) -> Integer.compare(a.score, b.score));
        
        // Convertir de vuelta a AnimeItem
        List<AnimeItem> finalResults = new ArrayList<>();
        for (SearchResult result : results) {
            finalResults.add(result.anime);
        }
        
        return finalResults;
    }
    
    /**
     * Helper para obtener título de forma segura
     */
    private static String getTituloSafe(AnimeItem item) {
        try {
            if (item == null) return "";
            // Intenta usar getter si existe
            if (item.getTitulo() != null) {
                return item.getTitulo();
            }
            return "";
        } catch (Exception e) {
            return "";
        }
    }
    
    /**
     * Calcula puntuación de relevancia entre query y título
     * 
     * Combinación de:
     * 1. Levenshtein distance (edits para convertir)
     * 2. Índice de coincidencia (exacto > parcial)
     * 3. Posición en el string
     */
    private static int calculateRelevance(String query, String title) {
        // Match exacto - máxima relevancia
        if (title.equals(query)) {
            return 0;
        }
        
        // Contiene exacto
        if (title.contains(query)) {
            return 1;
        }
        
        // Levenshtein distance
        int distance = levenshteinDistance(query, title);
        
        // Penalizar si la diferencia de longitud es muy grande
        int lengthDiff = Math.abs(query.length() - title.length());
        if (lengthDiff > 5) {
            distance += lengthDiff / 2;
        }
        
        return distance;
    }
    
    /**
     * Calcula distancia de Levenshtein entre dos strings
     * 
     * Retorna número de ediciones (insert, delete, substitute) necesarias
     * para convertir 'a' en 'b'
     * 
     * Ejemplos:
     * - "neko" → "neco" = 1 (cambiar k por c)
     * - "attack" → "atack" = 1 (eliminar una t)
     * - "jujutsu" → "jujutu" = 1 (eliminar una u)
     */
    public static int levenshteinDistance(String a, String b) {
        int lenA = a.length();
        int lenB = b.length();
        
        // Crear matriz de distancias
        int[][] distances = new int[lenA + 1][lenB + 1];
        
        // Inicializar - costo de insertar caracteres
        for (int i = 0; i <= lenA; i++) {
            distances[i][0] = i;
        }
        for (int j = 0; j <= lenB; j++) {
            distances[0][j] = j;
        }
        
        // Llenar matriz
        for (int i = 1; i <= lenA; i++) {
            for (int j = 1; j <= lenB; j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                
                distances[i][j] = Math.min(
                    Math.min(
                        distances[i - 1][j] + 1,      // Eliminar
                        distances[i][j - 1] + 1       // Insertar
                    ),
                    distances[i - 1][j - 1] + cost    // Sustituir
                );
            }
        }
        
        return distances[lenA][lenB];
    }
    
    /**
     * Genera sugerencias "¿Quisiste decir?" para typos comunes
     */
    public static String getSuggestion(String query, List<AnimeItem> options) {
        List<AnimeItem> candidates = fuzzySearch(query, options, 1);
        
        if (!candidates.isEmpty()) {
            return getTituloSafe(candidates.get(0));
        }
        
        return null;
    }
    
    /**
     * Obtiene una semejanza porcentual entre dos strings (0-100)
     */
    public static float getSimilarity(String a, String b) {
        int distance = levenshteinDistance(a.toLowerCase(), b.toLowerCase());
        int maxLen = Math.max(a.length(), b.length());
        
        if (maxLen == 0) return 100;
        
        return ((maxLen - distance) * 100.0f) / maxLen;
    }
}
