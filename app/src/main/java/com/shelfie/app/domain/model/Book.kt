package com.shelfie.app.domain.model

enum class BookStatus {
    OWNED,
    WISHLIST
}

data class Book(
    val id: Long = 0L,
    val title: String,
    val author: String,
    val authorKey: String? = null,
    val workKey: String? = null,
    val isbn: String? = null,
    val publishedYear: Int? = null,
    val coverUrl: String? = null,
    val description: String? = null,
    val shelfLabel: String? = null,
    val notes: String? = null,
    val status: BookStatus = BookStatus.OWNED,
    val addedAtEpochMillis: Long = System.currentTimeMillis()
)
