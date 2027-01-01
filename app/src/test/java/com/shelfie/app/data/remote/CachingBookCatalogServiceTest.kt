package com.shelfie.app.data.remote

import com.shelfie.app.domain.model.CatalogBook
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CachingBookCatalogServiceTest {
    @Test
    fun `coalesces concurrent identical normalized queries into a single upstream request`() = runBlocking {
        val searchCalls = AtomicInteger(0)
        val isbnCalls = AtomicInteger(0)

        val fakeDelegate =
            object : BookCatalogService {
                override suspend fun searchBooks(query: String, authorHint: String?, limit: Int): List<CatalogBook> {
                    searchCalls.incrementAndGet()
                    delay(40)
                    return listOf(CatalogBook(title = "Kürk Mantolu Madonna", author = "Sabahattin Ali"))
                }

                override suspend fun searchByIsbn(isbn: String): CatalogBook? {
                    isbnCalls.incrementAndGet()
                    delay(30)
                    return CatalogBook(title = "İnce Memed", author = "Yaşar Kemal", isbn = "9789750807145")
                }

                override suspend fun fetchAuthorWorks(authorName: String, authorKey: String?): AuthorWorksFetchResult =
                    AuthorWorksFetchResult(authorKey, emptyList())
            }

        val cached = CachingBookCatalogService(fakeDelegate)

        // Launch 4 concurrent calls with different casing and Turkish diacritics
        val results =
            listOf(
                async(Dispatchers.Default) { cached.searchBooks("Kürk Mantolu Madonna", "Sabahattin Ali", 8) },
                async(Dispatchers.Default) { cached.searchBooks("kurk mantolu madonna", "sabahattin ali", 8) },
                async(Dispatchers.Default) { cached.searchBooks("KÜRK MANTOLU MADONNA", "SABAHATTİN ALİ", 8) },
                async(Dispatchers.Default) { cached.searchBooks("  Kürk Mantolu Madonna ", "Sabahattin Ali", 8) }
            ).awaitAll()

        assertEquals(1, searchCalls.get())
        assertTrue(results.all { it.size == 1 && it.first().title == "Kürk Mantolu Madonna" })

        // Subsequent sequential lookup hits cache without touching upstream
        val cachedAgain = cached.searchBooks("kurk mantolu madonna", "sabahattin ali", 8)
        assertEquals(1, searchCalls.get())
        assertEquals("Kürk Mantolu Madonna", cachedAgain.first().title)

        // Concurrent ISBN lookups with hyphens vs plain digits share one upstream call
        val isbnResults =
            listOf(
                async(Dispatchers.Default) { cached.searchByIsbn("978-975-08-0714-5") },
                async(Dispatchers.Default) { cached.searchByIsbn("9789750807145") }
            ).awaitAll()
        assertEquals(1, isbnCalls.get())
        assertEquals("İnce Memed", isbnResults.first()?.title)
        assertEquals("İnce Memed", isbnResults.last()?.title)
    }

    @Test
    fun `CatalogRateLimitBus notifies listeners only for catalog hosts`() {
        val bus = CatalogRateLimitBus()
        val rateLimitedHosts = mutableListOf<String>()
        val succeededHosts = mutableListOf<String>()
        val listener =
            object : CatalogRateLimitListener {
                override fun onCatalogRateLimited(host: String) {
                    rateLimitedHosts += host
                }

                override fun onCatalogRequestSucceeded(host: String) {
                    succeededHosts += host
                }
            }

        bus.register(listener)
        bus.notifyRateLimited("www.googleapis.com")
        bus.notifyRateLimited("www.goodreads.com")
        bus.notifyRateLimited("example.com")
        bus.notifySuccess("openlibrary.org")
        bus.notifySuccess("example.com")

        assertEquals(listOf("www.googleapis.com", "www.goodreads.com"), rateLimitedHosts)
        assertEquals(listOf("openlibrary.org"), succeededHosts)
        assertTrue(CatalogRateLimitBus.isCatalogHost("openlibrary.org"))
        assertFalse(CatalogRateLimitBus.isCatalogHost("example.com"))

        bus.unregister(listener)
        bus.notifyRateLimited("www.googleapis.com")
        assertEquals(2, rateLimitedHosts.size)
    }
}
