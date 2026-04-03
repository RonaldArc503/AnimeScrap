package com.example.anime.utils;

/**
 * Search Paginator
 * Gestiona la paginación de resultados de búsqueda
 * 
 * PROBLEM FIX: SearchActivity cargaba TODOS los resultados si había 1000+
 * - Alto uso de memoria
 * - UI lenta con muchos items en RecyclerView
 * - Sin scroll infinito ni load more
 * 
 * SOLUTION: Paginator que:
 * - Divide resultados en páginas de 20 items
 * - Carga la primera página inmediatamente
 * - Load more button para cargar siguiente página
 * - Scroll infinito automático (si se implementa en UI)
 */
public class SearchPaginator {
    
    private final int PAGE_SIZE;
    private int currentPage;
    private int totalItems;
    private boolean hasMore;
    
    /**
     * Constructor con tamaño de página personalizable
     */
    public SearchPaginator(int pageSize) {
        this.PAGE_SIZE = pageSize;
        this.currentPage = 0;
        this.totalItems = 0;
        this.hasMore = false;
    }
    
    /**
     * Constructor con tamaño de página por defecto (20 items)
     */
    public SearchPaginator() {
        this(20);
    }
    
    /**
     * Inicializa el paginador con el total de items
     */
    public void initialize(int total) {
        this.totalItems = total;
        this.currentPage = 0;
        this.hasMore = total > PAGE_SIZE;
    }
    
    /**
     * Obtiene el índice de inicio para la página actual
     */
    public int getStartIndex() {
        return currentPage * PAGE_SIZE;
    }
    
    /**
     * Obtiene el índice de fin para la página actual
     * (no excede el total de items)
     */
    public int getEndIndex() {
        int end = (currentPage + 1) * PAGE_SIZE;
        return Math.min(end, totalItems);
    }
    
    /**
     * Verifica si hay más páginas disponibles
     */
    public boolean hasNextPage() {
        return getEndIndex() < totalItems;
    }
    
    /**
     * Carga la siguiente página
     * Retorna true si fue posible, false si ya estamos en la última página
     */
    public boolean nextPage() {
        if (hasNextPage()) {
            currentPage++;
            return true;
        }
        return false;
    }
    
    /**
     * Obtiene el número de items en la página actual
     */
    public int getCurrentPageSize() {
        return getEndIndex() - getStartIndex();
    }
    
    /**
     * Resetea el paginador a la página 0
     */
    public void reset() {
        this.currentPage = 0;
    }
    
    /**
     * Obtiene la página actual (0-indexed)
     */
    public int getCurrentPage() {
        return currentPage;
    }
    
    /**
     * Obtiene el tamaño de página
     */
    public int getPageSize() {
        return PAGE_SIZE;
    }
    
    /**
     * Obtiene el total de páginas disponibles
     */
    public int getTotalPages() {
        return (totalItems + PAGE_SIZE - 1) / PAGE_SIZE;
    }
}
