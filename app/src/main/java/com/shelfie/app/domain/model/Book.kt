package com.shelfie.app.domain.model

enum class BookStatus {
    OWNED,
    WISHLIST
}

enum class ShelfViewStyle {
    SPINE,
    COVER;

    companion object {
        fun fromStoredName(raw: String?): ShelfViewStyle = when (raw) {
            COVER.name, "FLAT_COVERS" -> COVER
            SPINE.name, "SPINE_3D", null -> SPINE
            else -> SPINE
        }
    }
}

enum class LibraryViewMode {
    LIST,
    COVER_GRID,
    SHELVES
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
    val bookcaseId: Long? = null,
    val shelfNumber: Int? = null,
    val shelfLabel: String? = null,
    val coverColorRgb: Int? = null,
    val notes: String? = null,
    val status: BookStatus = BookStatus.OWNED,
    val addedAtEpochMillis: Long = System.currentTimeMillis()
)
