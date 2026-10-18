package com.ronaldcolocho.losdescuentos.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ronaldcolocho.losdescuentos.data.local.SearchHistoryEntity
import com.ronaldcolocho.losdescuentos.data.model.Product
import com.ronaldcolocho.losdescuentos.data.model.ProductComparison
import com.ronaldcolocho.losdescuentos.data.repository.ProductRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchUiState(
    val query: String = "",
    val isSearching: Boolean = false,
    val comparisons: List<ProductComparison> = emptyList(),
    val allProducts: List<Product> = emptyList(),
    val error: String? = null,
    val recentSearches: List<SearchHistoryEntity> = emptyList(),
    val showResults: Boolean = false
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val repository: ProductRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    init {
        // Observe recent searches
        viewModelScope.launch {
            repository.getRecentSearches().collect { searches ->
                _uiState.update { it.copy(recentSearches = searches) }
            }
        }
    }

    fun onQueryChanged(query: String) {
        _uiState.update { it.copy(query = query, error = null, showResults = false) }
    }

    fun search() {
        val query = _uiState.value.query.trim()
        if (query.length < 2) {
            _uiState.update { it.copy(error = "Ingresa al menos 2 caracteres") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, error = null, showResults = true) }
            try {
                val comparisons = repository.compareProducts(query)
                _uiState.update { it.copy(
                    comparisons = comparisons,
                    isSearching = false,
                    error = if (comparisons.isEmpty()) "No se encontraron productos" else null
                ) }
            } catch (e: Exception) {
                _uiState.update { it.copy(
                    isSearching = false,
                    error = "Error al buscar: ${e.message}"
                ) }
            }
        }
    }

    fun onSearchFromHistory(query: String) {
        _uiState.update { it.copy(query = query) }
        search()
    }

    fun toggleFavorite(product: Product) {
        viewModelScope.launch {
            if (repository.isFavorite(product.id)) {
                repository.removeFavorite(product.id)
            } else {
                repository.addFavorite(product)
            }
        }
    }

    suspend fun isFavorite(productId: String): Boolean {
        return repository.isFavorite(productId)
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            repository.clearSearchHistory()
        }
    }
}