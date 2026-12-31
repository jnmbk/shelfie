package com.shelfie.app.domain.model

data class AuthorSummary(
    val name: String,
    val normalizedKey: String,
    val authorKey: String?,
    val ownedCount: Int,
    val wishlistCount: Int,
    val sampleCoverUrls: List<String>
)

enum class WorkOwnership {
    OWNED,
    WISHLIST,
    MISSING
}

data class AuthorWork(
    val workId: String,
    val authorName: String,
    val authorKey: String? = null,
    val title: String,
    val firstPublishYear: Int? = null,
    val coverUrl: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val description: String? = null,
    val ownership: WorkOwnership = WorkOwnership.MISSING,
    val matchedLibraryBookId: Long? = null
)

data class RemoteAuthorWork(
    val workId: String,
    val authorName: String,
    val authorKey: String? = null,
    val title: String,
    val firstPublishYear: Int? = null,
    val coverUrl: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val description: String? = null
)
