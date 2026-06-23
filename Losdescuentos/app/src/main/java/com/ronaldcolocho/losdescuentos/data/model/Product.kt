package com.ronaldcolocho.losdescuentos.data.model

/**
 * Product model unified for comparison between supermarkets
 */
data class Product(
    val id: String,
    val name: String,
    val price: Double,
    val listPrice: Double?,
    val imageUrl: String?,
    val link: String?,
    val brand: String?,
    val category: String?,
    val supermarket: Supermarket,
    val measurementUnit: String? = null,
    val description: String? = null
)

enum class Supermarket(val displayName: String) {
    MAXIDESPENSA("Maxi Despensa"),
    SUPERSELECTOS("Súper Selectos")
}

/**
 * Comparison result between two products
 */
data class ProductComparison(
    val productName: String,
    val maxidespensaProduct: Product?,
    val superselectosProduct: Product?,
    val priceDifference: Double? = null,
    val cheapest: Supermarket? = null
) {
    companion object {
        fun build(
            name: String,
            maxidespensa: Product?,
            superselectos: Product?
        ): ProductComparison {
            val diff = when {
                maxidespensa != null && superselectos != null ->
                    maxidespensa.price - superselectos.price
                else -> null
            }
            val cheapest = when {
                maxidespensa != null && superselectos != null ->
                    if (maxidespensa.price <= superselectos.price)
                        Supermarket.MAXIDESPENSA
                    else
                        Supermarket.SUPERSELECTOS
                else -> null
            }
            return ProductComparison(
                productName = name,
                maxidespensaProduct = maxidespensa,
                superselectosProduct = superselectos,
                priceDifference = diff,
                cheapest = cheapest
            )
        }
    }
}