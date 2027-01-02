package com.shelfie.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class LibrarySelectionTest {
    private val books =
        listOf(
            Book(id = 1L, title = "Book A1", author = "Author", bookcaseId = 10L, shelfNumber = 1),
            Book(id = 2L, title = "Book A2", author = "Author", bookcaseId = 10L, shelfNumber = 2),
            Book(id = 3L, title = "Book B1", author = "Author", bookcaseId = 20L, shelfNumber = 1),
            Book(id = 4L, title = "Unassigned", author = "Author", bookcaseId = null, shelfNumber = null)
        )

    @Test
    fun listViewSelectsAllFilteredBooks() {
        val visible =
            LibrarySelection.visibleSelectableBookIds(
                viewMode = LibraryViewMode.LIST,
                filteredBooks = books,
                activeBookcaseId = 10L
            )
        assertEquals(setOf(1L, 2L, 3L, 4L), visible)
    }

    @Test
    fun shelvesViewSelectsOnlyActiveBookcaseAndUnassigned() {
        val visible =
            LibrarySelection.visibleSelectableBookIds(
                viewMode = LibraryViewMode.SHELVES,
                filteredBooks = books,
                activeBookcaseId = 10L
            )
        assertEquals(setOf(1L, 2L, 4L), visible)
    }

    @Test
    fun shelvesViewWithNullActiveBookcaseSelectsOnlyUnassigned() {
        val visible =
            LibrarySelection.visibleSelectableBookIds(
                viewMode = LibraryViewMode.SHELVES,
                filteredBooks = books,
                activeBookcaseId = null
            )
        assertEquals(setOf(4L), visible)
    }

    @Test
    fun toggleSelectAllSelectsWhenPartialAndClearsWhenAllVisibleSelected() {
        val visible = setOf(1L, 2L, 4L)
        val afterSelect = LibrarySelection.toggleSelectAll(currentSelected = setOf(1L, 3L), visibleIds = visible)
        assertEquals(setOf(1L, 2L, 3L, 4L), afterSelect)

        val afterClear = LibrarySelection.toggleSelectAll(currentSelected = afterSelect, visibleIds = visible)
        assertEquals(setOf(3L), afterClear)
    }
}
