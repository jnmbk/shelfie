package com.shelfie.app.data.repository

import com.shelfie.app.data.local.AuthorWorkCacheDao
import com.shelfie.app.data.local.BookDao
import com.shelfie.app.data.local.BookEntity
import com.shelfie.app.data.local.CachedAuthorWorkEntity
import com.shelfie.app.data.remote.BookCatalogService
import com.shelfie.app.domain.matching.AuthorBibliographyMatcher
import com.shelfie.app.domain.matching.TextNormalizer
import com.shelfie.app.domain.model.AuthorSummary
import com.shelfie.app.domain.model.AuthorWork
import com.shelfie.app.domain.model.Book
import com.shelfie.app.domain.model.BookStatus
import com.shelfie.app.domain.model.CatalogBook
import com.shelfie.app.domain.model.RemoteAuthorWork
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class AuthorBibliographyLoadResult(
    val works: List<AuthorWork>,
    val resolvedAuthorKey: String?,
    val fromCache: Boolean,
    val remoteFetchFailed: Boolean
)

class LibraryRepository(
    private val bookDao: BookDao,
    private val authorWorkCacheDao: AuthorWorkCacheDao,
    private val catalogService: BookCatalogService
) {
    fun observeAllBooks(): Flow<List<Book>> = bookDao.observeAllBooks().map { entities ->
        entities.map { it.toDomain() }
    }

    fun observeBookById(bookId: Long): Flow<Book?> = bookDao.observeBookById(bookId).map { entity ->
        entity?.toDomain()
    }

    fun observeBooksForAuthor(authorName: String): Flow<List<Book>> {
        val normalized = TextNormalizer.normalizeAuthor(authorName)
        return bookDao.observeBooksByNormalizedAuthor(normalized).map { entities ->
            entities.map { it.toDomain() }
        }
    }

    fun observeAuthorSummaries(): Flow<List<AuthorSummary>> = observeAllBooks().map { books ->
        books
            .filter { it.author.isNotBlank() }
            .groupBy { TextNormalizer.normalizeAuthor(it.author) }
            .filterKeys { it.isNotBlank() }
            .map { (normalizedKey, group) ->
                val displayName =
                    group
                        .groupingBy { it.author.trim() }
                        .eachCount()
                        .maxByOrNull { it.value }
                        ?.key
                        ?: group.first().author
                AuthorSummary(
                    name = displayName,
                    normalizedKey = normalizedKey,
                    authorKey = group.firstNotNullOfOrNull { it.authorKey },
                    ownedCount = group.count { it.status == BookStatus.OWNED },
                    wishlistCount = group.count { it.status == BookStatus.WISHLIST },
                    sampleCoverUrls = group.mapNotNull { it.coverUrl }.distinct().take(3)
                )
            }.sortedWith(
                compareByDescending<AuthorSummary> { it.ownedCount }
                    .thenBy { it.normalizedKey }
            )
    }

    suspend fun getAllBooksOnce(): List<Book> = bookDao.getAllBooksOnce().map { it.toDomain() }

    suspend fun saveBook(book: Book): Long = bookDao.upsert(BookEntity.fromDomain(book))

    suspend fun saveBooks(books: List<Book>): List<Long> = bookDao.upsertAll(books.map { BookEntity.fromDomain(it) })

    suspend fun deleteBook(bookId: Long) {
        bookDao.deleteById(bookId)
    }

    suspend fun updateBookStatus(bookId: Long, status: BookStatus) {
        bookDao.updateStatus(bookId, status.name)
    }

    suspend fun searchCatalog(query: String, authorHint: String? = null): List<CatalogBook> =
        catalogService.searchBooks(query = query, authorHint = authorHint)

    suspend fun addAuthorWorkToLibrary(work: AuthorWork, status: BookStatus, shelfLabel: String? = null): Long {
        val existingId = work.matchedLibraryBookId
        if (existingId != null) {
            bookDao.updateStatus(existingId, status.name)
            return existingId
        }
        return saveBook(
            Book(
                title = work.title,
                author = work.authorName,
                authorKey = work.authorKey,
                workKey = work.workId.takeIf { it.startsWith("/works/") },
                isbn = work.isbn,
                publishedYear = work.firstPublishYear,
                coverUrl = work.coverUrl,
                description = work.description,
                shelfLabel = shelfLabel,
                status = status
            )
        )
    }

    suspend fun loadAuthorBibliography(
        authorName: String,
        authorKey: String? = null,
        forceRefresh: Boolean = false
    ): AuthorBibliographyLoadResult {
        val normalizedAuthor = TextNormalizer.normalizeAuthor(authorName)
        val localBooks = bookDao.getBooksByNormalizedAuthorOnce(normalizedAuthor).map { it.toDomain() }
        val effectiveAuthorKey = authorKey ?: localBooks.firstNotNullOfOrNull { it.authorKey }

        val cachedEntities = authorWorkCacheDao.getWorksForAuthor(normalizedAuthor)
        val now = System.currentTimeMillis()
        val cacheFresh =
            cachedEntities.isNotEmpty() &&
                (now - cachedEntities.first().cachedAtEpochMillis) < CACHE_TTL_MILLIS

        if (!forceRefresh && cacheFresh) {
            val cachedRemote = cachedEntities.map { it.toRemoteWork() }
            return AuthorBibliographyLoadResult(
                works = AuthorBibliographyMatcher.mergeBibliography(authorName, localBooks, cachedRemote),
                resolvedAuthorKey = effectiveAuthorKey ?: cachedEntities.firstNotNullOfOrNull { it.authorKey },
                fromCache = true,
                remoteFetchFailed = false
            )
        }

        val fetchOutcome =
            runCatching {
                catalogService.fetchAuthorWorks(authorName = authorName, authorKey = effectiveAuthorKey)
            }

        val remoteResult = fetchOutcome.getOrNull()
        val remoteWorks: List<RemoteAuthorWork>
        var resolvedKey = effectiveAuthorKey
        var fromCache = false
        var remoteFailed = false

        if (remoteResult != null && remoteResult.works.isNotEmpty()) {
            remoteWorks = remoteResult.works
            resolvedKey = remoteResult.resolvedAuthorKey ?: effectiveAuthorKey
            if (!resolvedKey.isNullOrBlank()) {
                bookDao.backfillAuthorKey(normalizedAuthor, resolvedKey)
            }
            authorWorkCacheDao.clearAuthor(normalizedAuthor)
            val distinctEntities =
                remoteWorks
                    .distinctBy { it.workId }
                    .map { CachedAuthorWorkEntity.fromRemoteWork(normalizedAuthor, it, now) }
            authorWorkCacheDao.insertAll(distinctEntities)
        } else if (cachedEntities.isNotEmpty()) {
            remoteWorks = cachedEntities.map { it.toRemoteWork() }
            fromCache = true
            remoteFailed = fetchOutcome.isFailure
        } else {
            remoteWorks = emptyList()
            remoteFailed = fetchOutcome.isFailure
        }

        val merged = AuthorBibliographyMatcher.mergeBibliography(authorName, localBooks, remoteWorks)
        return AuthorBibliographyLoadResult(
            works = merged,
            resolvedAuthorKey = resolvedKey,
            fromCache = fromCache,
            remoteFetchFailed = remoteFailed
        )
    }

    companion object {
        private const val CACHE_TTL_MILLIS = 1000L * 60L * 60L * 24L * 3L
    }
}
