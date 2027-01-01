package com.shelfie.app.data.repository

import com.shelfie.app.data.local.AuthorWorkCacheDao
import com.shelfie.app.data.local.BookDao
import com.shelfie.app.data.local.BookEntity
import com.shelfie.app.data.local.BookcaseDao
import com.shelfie.app.data.local.BookcaseEntity
import com.shelfie.app.data.local.CachedAuthorWorkEntity
import com.shelfie.app.data.remote.BookCatalogService
import com.shelfie.app.domain.matching.AuthorBibliographyMatcher
import com.shelfie.app.domain.matching.LibraryDeduplicator
import com.shelfie.app.domain.matching.SaveBookOutcomeType
import com.shelfie.app.domain.matching.SaveBookResult
import com.shelfie.app.domain.matching.TextNormalizer
import com.shelfie.app.domain.model.AuthorSummary
import com.shelfie.app.domain.model.AuthorWork
import com.shelfie.app.domain.model.Book
import com.shelfie.app.domain.model.BookStatus
import com.shelfie.app.domain.model.Bookcase
import com.shelfie.app.domain.model.BookcaseNaming
import com.shelfie.app.domain.model.CatalogBook
import com.shelfie.app.domain.model.RemoteAuthorWork
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class AuthorBibliographyLoadResult(
    val works: List<AuthorWork>,
    val resolvedAuthorKey: String?,
    val fromCache: Boolean,
    val remoteFetchFailed: Boolean
)

class LibraryRepository(
    private val bookDao: BookDao,
    private val authorWorkCacheDao: AuthorWorkCacheDao,
    private val catalogService: BookCatalogService,
    private val bookcaseDao: BookcaseDao? = null,
    private val coverColorSampler: com.shelfie.app.data.scanner.BookCoverColorSampler? = null
) {
    private val writeMutex = Mutex()

    fun observeAllBooks(): Flow<List<Book>> = bookDao.observeAllBooks().map { entities ->
        entities.map { it.toDomain() }
    }

    fun observeBookById(bookId: Long): Flow<Book?> = bookDao.observeBookById(bookId).map { entity ->
        entity?.toDomain()
    }

    fun observeAllBookcases(): Flow<List<Bookcase>> = bookcaseDao?.observeAllBookcases()?.map { entities ->
        entities.map { it.toDomain() }
    } ?: kotlinx.coroutines.flow.flowOf(emptyList())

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

    suspend fun getAllBookcasesOnce(): List<Bookcase> =
        bookcaseDao?.getAllBookcasesOnce()?.map { it.toDomain() }.orEmpty()

    suspend fun ensureDefaultBookcaseExists() {
        val dao = bookcaseDao ?: return
        writeMutex.withLock {
            if (dao.getAllBookcasesOnce().isEmpty()) {
                dao.upsert(
                    BookcaseEntity(
                        code = "A",
                        name = "",
                        shelfCount = BookcaseNaming.DEFAULT_SHELF_COUNT,
                        sortOrder = 0
                    )
                )
            }
        }
    }

    /**
     * Merges any pre-existing duplicate rows in the database (preferring OWNED over WISHLIST
     * and keeping the richest metadata).
     */
    suspend fun cleanupDuplicateBooks(): Int = writeMutex.withLock {
        val allBooks = bookDao.getAllBooksOnce().map { it.toDomain() }
        val plan = LibraryDeduplicator.planDuplicateCleanup(allBooks)
        if (plan.toUpsert.isNotEmpty()) {
            bookDao.upsertAll(plan.toUpsert.map { BookEntity.fromDomain(it) })
        }
        if (plan.toDeleteIds.isNotEmpty()) {
            bookDao.deleteByIds(plan.toDeleteIds)
        }
        plan.toDeleteIds.size
    }

    suspend fun saveBook(book: Book): SaveBookResult = writeMutex.withLock {
        saveBookLocked(book)
    }

    suspend fun saveBooks(books: List<Book>): List<Long> = writeMutex.withLock {
        books.map { saveBookLocked(it).bookId }
    }

    private suspend fun saveBookLocked(book: Book): SaveBookResult {
        val normalizedBook = syncShelfLabelWithBookcase(book)
        val allBooks = bookDao.getAllBooksOnce().map { it.toDomain() }
        val existing = LibraryDeduplicator.findMatchingBook(normalizedBook, allBooks)

        if (normalizedBook.id > 0L) {
            // Editing an existing record: block duplicate wishlist transition if another copy exists.
            if (existing != null && normalizedBook.status == BookStatus.WISHLIST) {
                val outcome =
                    if (existing.status == BookStatus.OWNED) {
                        SaveBookOutcomeType.ALREADY_OWNED
                    } else {
                        SaveBookOutcomeType.ALREADY_IN_WISHLIST
                    }
                return SaveBookResult(bookId = existing.id, outcome = outcome)
            }
            val savedId = bookDao.upsert(BookEntity.fromDomain(normalizedBook))
            return SaveBookResult(bookId = savedId, outcome = SaveBookOutcomeType.UPDATED)
        }

        if (existing != null) {
            return when {
                normalizedBook.status == BookStatus.WISHLIST && existing.status == BookStatus.WISHLIST ->
                    SaveBookResult(bookId = existing.id, outcome = SaveBookOutcomeType.ALREADY_IN_WISHLIST)
                normalizedBook.status == BookStatus.WISHLIST && existing.status == BookStatus.OWNED ->
                    SaveBookResult(bookId = existing.id, outcome = SaveBookOutcomeType.ALREADY_OWNED)
                normalizedBook.status == BookStatus.OWNED && existing.status == BookStatus.WISHLIST -> {
                    val upgraded =
                        LibraryDeduplicator
                            .mergeBookMetadata(
                                primary = normalizedBook.copy(id = existing.id, status = BookStatus.OWNED),
                                secondary = existing
                            )
                    val savedId = bookDao.upsert(BookEntity.fromDomain(upgraded))
                    SaveBookResult(bookId = savedId, outcome = SaveBookOutcomeType.UPDATED)
                }
                else ->
                    SaveBookResult(bookId = existing.id, outcome = SaveBookOutcomeType.ALREADY_OWNED)
            }
        }

        val newId = bookDao.upsert(BookEntity.fromDomain(normalizedBook))
        return SaveBookResult(bookId = newId, outcome = SaveBookOutcomeType.SAVED)
    }

    private suspend fun syncShelfLabelWithBookcase(book: Book): Book {
        val caseId = book.bookcaseId
        val shelfNum = book.shelfNumber
        if (caseId == null || shelfNum == null) {
            return book
        }
        val bookcase = bookcaseDao?.getBookcaseById(caseId)?.toDomain() ?: return book
        val formatted = BookcaseNaming.formatShelfLocation(bookcase, shelfNum)
        return book.copy(
            shelfNumber = shelfNum.coerceIn(BookcaseNaming.MIN_SHELF_COUNT, bookcase.shelfCount),
            shelfLabel = formatted
        )
    }

    suspend fun restoreBooks(books: List<Book>) {
        if (books.isEmpty()) return
        writeMutex.withLock {
            bookDao.upsertAll(books.map { BookEntity.fromDomain(it) })
        }
    }

    suspend fun deleteBook(bookId: Long) {
        writeMutex.withLock {
            bookDao.deleteById(bookId)
        }
    }

    suspend fun deleteBooks(bookIds: List<Long>) {
        if (bookIds.isEmpty()) return
        writeMutex.withLock {
            bookDao.deleteByIds(bookIds)
        }
    }

    suspend fun updateBookStatus(bookId: Long, status: BookStatus) {
        writeMutex.withLock {
            bookDao.updateStatus(bookId, status.name)
        }
    }

    suspend fun addBookcase(code: String, name: String, shelfCount: Int): Long {
        val dao = bookcaseDao ?: return 0L
        return writeMutex.withLock {
            val existing = dao.getAllBookcasesOnce()
            val resolvedCode =
                code.trim().uppercase().ifBlank {
                    BookcaseNaming.nextAvailableCode(existing.map { it.code })
                }
            val nextSortOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
            dao.upsert(
                BookcaseEntity.fromDomain(
                    Bookcase(
                        code = resolvedCode,
                        name = name.trim(),
                        shelfCount = shelfCount.coerceIn(
                            BookcaseNaming.MIN_SHELF_COUNT,
                            BookcaseNaming.MAX_SHELF_COUNT
                        ),
                        sortOrder = nextSortOrder
                    )
                )
            )
        }
    }

    suspend fun updateBookcase(bookcase: Bookcase) {
        val dao = bookcaseDao ?: return
        writeMutex.withLock {
            val clamped =
                bookcase.copy(
                    code = bookcase.code.trim().uppercase(),
                    name = bookcase.name.trim(),
                    shelfCount = bookcase.shelfCount.coerceIn(
                        BookcaseNaming.MIN_SHELF_COUNT,
                        BookcaseNaming.MAX_SHELF_COUNT
                    )
                ).let { it.copy(shelfNames = BookcaseNaming.sanitizeShelfNames(it.shelfNames, it.shelfCount)) }
            // Keep books safe: move books from removed upper shelves to "Unassigned" instead of deleting them.
            bookDao.clearShelvesAbove(clamped.id, clamped.shelfCount)
            dao.upsert(BookcaseEntity.fromDomain(clamped))

            // Refresh formatted shelfLabel for books remaining in this bookcase.
            val affected =
                bookDao
                    .getAllBooksOnce()
                    .map { it.toDomain() }
                    .filter { it.bookcaseId == clamped.id && it.shelfNumber != null }
            if (affected.isNotEmpty()) {
                val refreshed =
                    affected.map { book ->
                        val shelfNum = book.shelfNumber!!
                        BookEntity.fromDomain(
                            book.copy(shelfLabel = BookcaseNaming.formatShelfLocation(clamped, shelfNum))
                        )
                    }
                bookDao.upsertAll(refreshed)
            }
        }
    }

    /** Sets (or clears when [name] is blank) the custom name of one shelf and refreshes book labels. */
    suspend fun renameShelf(bookcaseId: Long, shelfNumber: Int, name: String) {
        val dao = bookcaseDao ?: return
        writeMutex.withLock {
            val bookcase = dao.getBookcaseById(bookcaseId)?.toDomain() ?: return@withLock
            val updatedNames = bookcase.shelfNames.toMutableMap()
            val trimmed = name.trim()
            if (trimmed.isBlank()) updatedNames.remove(shelfNumber) else updatedNames[shelfNumber] = trimmed
            val updated = bookcase.copy(shelfNames = updatedNames)
            dao.upsert(BookcaseEntity.fromDomain(updated))
            val affected =
                bookDao
                    .getAllBooksOnce()
                    .map { it.toDomain() }
                    .filter { it.bookcaseId == bookcaseId && it.shelfNumber == shelfNumber }
            if (affected.isNotEmpty()) {
                val label = BookcaseNaming.formatShelfLocation(updated, shelfNumber)
                bookDao.upsertAll(affected.map { BookEntity.fromDomain(it.copy(shelfLabel = label)) })
            }
        }
    }

    /** Downloads covers of books lacking a cached dominant color and stores the result (best effort). */
    suspend fun backfillCoverColors(limit: Int = 10) {
        val sampler = coverColorSampler ?: return
        val pending =
            bookDao
                .getAllBooksOnce()
                .filter { it.coverColorRgb == null && !it.coverUrl.isNullOrBlank() }
                .take(limit)
        if (pending.isEmpty()) return
        val colors = sampler.fetchCoverColors(pending.mapNotNull { it.coverUrl }, maxConcurrentFetch = limit)
        for (entity in pending) {
            val rgb = colors[entity.coverUrl] ?: continue
            bookDao.updateCoverColor(entity.id, rgb)
        }
    }

    suspend fun deleteBookcase(bookcaseId: Long) {
        val dao = bookcaseDao ?: return
        writeMutex.withLock {
            // Never delete the books themselves — only clear their bookcase/shelf assignment.
            bookDao.clearBookcaseAssignments(bookcaseId)
            dao.deleteById(bookcaseId)
        }
    }

    suspend fun assignBooksToShelf(bookIds: List<Long>, bookcase: Bookcase?, shelfNumber: Int?) {
        if (bookIds.isEmpty()) return
        writeMutex.withLock {
            if (bookcase == null || shelfNumber == null) {
                bookDao.assignShelfToBooks(
                    bookIds = bookIds,
                    bookcaseId = null,
                    shelfNumber = null,
                    shelfLabel = null
                )
            } else {
                val clampedShelf = shelfNumber.coerceIn(BookcaseNaming.MIN_SHELF_COUNT, bookcase.shelfCount)
                val label = BookcaseNaming.formatShelfLocation(bookcase, clampedShelf)
                bookDao.assignShelfToBooks(
                    bookIds = bookIds,
                    bookcaseId = bookcase.id,
                    shelfNumber = clampedShelf,
                    shelfLabel = label
                )
            }
        }
    }

    suspend fun searchCatalog(query: String, authorHint: String? = null): List<CatalogBook> =
        catalogService.searchBooks(query = query, authorHint = authorHint)

    suspend fun addAuthorWorkToLibrary(
        work: AuthorWork,
        status: BookStatus,
        shelfLabel: String? = null
    ): SaveBookResult = writeMutex.withLock {
        val existingId = work.matchedLibraryBookId
        if (existingId != null) {
            val allBooks = bookDao.getAllBooksOnce().map { it.toDomain() }
            val existing = allBooks.firstOrNull { it.id == existingId }
            if (existing != null) {
                if (status == BookStatus.WISHLIST && existing.status == BookStatus.WISHLIST) {
                    return@withLock SaveBookResult(existingId, SaveBookOutcomeType.ALREADY_IN_WISHLIST)
                }
                if (status == BookStatus.WISHLIST && existing.status == BookStatus.OWNED) {
                    return@withLock SaveBookResult(existingId, SaveBookOutcomeType.ALREADY_OWNED)
                }
                bookDao.updateStatus(existingId, status.name)
                return@withLock SaveBookResult(existingId, SaveBookOutcomeType.UPDATED)
            }
        }
        saveBookLocked(
            Book(
                title = work.title,
                author = work.authorName,
                authorKey = work.authorKey,
                workKey = work.workId.takeIf { it.isNotBlank() },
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
