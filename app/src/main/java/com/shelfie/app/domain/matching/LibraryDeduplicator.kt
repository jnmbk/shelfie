package com.shelfie.app.domain.matching

import com.shelfie.app.domain.model.Book
import com.shelfie.app.domain.model.BookStatus

enum class SaveBookOutcomeType {
    SAVED,
    UPDATED,
    ALREADY_IN_WISHLIST,
    ALREADY_OWNED
}

data class SaveBookResult(val bookId: Long, val outcome: SaveBookOutcomeType)

data class DuplicateCleanupPlan(val toUpsert: List<Book>, val toDeleteIds: List<Long>)

/**
 * Centralized book/wishlist deduplication logic ensuring the same book is never added
 * multiple times to the wishlist (or duplicated against an owned copy) and merging
 * any pre-existing duplicates cleanly without losing metadata.
 */
object LibraryDeduplicator {
    fun findMatchingBook(candidate: Book, existingBooks: List<Book>): Book? {
        val candidateIsbn = TextNormalizer.normalizeIsbn(candidate.isbn)
        val candidateWorkKey = candidate.workKey?.trim()?.takeIf { it.isNotBlank() }

        return existingBooks.firstOrNull { existing ->
            if (candidate.id > 0L && existing.id == candidate.id) return@firstOrNull false
            isSameBook(candidate, candidateIsbn, candidateWorkKey, existing)
        }
    }

    fun isSameBook(first: Book, second: Book): Boolean {
        val isbnA = TextNormalizer.normalizeIsbn(first.isbn)
        val workKeyA = first.workKey?.trim()?.takeIf { it.isNotBlank() }
        return isSameBook(first, isbnA, workKeyA, second)
    }

    private fun isSameBook(
        candidate: Book,
        candidateIsbn: String?,
        candidateWorkKey: String?,
        existing: Book
    ): Boolean {
        val existingIsbn = TextNormalizer.normalizeIsbn(existing.isbn)
        if (candidateIsbn != null && existingIsbn != null && candidateIsbn == existingIsbn) {
            return true
        }
        val existingWorkKey = existing.workKey?.trim()?.takeIf { it.isNotBlank() }
        if (candidateWorkKey != null && existingWorkKey != null && candidateWorkKey == existingWorkKey) {
            return true
        }
        if (!AuthorBibliographyMatcher.titlesMatch(candidate.title, existing.title)) {
            return false
        }
        return authorsCompatible(candidate.author, existing.author)
    }

    fun mergeBookMetadata(primary: Book, secondary: Book): Book {
        val usePrimaryShelf = primary.bookcaseId != null && primary.shelfNumber != null
        return primary.copy(
            author = primary.author.ifBlank { secondary.author },
            authorKey = primary.authorKey ?: secondary.authorKey,
            workKey = primary.workKey ?: secondary.workKey,
            isbn = primary.isbn ?: secondary.isbn,
            publishedYear = primary.publishedYear ?: secondary.publishedYear,
            coverUrl = primary.coverUrl ?: secondary.coverUrl,
            coverColorRgb = if (primary.coverUrl != null) primary.coverColorRgb else secondary.coverColorRgb,
            description = primary.description ?: secondary.description,
            bookcaseId = if (usePrimaryShelf) primary.bookcaseId else secondary.bookcaseId,
            shelfNumber = if (usePrimaryShelf) primary.shelfNumber else secondary.shelfNumber,
            shelfLabel = primary.shelfLabel ?: secondary.shelfLabel,
            notes = primary.notes ?: secondary.notes
        )
    }

    /**
     * Groups any pre-existing duplicate rows in the database. Owned books always win over
     * wishlist duplicates, richer metadata is preserved, and redundant row IDs are returned
     * for deletion.
     */
    fun planDuplicateCleanup(allBooks: List<Book>): DuplicateCleanupPlan {
        if (allBooks.size <= 1) return DuplicateCleanupPlan(emptyList(), emptyList())

        val clusters = mutableListOf<MutableList<Book>>()
        for (book in allBooks) {
            val existingCluster =
                clusters.firstOrNull { cluster ->
                    cluster.any { existing -> isSameBook(existing, book) }
                }
            if (existingCluster != null) {
                existingCluster.add(book)
            } else {
                clusters.add(mutableListOf(book))
            }
        }

        val toUpsert = mutableListOf<Book>()
        val toDeleteIds = mutableListOf<Long>()

        for (cluster in clusters) {
            if (cluster.size <= 1) continue
            val sorted =
                cluster.sortedWith(
                    compareByDescending<Book> { it.status == BookStatus.OWNED }
                        .thenByDescending { metadataScore(it) }
                        .thenBy { it.id }
                )
            var winner = sorted.first()
            for (duplicate in sorted.drop(1)) {
                winner = mergeBookMetadata(winner, duplicate)
                if (duplicate.id > 0L) {
                    toDeleteIds.add(duplicate.id)
                }
            }
            toUpsert.add(winner)
        }

        return DuplicateCleanupPlan(toUpsert = toUpsert, toDeleteIds = toDeleteIds)
    }

    private fun metadataScore(book: Book): Int {
        var score = 0
        if (book.author.isNotBlank()) score += 2
        if (!book.coverUrl.isNullOrBlank()) score += 3
        if (!book.isbn.isNullOrBlank()) score += 3
        if (!book.workKey.isNullOrBlank()) score += 2
        if (book.bookcaseId != null && book.shelfNumber != null) score += 2
        if (!book.notes.isNullOrBlank()) score += 2
        if (book.publishedYear != null) score += 1
        return score
    }

    private fun authorsCompatible(first: String, second: String): Boolean {
        val a = TextNormalizer.normalizeAuthor(first)
        val b = TextNormalizer.normalizeAuthor(second)
        return a.isEmpty() || b.isEmpty() || a == b || a.contains(b) || b.contains(a)
    }
}
