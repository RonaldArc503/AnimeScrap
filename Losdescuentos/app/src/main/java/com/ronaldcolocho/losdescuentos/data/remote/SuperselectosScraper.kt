package com.ronaldcolocho.losdescuentos.data.remote

import com.ronaldcolocho.losdescuentos.data.model.Product
import com.ronaldcolocho.losdescuentos.data.model.Supermarket
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Scrapes Superselectos.com for product data.
 * Superselectos uses Blazor Server (no public REST API),
 * so we parse the server-rendered HTML.
 */
@Singleton
class SuperselectosScraper @Inject constructor() {

    companion object {
        private const val BASE_URL = "https://www.superselectos.com"
        private const val SEARCH_URL = "$BASE_URL/"
        private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        private const val TIMEOUT_MS = 10_000
    }

    /**
     * Search products on Superselectos by query term.
     * The site uses URL parameters like ?search=term or we use the main page
     * and parse product cards from the rendered HTML.
     */
    suspend fun searchProducts(query: String): List<Product> {
        return try {
            val url = buildSearchUrl(query)
            val doc: Document = Jsoup.connect(url)
                .userAgent(USER_AGENT)
                .timeout(TIMEOUT_MS)
                .get()
            parseProductsFromDocument(doc, query)
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    private fun buildSearchUrl(query: String): String {
        // Superselectos search format - the site renders products on the main page
        // We pass the search query as a parameter
        return "$SEARCH_URL?search=${java.net.URLEncoder.encode(query, "UTF-8")}"
    }

    private fun parseProductsFromDocument(doc: Document, originalQuery: String): List<Product> {
        val products = mutableListOf<Product>()

        // Select product cards from the HTML
        // Based on the actual HTML structure from superselectos:
        // <div class="item-producto"><div class="producto-box">...
        val productElements = doc.select("div.item-producto")

        for (element in productElements) {
            try {
                val productBox = element.selectFirst("div.producto-box") ?: continue

                // Extract product name
                val nameEl = productBox.selectFirst("h5.prod-nombre a")
                val name = nameEl?.text()?.trim() ?: continue

                // Extract price
                val priceEl = productBox.selectFirst("strong.precio")
                val priceText = priceEl?.text()?.trim() ?: continue
                val price = parsePrice(priceText) ?: continue

                // Extract product link
                val link = nameEl?.attr("href")?.trim()

                // Extract product ID from URL
                val productId = extractProductId(link)

                // Extract image
                val imgEl = productBox.selectFirst("figure a img")
                val imageUrl = imgEl?.attr("src")?.trim()

                // Extract brand/promotions
                val badgeEl = productBox.selectFirst("span.badge")
                val badge = badgeEl?.text()?.trim()

                products.add(
                    Product(
                        id = "selectos_${productId}",
                        name = name,
                        price = price,
                        listPrice = null,
                        imageUrl = imageUrl,
                        link = link ?: SEARCH_URL,
                        brand = badge,
                        category = null,
                        supermarket = Supermarket.SUPERSELECTOS,
                        description = null
                    )
                )
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        return products
    }

    private fun parsePrice(priceText: String): Double? {
        return try {
            val cleaned = priceText.replace("$", "").replace(",", "").trim()
            cleaned.toDoubleOrNull()
        } catch (e: Exception) {
            null
        }
    }

    private fun extractProductId(link: String?): String {
        if (link == null) return "unknown_${System.currentTimeMillis()}"
        // Extract productId from URL like: https://www.superselectos.com/?productId=115147
        val regex = Regex("""[?&]productId=(\d+)""")
        return regex.find(link)?.groupValues?.getOrNull(1) ?: link.hashCode().toString()
    }
}