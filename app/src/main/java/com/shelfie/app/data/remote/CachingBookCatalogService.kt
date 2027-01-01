package com.shelfie.app.data.remote

import com.shelfie.app.domain.matching.TextNormalizer
import com.shelfie.app.domain.model.CatalogBook
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred

/**
 * Per-scan-session in-memory cache with in-flight request coalescing.
 * Concurrent workers issuing the same normalized catalog or ISBN query share a single upstream
 * network round-trip and reuse the cached result for the remainder of the scan.
 */
class CachingBookCatalogService(private val delegate: BookCatalogService) : BookCatalogService {
    private val searchCache = ConcurrentHashMap<String, CompletableDeferred<List<CatalogBook>>>()
    private val isbnCache = ConcurrentHashMap<String, CompletableDeferred<CatalogBook?>>()

    override suspend fun searchBooks(query: String, authorHint: String?, limit: Int): List<CatalogBook> {
        if (query.isBlank()) return emptyList()
        val key = buildSearchKey(query, authorHint, limit)
        val newDeferred = CompletableDeferred<List<CatalogBook>>()
        val existing = searchCache.putIfAbsent(key, newDeferred)
        if (existing != null) {
            return existing.await()
        }

        return try {
            val result = delegate.searchBooks(query, authorHint, limit)
            newDeferred.complete(result)
            result
        } catch (ce: CancellationException) {
            searchCache.remove(key, newDeferred)
            newDeferred.cancel(ce)
            throw ce
        } catch (t: Throwable) {
            searchCache.remove(key, newDeferred)
            newDeferred.completeExceptionally(t)
            throw t
        }
    }

    override suspend fun searchByIsbn(isbn: String): CatalogBook? {
        val key = TextNormalizer.normalizeIsbn(isbn) ?: return null
        val newDeferred = CompletableDeferred<CatalogBook?>()
        val existing = isbnCache.putIfAbsent(key, newDeferred)
        if (existing != null) {
            return existing.await()
        }

        return try {
            val result = delegate.searchByIsbn(isbn)
            newDeferred.complete(result)
            result
        } catch (ce: CancellationException) {
            isbnCache.remove(key, newDeferred)
            newDeferred.cancel(ce)
            throw ce
        } catch (t: Throwable) {
            isbnCache.remove(key, newDeferred)
            newDeferred.completeExceptionally(t)
            throw t
        }
    }

    override suspend fun fetchAuthorWorks(authorName: String, authorKey: String?): AuthorWorksFetchResult =
        delegate.fetchAuthorWorks(authorName, authorKey)

    private fun buildSearchKey(query: String, authorHint: String?, limit: Int): String =
        "${TextNormalizer.normalize(query)}|${TextNormalizer.normalize(authorHint.orEmpty())}|$limit"
}
