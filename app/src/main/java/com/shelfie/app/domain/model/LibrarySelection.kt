package com.shelfie.app.domain.model

/** Pure helpers for multi-selection scoping in the Library screen. */
object LibrarySelection {
    /**
     * Returns the IDs of books currently visible to the user for "Select all":
     * - In [LibraryViewMode.LIST], all filtered books.
     * - In [LibraryViewMode.SHELVES], only filtered books in the active bookcase plus unassigned books
     *   (never books hidden in another bookcase).
     */
    fun visibleSelectableBookIds(
        viewMode: LibraryViewMode,
        filteredBooks: List<Book>,
        activeBookcaseId: Long?
    ): Set<Long> = when (viewMode) {
        LibraryViewMode.LIST -> filteredBooks.mapTo(LinkedHashSet()) { it.id }
        LibraryViewMode.SHELVES ->
            filteredBooks
                .filter { book ->
                    val isUnassigned = book.bookcaseId == null || book.shelfNumber == null
                    isUnassigned || (activeBookcaseId != null && book.bookcaseId == activeBookcaseId)
                }.mapTo(LinkedHashSet()) { it.id }
    }

    /** Toggles all [visibleIds]: selects them all unless every visible book is already selected. */
    fun toggleSelectAll(currentSelected: Set<Long>, visibleIds: Set<Long>): Set<Long> {
        if (visibleIds.isEmpty()) return currentSelected
        return if (visibleIds.all { it in currentSelected }) {
            currentSelected - visibleIds
        } else {
            currentSelected + visibleIds
        }
    }
}
