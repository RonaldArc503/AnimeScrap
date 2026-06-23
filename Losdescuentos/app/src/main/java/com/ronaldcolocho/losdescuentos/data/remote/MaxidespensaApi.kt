package com.ronaldcolocho.losdescuentos.data.remote

import com.ronaldcolocho.losdescuentos.data.model.Product
import com.ronaldcolocho.losdescuentos.data.model.Supermarket
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * VTEX Catalog API for Maxidespensa (Walmart)
 * API endpoint: /api/catalog_system/pub/products/search/
 * Price comes in cents (divide by 100)
 */
interface MaxidespensaApi {

    @GET("api/catalog_system/pub/products/search/")
    suspend fun searchProducts(
        @Query("ft") query: String,
        @Query("_from") from: Int = 0,
        @Query("_to") to: Int = 49
    ): List<VtexProductResponse>
}

/**
 * VTEX product search response structure
 */
data class VtexProductResponse(
    val productId: String,
    val productName: String,
    val brand: String?,
    val linkText: String?,
    val link: String?,
    val categories: List<String>?,
    val description: String?,
    val items: List<VtexItem>?
)

data class VtexItem(
    val itemId: String,
    val name: String?,
    val ean: String?,
    val images: List<VtexImage>?,
    val sellers: List<VtexSeller>?,
    val measurementUnit: String?,
    val unitMultiplier: Double?
)

data class VtexImage(
    val imageUrl: String?
)

data class VtexSeller(
    val sellerId: String?,
    val sellerName: String?,
    val commertialOffer: VtexOffer?
)

data class VtexOffer(
    val Price: Double?,
    val ListPrice: Double?,
    val AvailableQuantity: Int?,
    val IsAvailable: Boolean?
)

/**
 * Maps VTEX API response to our Product model
 */
fun VtexProductResponse.toProduct(): Product? {
    val item = items?.firstOrNull() ?: return null
    val offer = item.sellers?.firstOrNull()?.commertialOffer ?: return null
    val price = offer.Price ?: return null

    // Build full product URL
    val linkText = linkText ?: productId
    val url = "https://www.maxidespensa.com.sv/$linkText/p"

    return Product(
        id = "maxi_${productId}",
        name = productName,
        price = price, // VTEX API returns price in dollars already
        listPrice = offer.ListPrice,
        imageUrl = item.images?.firstOrNull()?.imageUrl?.replace("http://", "https://"),
        link = url,
        brand = brand,
        category = categories?.firstOrNull()?.trim('/')?.split("/")?.firstOrNull(),
        supermarket = Supermarket.MAXIDESPENSA,
        measurementUnit = item.measurementUnit,
        description = description
    )
}