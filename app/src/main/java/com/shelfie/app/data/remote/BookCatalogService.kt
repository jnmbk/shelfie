package com.shelfie.app.data.remote

import com.shelfie.app.domain.matching.AuthorBibliographyMatcher
import com.shelfie.app.domain.matching.TextNormalizer
import com.shelfie.app.domain.model.CatalogBook
import com.shelfie.app.domain.model.RemoteAuthorWork
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

data class AuthorWorksFetchResult(val resolvedAuthorKey: String?, val works: List<RemoteAuthorWork>)

interface BookCatalogService {
    suspend fun searchBooks(query: String, authorHint: String? = null, limit: Int = 8): List<CatalogBook>

    suspend fun searchByIsbn(isbn: String): CatalogBook?

    suspend fun fetchAuthorWorks(authorName: String, authorKey: String? = null): AuthorWorksFetchResult
}

class CombinedBookCatalogService(
    private val openLibraryClient: OpenLibraryClient,
    private val googleBooksClient: GoogleBooksClient,
    private val goodreadsClient: GoodreadsCatalogClient? = null
) : BookCatalogService {
    override suspend fun searchBooks(query: String, authorHint: String?, limit: Int): List<CatalogBook> =
        coroutineScope {
            val goodreadsDeferred =
                async {
                    goodreadsClient?.let { client ->
                        runCancellableCatching { client.searchBooks(query, authorHint, limit) }.getOrDefault(
                            emptyList()
                        )
                    }.orEmpty()
                }
            val openLibraryDeferred =
                async {
                    runCancellableCatching {
                        openLibraryClient.searchBooks(query, authorHint, limit)
                    }.getOrDefault(emptyList())
                }
            val googleBooksDeferred =
                async {
                    runCancellableCatching {
                        googleBooksClient.searchBooks(query, authorHint, limit)
                    }.getOrDefault(emptyList())
                }

            val combined =
                goodreadsDeferred.await() +
                    openLibraryDeferred.await() +
                    googleBooksDeferred.await()
            deduplicateCatalogBooks(combined).take(limit)
        }

    override suspend fun searchByIsbn(isbn: String): CatalogBook? = coroutineScope {
        val openLibraryDeferred =
            async {
                runCancellableCatching { openLibraryClient.searchByIsbn(isbn) }.getOrNull()
            }
        val googleDeferred =
            async {
                runCancellableCatching { googleBooksClient.searchByIsbn(isbn) }.getOrNull()
            }
        val goodreadsDeferred =
            async {
                goodreadsClient?.let { client ->
                    runCancellableCatching { client.searchByIsbn(isbn) }.getOrNull()
                }
            }
        listOfNotNull(
            openLibraryDeferred.await(),
            googleDeferred.await(),
            goodreadsDeferred.await()
        ).reduceOrNull { acc, next -> mergeCatalogBook(acc, next) }
    }

    override suspend fun fetchAuthorWorks(authorName: String, authorKey: String?): AuthorWorksFetchResult =
        coroutineScope {
            val openLibraryDeferred =
                async {
                    runCancellableCatching {
                        openLibraryClient.fetchAuthorWorks(authorName, authorKey)
                    }.getOrDefault(authorKey to emptyList())
                }
            val googleBooksDeferred =
                async {
                    runCancellableCatching {
                        googleBooksClient.fetchAuthorWorks(authorName)
                    }.getOrDefault(emptyList())
                }
            val goodreadsDeferred =
                async {
                    goodreadsClient?.let { client ->
                        runCancellableCatching { client.fetchAuthorWorks(authorName) }.getOrDefault(emptyList())
                    }.orEmpty()
                }

            val (resolvedKey, openLibraryWorks) = openLibraryDeferred.await()
            val googleWorks = googleBooksDeferred.await()
            val goodreadsWorks = goodreadsDeferred.await()
            AuthorWorksFetchResult(
                resolvedAuthorKey = resolvedKey ?: authorKey,
                works = openLibraryWorks + googleWorks + goodreadsWorks
            )
        }

    private fun deduplicateCatalogBooks(books: List<CatalogBook>): List<CatalogBook> {
        val result = mutableListOf<CatalogBook>()
        for (book in books) {
            if (book.title.isBlank()) continue
            val existingIdx =
                result.indexOfFirst { existing ->
                    val isbnA = TextNormalizer.normalizeIsbn(existing.isbn)
                    val isbnB = TextNormalizer.normalizeIsbn(book.isbn)
                    (isbnA != null && isbnA == isbnB) ||
                        (
                            AuthorBibliographyMatcher.titlesMatch(existing.title, book.title) &&
                                authorsCompatible(existing.author, book.author)
                            )
                }
            if (existingIdx >= 0) {
                result[existingIdx] = mergeCatalogBook(result[existingIdx], book)
            } else {
                result.add(book)
            }
        }
        return result
    }

    private fun mergeCatalogBook(first: CatalogBook, second: CatalogBook): CatalogBook = first.copy(
        author = first.author.ifBlank { second.author },
        authorKey = first.authorKey ?: second.authorKey,
        workKey = first.workKey ?: second.workKey,
        isbn = first.isbn ?: second.isbn,
        publishedYear = first.publishedYear ?: second.publishedYear,
        coverUrl = first.coverUrl ?: second.coverUrl,
        description = first.description ?: second.description
    )

    private fun authorsCompatible(first: String, second: String): Boolean {
        val a = TextNormalizer.normalizeAuthor(first)
        val b = TextNormalizer.normalizeAuthor(second)
        return a.isEmpty() || b.isEmpty() || a == b || a.contains(b) || b.contains(a)
    }
}
