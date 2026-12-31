package com.shelfie.app.domain.matching

import com.shelfie.app.domain.model.AuthorWork
import com.shelfie.app.domain.model.Book
import com.shelfie.app.domain.model.BookCandidate
import com.shelfie.app.domain.model.BookStatus
import com.shelfie.app.domain.model.RemoteAuthorWork
import com.shelfie.app.domain.model.WorkOwnership
import kotlin.math.max
import kotlin.math.min

object AuthorBibliographyMatcher {
    /**
     * Reconciles a remote author catalog against the user's local library books,
     * deduplicating editions and classifying each work as OWNED, WISHLIST, or MISSING.
     */
    fun mergeBibliography(
        authorName: String,
        authorBooksInLibrary: List<Book>,
        remoteWorks: List<RemoteAuthorWork>
    ): List<AuthorWork> {
        val deduplicatedRemote = deduplicateRemoteWorks(remoteWorks)
        val matchedLocalBookIds = mutableSetOf<Long>()

        val reconciled =
            deduplicatedRemote.map { remote ->
                val matchedLocal = findBestLocalMatch(remote, authorBooksInLibrary)
                if (matchedLocal != null) {
                    matchedLocalBookIds.add(matchedLocal.id)
                    val ownership =
                        when (matchedLocal.status) {
                            BookStatus.OWNED -> WorkOwnership.OWNED
                            BookStatus.WISHLIST -> WorkOwnership.WISHLIST
                        }
                    AuthorWork(
                        workId = remote.workId,
                        authorName = remote.authorName.ifBlank { authorName },
                        authorKey = remote.authorKey ?: matchedLocal.authorKey,
                        title = matchedLocal.title.ifBlank { remote.title },
                        firstPublishYear = matchedLocal.publishedYear ?: remote.firstPublishYear,
                        coverUrl = matchedLocal.coverUrl ?: remote.coverUrl,
                        isbn = matchedLocal.isbn ?: remote.isbn,
                        language = remote.language,
                        description = matchedLocal.description ?: remote.description,
                        ownership = ownership,
                        matchedLibraryBookId = matchedLocal.id
                    )
                } else {
                    AuthorWork(
                        workId = remote.workId,
                        authorName = remote.authorName.ifBlank { authorName },
                        authorKey = remote.authorKey,
                        title = remote.title,
                        firstPublishYear = remote.firstPublishYear,
                        coverUrl = remote.coverUrl,
                        isbn = remote.isbn,
                        language = remote.language,
                        description = remote.description,
                        ownership = WorkOwnership.MISSING,
                        matchedLibraryBookId = null
                    )
                }
            }

        val unmatchedLocalWorks =
            authorBooksInLibrary
                .filter { it.id !in matchedLocalBookIds }
                .map { local ->
                    AuthorWork(
                        workId = local.workKey ?: "local-${local.id}",
                        authorName = local.author.ifBlank { authorName },
                        authorKey = local.authorKey,
                        title = local.title,
                        firstPublishYear = local.publishedYear,
                        coverUrl = local.coverUrl,
                        isbn = local.isbn,
                        description = local.description,
                        ownership =
                        when (local.status) {
                            BookStatus.OWNED -> WorkOwnership.OWNED
                            BookStatus.WISHLIST -> WorkOwnership.WISHLIST
                        },
                        matchedLibraryBookId = local.id
                    )
                }

        return (reconciled + unmatchedLocalWorks)
            .sortedWith(
                compareBy<AuthorWork> { ownershipRank(it.ownership) }
                    .thenBy { it.firstPublishYear ?: Int.MAX_VALUE }
                    .thenBy { TextNormalizer.normalizeTitle(it.title) }
            )
    }

    /**
     * Deduplicates detected book candidates across multiple bookshelf photos and flags
     * books that are already present in the user's library.
     */
    fun deduplicateAndAnnotateCandidates(
        candidates: List<BookCandidate>,
        existingLibraryBooks: List<Book>
    ): List<BookCandidate> {
        val merged = mutableListOf<BookCandidate>()

        for (candidate in candidates) {
            if (candidate.title.isBlank()) continue
            val existingIndex = merged.indexOfFirst { isSameCandidate(it, candidate) }
            if (existingIndex >= 0) {
                merged[existingIndex] = pickRicherCandidate(merged[existingIndex], candidate)
            } else {
                merged.add(candidate)
            }
        }

        val ownedBooks = existingLibraryBooks.filter { it.status == BookStatus.OWNED }
        return merged.map { candidate ->
            val inLibrary = ownedBooks.any { book -> isCandidateMatchingBook(candidate, book) }
            candidate.copy(
                alreadyInLibrary = inLibrary,
                selected = !inLibrary
            )
        }
    }

    fun titlesMatch(firstTitle: String, secondTitle: String): Boolean {
        val normA = TextNormalizer.normalizeTitle(firstTitle)
        val normB = TextNormalizer.normalizeTitle(secondTitle)
        if (normA.isEmpty() || normB.isEmpty()) return false
        if (normA == normB) return true

        val fullA = TextNormalizer.normalize(firstTitle)
        val fullB = TextNormalizer.normalize(secondTitle)
        if (fullA == fullB) return true

        val tokensA = TextNormalizer.significantTokens(firstTitle)
        val tokensB = TextNormalizer.significantTokens(secondTitle)
        if (tokensA.isEmpty() || tokensB.isEmpty()) return false

        val intersectionSize = tokensA.intersect(tokensB).size
        val unionSize = tokensA.union(tokensB).size
        val jaccard = intersectionSize.toDouble() / unionSize.toDouble()
        if (jaccard >= 0.78) return true

        val smallerSize = min(tokensA.size, tokensB.size)
        val largerSize = max(tokensA.size, tokensB.size)
        val containment = intersectionSize.toDouble() / smallerSize.toDouble()
        return smallerSize >= 2 && largerSize <= smallerSize + 2 && containment == 1.0
    }

    private fun deduplicateRemoteWorks(works: List<RemoteAuthorWork>): List<RemoteAuthorWork> {
        val deduplicated = mutableListOf<RemoteAuthorWork>()
        for (work in works) {
            if (work.title.isBlank()) continue
            val existingIndex =
                deduplicated.indexOfFirst { existing ->
                    (existing.workId.isNotBlank() && existing.workId == work.workId) ||
                        titlesMatch(existing.title, work.title)
                }
            if (existingIndex >= 0) {
                deduplicated[existingIndex] = mergeRemoteWork(deduplicated[existingIndex], work)
            } else {
                deduplicated.add(work)
            }
        }
        return deduplicated
    }

    private fun mergeRemoteWork(first: RemoteAuthorWork, second: RemoteAuthorWork): RemoteAuthorWork {
        val preferredTitle = if (first.title.length <= second.title.length) first.title else second.title
        val earliestYear = listOfNotNull(first.firstPublishYear, second.firstPublishYear).minOrNull()
        return first.copy(
            title = preferredTitle,
            authorKey = first.authorKey ?: second.authorKey,
            firstPublishYear = earliestYear,
            coverUrl = first.coverUrl ?: second.coverUrl,
            isbn = first.isbn ?: second.isbn,
            language = first.language ?: second.language,
            description = first.description ?: second.description
        )
    }

    private fun findBestLocalMatch(remote: RemoteAuthorWork, localBooks: List<Book>): Book? {
        val remoteIsbn = TextNormalizer.normalizeIsbn(remote.isbn)
        return localBooks.firstOrNull { local ->
            val workKeyMatch =
                !local.workKey.isNullOrBlank() &&
                    remote.workId.isNotBlank() &&
                    local.workKey == remote.workId
            val isbnMatch =
                remoteIsbn != null &&
                    TextNormalizer.normalizeIsbn(local.isbn) == remoteIsbn
            workKeyMatch || isbnMatch || titlesMatch(remote.title, local.title)
        }
    }

    private fun isSameCandidate(first: BookCandidate, second: BookCandidate): Boolean {
        val firstIsbn = TextNormalizer.normalizeIsbn(first.isbn)
        val secondIsbn = TextNormalizer.normalizeIsbn(second.isbn)
        if (firstIsbn != null && firstIsbn == secondIsbn) return true
        if (!first.workKey.isNullOrBlank() && first.workKey == second.workKey) return true

        val titlesEqual = titlesMatch(first.title, second.title)
        if (!titlesEqual) return false

        val normAuthorA = TextNormalizer.normalizeAuthor(first.author)
        val normAuthorB = TextNormalizer.normalizeAuthor(second.author)
        return normAuthorA.isEmpty() ||
            normAuthorB.isEmpty() ||
            normAuthorA == normAuthorB ||
            normAuthorA.contains(normAuthorB) ||
            normAuthorB.contains(normAuthorA)
    }

    private fun pickRicherCandidate(first: BookCandidate, second: BookCandidate): BookCandidate {
        val primary = if (candidateScore(second) > candidateScore(first)) second else first
        val secondary = if (primary === first) second else first
        val bestColorScore = listOfNotNull(first.colorMatchScore, second.colorMatchScore).maxOrNull()
        return primary.copy(
            author = primary.author.ifBlank { secondary.author },
            authorKey = primary.authorKey ?: secondary.authorKey,
            workKey = primary.workKey ?: secondary.workKey,
            isbn = primary.isbn ?: secondary.isbn,
            publishedYear = primary.publishedYear ?: secondary.publishedYear,
            coverUrl = primary.coverUrl ?: secondary.coverUrl,
            description = primary.description ?: secondary.description,
            confidence = max(first.confidence, second.confidence),
            colorMatchScore = bestColorScore
        )
    }

    private fun candidateScore(candidate: BookCandidate): Int {
        var score = (candidate.confidence * 100).toInt()
        if (!candidate.coverUrl.isNullOrBlank()) score += 20
        if (!candidate.isbn.isNullOrBlank()) score += 15
        if (!candidate.workKey.isNullOrBlank()) score += 15
        if (candidate.author.isNotBlank()) score += 15
        if (candidate.publishedYear != null) score += 5
        return score
    }

    private fun isCandidateMatchingBook(candidate: BookCandidate, book: Book): Boolean {
        val candIsbn = TextNormalizer.normalizeIsbn(candidate.isbn)
        val bookIsbn = TextNormalizer.normalizeIsbn(book.isbn)
        if (candIsbn != null && candIsbn == bookIsbn) return true
        if (!candidate.workKey.isNullOrBlank() && candidate.workKey == book.workKey) return true
        if (!titlesMatch(candidate.title, book.title)) return false

        val candAuthor = TextNormalizer.normalizeAuthor(candidate.author)
        val bookAuthor = TextNormalizer.normalizeAuthor(book.author)
        return candAuthor.isEmpty() ||
            bookAuthor.isEmpty() ||
            candAuthor == bookAuthor ||
            candAuthor.contains(bookAuthor) ||
            bookAuthor.contains(candAuthor)
    }

    private fun ownershipRank(ownership: WorkOwnership): Int = when (ownership) {
        WorkOwnership.OWNED -> 0
        WorkOwnership.WISHLIST -> 1
        WorkOwnership.MISSING -> 2
    }
}
