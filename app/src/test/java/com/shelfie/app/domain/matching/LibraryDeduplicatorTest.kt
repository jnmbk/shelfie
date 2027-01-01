package com.shelfie.app.domain.matching

import com.shelfie.app.domain.model.Book
import com.shelfie.app.domain.model.BookStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryDeduplicatorTest {
    @Test
    fun `finds duplicate wishlist book regardless of casing or Turkish diacritics`() {
        val existing =
            listOf(
                Book(
                    id = 1L,
                    title = "Kürk Mantolu Madonna",
                    author = "Sabahattin Ali",
                    status = BookStatus.WISHLIST
                )
            )

        val duplicateCandidate =
            Book(
                title = "kurk mantolu madonna",
                author = "SABAHATTİN ALİ",
                status = BookStatus.WISHLIST
            )

        val matched = LibraryDeduplicator.findMatchingBook(duplicateCandidate, existing)
        assertNotNull(matched)
        assertEquals(1L, matched?.id)
    }

    @Test
    fun `matches books by normalized ISBN or workKey even if title varies`() {
        val existing =
            listOf(
                Book(
                    id = 10L,
                    title = "İnce Memed 1",
                    author = "Yaşar Kemal",
                    isbn = "9789750807145",
                    workKey = "gr:12345",
                    status = BookStatus.OWNED
                )
            )

        val byIsbn =
            Book(
                title = "Ince Memed",
                author = "Yasar Kemal",
                isbn = "978-975-08-0714-5",
                status = BookStatus.WISHLIST
            )
        assertEquals(10L, LibraryDeduplicator.findMatchingBook(byIsbn, existing)?.id)

        val byWorkKey =
            Book(
                title = "Memed, My Hawk",
                author = "Yaşar Kemal",
                workKey = "gr:12345",
                status = BookStatus.WISHLIST
            )
        assertEquals(10L, LibraryDeduplicator.findMatchingBook(byWorkKey, existing)?.id)
    }

    @Test
    fun `does not match book against itself when editing an existing record`() {
        val existing =
            listOf(
                Book(id = 4L, title = "Tutunamayanlar", author = "Oğuz Atay", status = BookStatus.WISHLIST)
            )

        val editingSame = existing.first().copy(notes = "Alınacak")
        assertNull(LibraryDeduplicator.findMatchingBook(editingSame, existing))
    }

    @Test
    fun `planDuplicateCleanup keeps OWNED over WISHLIST and merges missing metadata`() {
        val books =
            listOf(
                Book(
                    id = 1L,
                    title = "Saatleri Ayarlama Enstitüsü",
                    author = "Ahmet Hamdi Tanpınar",
                    coverUrl = "https://example.com/cover.jpg",
                    status = BookStatus.WISHLIST
                ),
                Book(
                    id = 2L,
                    title = "Saatleri Ayarlama Enstitusu",
                    author = "Ahmet Hamdi Tanpinar",
                    bookcaseId = 1L,
                    shelfNumber = 3,
                    shelfLabel = "A · #3",
                    status = BookStatus.OWNED
                ),
                Book(
                    id = 3L,
                    title = "Saatleri Ayarlama Enstitüsü",
                    author = "Ahmet Hamdi Tanpınar",
                    isbn = "9789759955762",
                    status = BookStatus.WISHLIST
                ),
                Book(
                    id = 4L,
                    title = "Huzur",
                    author = "Ahmet Hamdi Tanpınar",
                    status = BookStatus.OWNED
                )
            )

        val plan = LibraryDeduplicator.planDuplicateCleanup(books)
        assertEquals(1, plan.toUpsert.size)
        val winner = plan.toUpsert.first()
        assertEquals(2L, winner.id)
        assertEquals(BookStatus.OWNED, winner.status)
        assertEquals("https://example.com/cover.jpg", winner.coverUrl)
        assertEquals("9789759955762", winner.isbn)
        assertEquals(1L, winner.bookcaseId)
        assertEquals(3, winner.shelfNumber)
        assertEquals(setOf(1L, 3L), plan.toDeleteIds.toSet())
    }
}
