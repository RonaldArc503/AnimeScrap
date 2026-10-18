package com.ronaldcolocho.losdescuentos.data.repository

import com.ronaldcolocho.losdescuentos.data.local.FavoriteDao
import com.ronaldcolocho.losdescuentos.data.local.FavoriteProductEntity
import com.ronaldcolocho.losdescuentos.data.local.SearchHistoryDao
import com.ronaldcolocho.losdescuentos.data.local.SearchHistoryEntity
import com.ronaldcolocho.losdescuentos.data.model.Product
import com.ronaldcolocho.losdescuentos.data.model.ProductComparison
import com.ronaldcolocho.losdescuentos.data.model.Supermarket
import com.ronaldcolocho.losdescuentos.data.remote.MaxidespensaApi
import com.ronaldcolocho.losdescuentos.data.remote.SuperselectosScraper
import com.ronaldcolocho.losdescuentos.data.remote.toProduct
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProductRepository @Inject constructor(
    private val maxidespensaApi: MaxidespensaApi,
    private val superselectosScraper: SuperselectosScraper,
    private val favoriteDao: FavoriteDao,
    private val searchHistoryDao: SearchHistoryDao
) {

    suspend fun searchProducts(query: String): List<Product> = withContext(Dispatchers.IO) {
        coroutineScope {
            val maxidespensaDeferred = async {
                try {
                    val results = maxidespensaApi.searchProducts(query)
                    Log.d("Maxidespensa", "API returned ${results.size} raw products for query: $query")
                    val mapped = results.mapNotNull { it.toProduct() }
                    Log.d("Maxidespensa", "After mapping: ${mapped.size} products")
                    mapped
                } catch (e: Exception) {
                    Log.e("Maxidespensa", "API call failed for query: $query", e)
                    emptyList()
                }
            }

            val superselectosDeferred = async {
                try {
                    val results = superselectosScraper.searchProducts(query)
                    Log.d("Superselectos", "Scraper returned ${results.size} products for query: $query")
                    results
                } catch (e: Exception) {
                    Log.e("Superselectos", "Scraper failed for query: $query", e)
                    emptyList()
                }
            }

            val maxiProducts = maxidespensaDeferred.await()
            val selectosProducts = superselectosDeferred.await()

            // Save search to history
            if (query.isNotBlank()) {
                searchHistoryDao.insert(SearchHistoryEntity(query = query.trim()))
            }

            maxiProducts + selectosProducts
        }
    }

    suspend fun compareProducts(query: String): List<ProductComparison> = withContext(Dispatchers.IO) {
        val products = searchProducts(query)

        val maxiProducts = products.filter { it.supermarket == Supermarket.MAXIDESPENSA }
        val selectosProducts = products.filter { it.supermarket == Supermarket.SUPERSELECTOS }

        buildComparisons(query, maxiProducts, selectosProducts)
    }

    private fun buildComparisons(
        query: String,
        maxiProducts: List<Product>,
        selectosProducts: List<Product>
    ): List<ProductComparison> {
        val comparisons = mutableListOf<ProductComparison>()
        val usedSelectos = mutableSetOf<String>()

        for (maxi in maxiProducts) {
            val bestMatch = findBestMatch(maxi, selectosProducts, usedSelectos)
            comparisons.add(
                ProductComparison.build(
                    name = maxi.name,
                    maxidespensa = maxi,
                    superselectos = bestMatch
                )
            )
            if (bestMatch != null) {
                usedSelectos.add(bestMatch.id)
            }
        }

        for (selectos in selectosProducts) {
            if (selectos.id !in usedSelectos) {
                comparisons.add(
                    ProductComparison.build(
                        name = selectos.name,
                        maxidespensa = null,
                        superselectos = selectos
                    )
                )
            }
        }

        return comparisons
    }

    private fun findBestMatch(
        maxiProduct: Product,
        selectosProducts: List<Product>,
        usedSelectos: Set<String>
    ): Product? {
        val maxiWords = normalizeWords(maxiProduct.name)

        return selectosProducts
            .filter { it.id !in usedSelectos }
            .maxByOrNull { selectos ->
                val selectosWords = normalizeWords(selectos.name)
                val common = maxiWords.intersect(selectosWords).size
                common
            }
            ?.takeIf { candidate ->
                val candidateWords = normalizeWords(candidate.name)
                val common = maxiWords.intersect(candidateWords).size
                common > 1
            }
    }

    private fun normalizeWords(text: String): Set<String> {
        return text.lowercase()
            .replace(Regex("[^a-záéíóúa-z0-9\\s]"), " ")
            .split("\\s+".toRegex())
            .filter { it.length > 2 }
            .filterNot { stopWords.contains(it) }
            .toSet()
    }

    fun getAllFavorites(): Flow<List<FavoriteProductEntity>> = favoriteDao.getAllFavorites()

    suspend fun addFavorite(product: Product) {
        favoriteDao.insert(
            FavoriteProductEntity(
                id = product.id,
                name = product.name,
                price = product.price,
                listPrice = product.listPrice,
                imageUrl = product.imageUrl,
                link = product.link,
                brand = product.brand,
                category = product.category,
                supermarket = product.supermarket.name
            )
        )
    }

    suspend fun removeFavorite(productId: String) {
        favoriteDao.deleteById(productId)
    }

    suspend fun isFavorite(productId: String): Boolean {
        return favoriteDao.isFavorite(productId) > 0
    }

    fun getRecentSearches(): Flow<List<SearchHistoryEntity>> = searchHistoryDao.getRecentSearches()

    suspend fun clearSearchHistory() {
        searchHistoryDao.clearAll()
    }

    companion object {
        private val stopWords = setOf(
            "con", "sin", "para", "por", "del", "las", "los", "una", "uno",
            "x", "y", "e", "en", "de", "la", "el", "al", "su", "que", "es",
            "pack", "plus", "mini", "max"
        )
    }
}