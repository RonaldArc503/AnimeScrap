package com.ronaldcolocho.losdescuentos.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "favorite_products")
data class FavoriteProductEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val price: Double,
    val listPrice: Double?,
    val imageUrl: String?,
    val link: String?,
    val brand: String?,
    val category: String?,
    val supermarket: String,
    val savedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val query: String,
    val searchedAt: Long = System.currentTimeMillis()
)