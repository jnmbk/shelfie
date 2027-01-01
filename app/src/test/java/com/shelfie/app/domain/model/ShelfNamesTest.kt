package com.shelfie.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShelfNamesTest {
    private val bookcase = Bookcase(id = 1, code = "A", shelfCount = 4, shelfNames = mapOf(3 to "Bilim Kurgu"))

    @Test
    fun jsonRoundTripPreservesNames() {
        val names = mapOf(1 to "Roman", 3 to "Tarih")
        assertEquals(names, BookcaseNaming.decodeShelfNames(BookcaseNaming.encodeShelfNames(names)))
    }

    @Test
    fun decodeHandlesEmptyAndInvalidJson() {
        assertTrue(BookcaseNaming.decodeShelfNames(null).isEmpty())
        assertTrue(BookcaseNaming.decodeShelfNames("{}").isEmpty())
        assertTrue(BookcaseNaming.decodeShelfNames("not json").isEmpty())
    }

    @Test
    fun sanitizeDropsBlankNamesAndRemovedShelves() {
        val result = BookcaseNaming.sanitizeShelfNames(mapOf(1 to "  ", 2 to " Şiir ", 5 to "Gone"), shelfCount = 3)
        assertEquals(mapOf(2 to "Şiir"), result)
    }

    @Test
    fun shelfTitleAppendsNameWhenPresent() {
        assertEquals("Raf 3 · Bilim Kurgu", BookcaseNaming.formatShelfTitle(bookcase, 3, "Raf"))
        assertEquals("Raf 2", BookcaseNaming.formatShelfTitle(bookcase, 2, "Raf"))
        assertNull(bookcase.shelfName(2))
    }

    @Test
    fun shelfLocationIncludesName() {
        assertEquals("A · #3 · Bilim Kurgu", BookcaseNaming.formatShelfLocation(bookcase, 3))
    }
}
