package com.shelfie.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class BookcaseNamingTest {
    @Test
    fun `nextAvailableCode assigns alphabetic codes A through Z then AA`() {
        assertEquals("A", BookcaseNaming.nextAvailableCode(emptyList()))
        assertEquals("C", BookcaseNaming.nextAvailableCode(listOf("A", "B")))
        assertEquals("B", BookcaseNaming.nextAvailableCode(listOf("A", "C")))
        assertEquals("B", BookcaseNaming.nextAvailableCode(listOf("a")))

        val fullAlphabet = ('A'..'Z').map { it.toString() }
        assertEquals("AA", BookcaseNaming.nextAvailableCode(fullAlphabet))
        assertEquals("AB", BookcaseNaming.nextAvailableCode(fullAlphabet + "AA"))
    }

    @Test
    fun `shelfNumbersTopToBottom orders highest shelf first and shelf 1 at the bottom`() {
        assertEquals(listOf(5, 4, 3, 2, 1), BookcaseNaming.shelfNumbersTopToBottom(5))
        assertEquals(listOf(1), BookcaseNaming.shelfNumbersTopToBottom(0))
        assertEquals((15 downTo 1).toList(), BookcaseNaming.shelfNumbersTopToBottom(25))
    }

    @Test
    fun `formatShelfLocation formats code, optional room name, and shelf number cleanly`() {
        val plain = Bookcase(id = 1L, code = "A", name = "", shelfCount = 5)
        val named = Bookcase(id = 2L, code = "B", name = "Salon", shelfCount = 6)

        assertEquals("A · #3", BookcaseNaming.formatShelfLocation(plain, 3))
        assertEquals("A · Raf 3", BookcaseNaming.formatShelfLocation(plain, 3, shelfPrefix = "Raf"))
        assertEquals("B (Salon) · #2", BookcaseNaming.formatShelfLocation(named, 2))
        assertEquals("B (Salon) · Shelf 2", BookcaseNaming.formatShelfLocation(named, 2, shelfPrefix = "Shelf"))
    }
}
