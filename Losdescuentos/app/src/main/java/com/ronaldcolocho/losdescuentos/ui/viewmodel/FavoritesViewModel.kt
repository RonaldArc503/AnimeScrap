package com.ronaldcolocho.losdescuentos.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ronaldcolocho.losdescuentos.data.local.FavoriteProductEntity
import com.ronaldcolocho.losdescuentos.data.model.Product
import com.ronaldcolocho.losdescuentos.data.model.Supermarket
import com.ronaldcolocho.losdescuentos.data.repository.ProductRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class FavoritesUiState(
    val favorites: List<FavoriteProductEntity> = emptyList(),
    val isLoading: Boolean = true
)

@HiltViewModel
class FavoritesViewModel @Inject constructor(
    private val repository: ProductRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(FavoritesUiState())
    val uiState: StateFlow<FavoritesUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.getAllFavorites().collect { favs ->
                _uiState.update { it.copy(favorites = favs, isLoading = false) }
            }
        }
    }

    fun removeFavorite(productId: String) {
        viewModelScope.launch {
            repository.removeFavorite(productId)
        }
    }

    fun entityToProduct(entity: FavoriteProductEntity): Product {
        return Product(
            id = entity.id,
            name = entity.name,
            price = entity.price,
            listPrice = entity.listPrice,
            imageUrl = entity.imageUrl,
            link = entity.link,
            brand = entity.brand,
            category = entity.category,
            supermarket = Supermarket.valueOf(entity.supermarket)
        )
    }
}