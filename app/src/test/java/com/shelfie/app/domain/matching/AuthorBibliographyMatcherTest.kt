package com.shelfie.app.domain.matching

import com.shelfie.app.domain.model.Book
import com.shelfie.app.domain.model.BookCandidate
import com.shelfie.app.domain.model.BookStatus
import com.shelfie.app.domain.model.RecognitionSource
import com.shelfie.app.domain.model.RemoteAuthorWork
import com.shelfie.app.domain.model.WorkOwnership
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthorBibliographyMatcherTest {
    @Test
    fun `separates owned wishlist and missing books while deduplicating remote editions`() {
        val localBooks =
            listOf(
                Book(
                    id = 1L,
                    title = "Kürk Mantolu Madonna",
                    author = "Sabahattin Ali",
                    publishedYear = 1943,
                    status = BookStatus.OWNED
                ),
                Book(
                    id = 2L,
                    title = "İçimizdeki Şeytan",
                    author = "Sabahattin Ali",
                    publishedYear = 1940,
                    status = BookStatus.WISHLIST
                )
            )

        val remoteWorks =
            listOf(
                RemoteAuthorWork(
                    workId = "/works/OL1W",
                    authorName = "Sabahattin Ali",
                    title = "Kürk Mantolu Madonna (Roman)",
                    firstPublishYear = 1943
                ),
                RemoteAuthorWork(
                    workId = "/works/OL2W",
                    authorName = "Sabahattin Ali",
                    title = "Kuyucaklı Yusuf",
                    firstPublishYear = 1937
                ),
                RemoteAuthorWork(
                    workId = "gb:dup1",
                    authorName = "Sabahattin Ali",
                    title = "Kuyucaklı Yusuf - Roman",
                    firstPublishYear = 2019,
                    coverUrl = "https://example.com/kuyucakli.jpg"
                ),
                RemoteAuthorWork(
                    workId = "/works/OL3W",
                    authorName = "Sabahattin Ali",
                    title = "İçimizdeki Şeytan",
                    firstPublishYear = 1940
                ),
                RemoteAuthorWork(
                    workId = "/works/OL4W",
                    authorName = "Sabahattin Ali",
                    title = "Sırça Köşk",
                    firstPublishYear = 1947
                )
            )

        val result =
            AuthorBibliographyMatcher.mergeBibliography(
                authorName = "Sabahattin Ali",
                authorBooksInLibrary = localBooks,
                remoteWorks = remoteWorks
            )

        assertEquals(4, result.size)

        val owned = result.filter { it.ownership == WorkOwnership.OWNED }
        val wishlist = result.filter { it.ownership == WorkOwnership.WISHLIST }
        val missing = result.filter { it.ownership == WorkOwnership.MISSING }

        assertEquals(1, owned.size)
        assertEquals("Kürk Mantolu Madonna", owned.first().title)

        assertEquals(1, wishlist.size)
        assertEquals("İçimizdeki Şeytan", wishlist.first().title)

        assertEquals(2, missing.size)
        assertTrue(missing.any { it.title == "Kuyucaklı Yusuf" && it.coverUrl == "https://example.com/kuyucakli.jpg" })
        assertTrue(missing.any { it.title == "Sırça Köşk" })
    }

    @Test
    fun `preserves locally owned books even if absent from remote bibliography`() {
        val localBooks =
            listOf(
                Book(
                    id = 10L,
                    title = "Özel Baskı Antoloji",
                    author = "Sabahattin Ali",
                    status = BookStatus.OWNED
                )
            )

        val result =
            AuthorBibliographyMatcher.mergeBibliography(
                authorName = "Sabahattin Ali",
                authorBooksInLibrary = localBooks,
                remoteWorks = emptyList()
            )

        assertEquals(1, result.size)
        assertEquals(WorkOwnership.OWNED, result.first().ownership)
        assertEquals(10L, result.first().matchedLibraryBookId)
    }

    @Test
    fun `deduplicates candidates across overlapping shelf photos and flags already owned books`() {
        val existingLibrary =
            listOf(
                Book(
                    id = 7L,
                    title = "1984",
                    author = "George Orwell",
                    isbn = "9780451524935",
                    status = BookStatus.OWNED
                )
            )

        val rawCandidates =
            listOf(
                BookCandidate(
                    title = "1984",
                    author = "George Orwell",
                    confidence = 0.72f,
                    source = RecognitionSource.ML_KIT_OCR,
                    sourcePhotoIndex = 0
                ),
                BookCandidate(
                    title = "1984",
                    author = "George Orwell",
                    isbn = "9780451524935",
                    coverUrl = "https://example.com/1984.jpg",
                    confidence = 0.91f,
                    source = RecognitionSource.ML_KIT_OCR,
                    sourcePhotoIndex = 1
                ),
                BookCandidate(
                    title = "Animal Farm",
                    author = "George Orwell",
                    confidence = 0.85f,
                    source = RecognitionSource.GEMINI_VISION,
                    sourcePhotoIndex = 1
                )
            )

        val merged =
            AuthorBibliographyMatcher.deduplicateAndAnnotateCandidates(
                candidates = rawCandidates,
                existingLibraryBooks = existingLibrary
            )

        assertEquals(2, merged.size)

        val book1984 = merged.first { it.title == "1984" }
        assertTrue(book1984.alreadyInLibrary)
        assertFalse(book1984.selected)
        assertEquals("https://example.com/1984.jpg", book1984.coverUrl)

        val animalFarm = merged.first { it.title == "Animal Farm" }
        assertFalse(animalFarm.alreadyInLibrary)
        assertTrue(animalFarm.selected)
    }
}
