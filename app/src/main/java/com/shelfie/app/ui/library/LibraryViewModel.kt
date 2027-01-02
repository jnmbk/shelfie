package com.shelfie.app.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shelfie.app.data.local.UserPreferencesRepository
import com.shelfie.app.data.repository.LibraryRepository
import com.shelfie.app.domain.matching.SaveBookOutcomeType
import com.shelfie.app.domain.matching.TextNormalizer
import com.shelfie.app.domain.model.Book
import com.shelfie.app.domain.model.BookStatus
import com.shelfie.app.domain.model.Bookcase
import com.shelfie.app.domain.model.BookcaseNaming
import com.shelfie.app.domain.model.CatalogBook
import com.shelfie.app.domain.model.LibraryViewMode
import com.shelfie.app.domain.model.ShelfViewStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryFilter {
    ALL,
    OWNED,
    WISHLIST
}

enum class LibrarySort {
    RECENT,
    TITLE,
    AUTHOR
}

sealed interface LibraryFeedbackEvent {
    data class AlreadyInWishlist(val title: String) : LibraryFeedbackEvent

    data class AlreadyOwned(val title: String) : LibraryFeedbackEvent

    data class BooksDeleted(val deletedBooks: List<Book>) : LibraryFeedbackEvent

    data class MovedToShelf(val count: Int, val destinationLabel: String?) : LibraryFeedbackEvent

    data class BookcaseDeleted(val label: String) : LibraryFeedbackEvent
}

data class LibraryUiState(
    val books: List<Book> = emptyList(),
    val filteredBooks: List<Book> = emptyList(),
    val bookcases: List<Bookcase> = emptyList(),
    val selectedBookcaseId: Long? = null,
    val ownedCount: Int = 0,
    val wishlistCount: Int = 0,
    val searchQuery: String = "",
    val filter: LibraryFilter = LibraryFilter.ALL,
    val sort: LibrarySort = LibrarySort.RECENT,
    val viewMode: LibraryViewMode = LibraryViewMode.SHELVES,
    val shelvesViewStyle: ShelfViewStyle = ShelfViewStyle.SPINE,
    val defaultShelfLabel: String = "",
    val catalogResults: List<CatalogBook> = emptyList(),
    val isSearchingCatalog: Boolean = false,
    val feedbackEvent: LibraryFeedbackEvent? = null
)

private data class LibraryControlState(
    val searchQuery: String,
    val filter: LibraryFilter,
    val sort: LibrarySort,
    val viewMode: LibraryViewMode,
    val selectedBookcaseId: Long?,
    val feedbackEvent: LibraryFeedbackEvent?
)

class LibraryViewModel(
    private val repository: LibraryRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {
    private val searchQuery = MutableStateFlow("")
    private val filter = MutableStateFlow(LibraryFilter.ALL)
    private val sort = MutableStateFlow(LibrarySort.RECENT)
    private val viewMode = MutableStateFlow(LibraryViewMode.SHELVES)
    private val selectedBookcaseId = MutableStateFlow<Long?>(null)
    private val catalogResults = MutableStateFlow<List<CatalogBook>>(emptyList())
    private val isSearchingCatalog = MutableStateFlow(false)
    private val feedbackEvent = MutableStateFlow<LibraryFeedbackEvent?>(null)

    init {
        viewModelScope.launch {
            repository.ensureDefaultBookcaseExists()
            repository.cleanupDuplicateBooks()
        }
    }

    private val queryFilterSortFlow =
        combine(searchQuery, filter, sort) { query, selectedFilter, selectedSort ->
            Triple(query, selectedFilter, selectedSort)
        }

    private val filterControlsFlow =
        combine(
            queryFilterSortFlow,
            viewMode,
            selectedBookcaseId,
            feedbackEvent
        ) { (query, selectedFilter, selectedSort), mode, bookcaseId, event ->
            LibraryControlState(
                searchQuery = query,
                filter = selectedFilter,
                sort = selectedSort,
                viewMode = mode,
                selectedBookcaseId = bookcaseId,
                feedbackEvent = event
            )
        }

    private val catalogSearchFlow =
        combine(catalogResults, isSearchingCatalog) { results, searching ->
            results to searching
        }

    val uiState: StateFlow<LibraryUiState> =
        combine(
            repository.observeAllBooks(),
            repository.observeAllBookcases(),
            preferencesRepository.preferencesFlow,
            filterControlsFlow,
            catalogSearchFlow
        ) { allBooks, bookcases, prefs, controls, catalogState ->
            val (results, searching) = catalogState
            val normalizedQuery = TextNormalizer.normalize(controls.searchQuery)
            val bookcaseMap = bookcases.associateBy { it.id }

            val filtered =
                allBooks
                    .filter { book ->
                        when (controls.filter) {
                            LibraryFilter.ALL -> true
                            LibraryFilter.OWNED -> book.status == BookStatus.OWNED
                            LibraryFilter.WISHLIST -> book.status == BookStatus.WISHLIST
                        }
                    }.filter { book ->
                        if (normalizedQuery.isBlank()) {
                            true
                        } else {
                            val bookcaseName = book.bookcaseId?.let { bookcaseMap[it]?.displayLabel }.orEmpty()
                            TextNormalizer.normalize(book.title).contains(normalizedQuery) ||
                                TextNormalizer.normalize(book.author).contains(normalizedQuery) ||
                                TextNormalizer.normalize(book.shelfLabel.orEmpty()).contains(normalizedQuery) ||
                                TextNormalizer.normalize(bookcaseName).contains(normalizedQuery) ||
                                book.isbn.orEmpty().contains(controls.searchQuery.trim(), ignoreCase = true)
                        }
                    }

            val sorted =
                when (controls.sort) {
                    LibrarySort.RECENT -> filtered.sortedByDescending { it.addedAtEpochMillis }
                    LibrarySort.TITLE -> filtered.sortedBy { TextNormalizer.normalizeTitle(it.title) }
                    LibrarySort.AUTHOR ->
                        filtered.sortedWith(
                            compareBy<Book> { TextNormalizer.normalizeAuthor(it.author) }
                                .thenBy { TextNormalizer.normalizeTitle(it.title) }
                        )
                }

            val ownedBooks = allBooks.filter { it.status == BookStatus.OWNED }

            val resolvedBookcaseId =
                controls.selectedBookcaseId?.takeIf { id -> bookcases.any { it.id == id } }
                    ?: bookcases.firstOrNull()?.id

            LibraryUiState(
                books = allBooks,
                filteredBooks = sorted,
                bookcases = bookcases,
                selectedBookcaseId = resolvedBookcaseId,
                ownedCount = ownedBooks.size,
                wishlistCount = allBooks.count { it.status == BookStatus.WISHLIST },
                searchQuery = controls.searchQuery,
                filter = controls.filter,
                sort = controls.sort,
                viewMode = controls.viewMode,
                shelvesViewStyle = prefs.shelvesViewStyle,
                defaultShelfLabel = prefs.defaultShelfLabel,
                catalogResults = results,
                isSearchingCatalog = searching,
                feedbackEvent = controls.feedbackEvent
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = LibraryUiState()
        )

    init {
        // Lazily cache each cover's dominant color (used for spines) without blocking the UI.
        viewModelScope.launch {
            repository
                .observeAllBooks()
                .map { books -> books.count { it.coverColorRgb == null && !it.coverUrl.isNullOrBlank() } }
                .distinctUntilChanged()
                .collect { pending ->
                    if (pending > 0) runCatching { repository.backfillCoverColors() }
                }
        }
    }

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun onFilterChange(selected: LibraryFilter) {
        filter.value = selected
    }

    fun onSortChange(selected: LibrarySort) {
        sort.value = selected
    }

    fun onViewModeChange(mode: LibraryViewMode) {
        viewMode.value = mode
    }

    fun onShelvesViewStyleChange(style: ShelfViewStyle) {
        viewModelScope.launch {
            preferencesRepository.setShelvesViewStyle(style)
        }
    }

    fun renameShelf(bookcaseId: Long, shelfNumber: Int, name: String) {
        viewModelScope.launch {
            repository.renameShelf(bookcaseId, shelfNumber, name)
        }
    }

    fun selectBookcase(bookcaseId: Long) {
        selectedBookcaseId.value = bookcaseId
    }

    fun searchOnlineCatalog(query: String) {
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            catalogResults.value = emptyList()
            return
        }
        viewModelScope.launch {
            isSearchingCatalog.value = true
            val found = runCatching { repository.searchCatalog(trimmed) }.getOrDefault(emptyList())
            catalogResults.value = found
            isSearchingCatalog.value = false
        }
    }

    fun clearCatalogResults() {
        catalogResults.value = emptyList()
    }

    fun saveBook(book: Book) {
        viewModelScope.launch {
            val result = repository.saveBook(book)
            when (result.outcome) {
                SaveBookOutcomeType.ALREADY_IN_WISHLIST ->
                    feedbackEvent.value = LibraryFeedbackEvent.AlreadyInWishlist(book.title)
                SaveBookOutcomeType.ALREADY_OWNED ->
                    feedbackEvent.value = LibraryFeedbackEvent.AlreadyOwned(book.title)
                SaveBookOutcomeType.SAVED, SaveBookOutcomeType.UPDATED -> Unit
            }
        }
    }

    fun observeBook(bookId: Long) = repository.observeBookById(bookId)

    fun toggleBookStatus(book: Book) {
        val nextStatus = if (book.status == BookStatus.OWNED) BookStatus.WISHLIST else BookStatus.OWNED
        viewModelScope.launch {
            val result = repository.saveBook(book.copy(status = nextStatus))
            when (result.outcome) {
                SaveBookOutcomeType.ALREADY_IN_WISHLIST ->
                    feedbackEvent.value = LibraryFeedbackEvent.AlreadyInWishlist(book.title)
                SaveBookOutcomeType.ALREADY_OWNED ->
                    feedbackEvent.value = LibraryFeedbackEvent.AlreadyOwned(book.title)
                SaveBookOutcomeType.SAVED, SaveBookOutcomeType.UPDATED -> Unit
            }
        }
    }

    fun deleteBook(bookId: Long) {
        viewModelScope.launch {
            repository.deleteBook(bookId)
        }
    }

    fun deleteBookWithUndo(book: Book) {
        viewModelScope.launch {
            repository.deleteBook(book.id)
            feedbackEvent.value = LibraryFeedbackEvent.BooksDeleted(listOf(book))
        }
    }

    fun deleteBooksWithUndo(books: List<Book>) {
        if (books.isEmpty()) return
        viewModelScope.launch {
            repository.deleteBooks(books.map { it.id })
            feedbackEvent.value = LibraryFeedbackEvent.BooksDeleted(books)
        }
    }

    fun restoreDeletedBooks(books: List<Book>) {
        if (books.isEmpty()) return
        viewModelScope.launch {
            repository.restoreBooks(books)
        }
    }

    fun addBookcase(code: String, name: String, shelfCount: Int) {
        viewModelScope.launch {
            val newId = repository.addBookcase(code = code, name = name, shelfCount = shelfCount)
            if (newId > 0L) {
                selectedBookcaseId.value = newId
            }
        }
    }

    fun updateBookcase(bookcase: Bookcase) {
        viewModelScope.launch {
            repository.updateBookcase(bookcase)
        }
    }

    fun deleteBookcase(bookcase: Bookcase) {
        viewModelScope.launch {
            repository.deleteBookcase(bookcase.id)
            feedbackEvent.value = LibraryFeedbackEvent.BookcaseDeleted(bookcase.displayLabel)
        }
    }

    fun assignBooksToShelf(bookIds: List<Long>, bookcase: Bookcase?, shelfNumber: Int?) {
        if (bookIds.isEmpty()) return
        viewModelScope.launch {
            repository.assignBooksToShelf(bookIds, bookcase, shelfNumber)
            val destination =
                if (bookcase != null && shelfNumber != null) {
                    BookcaseNaming.formatShelfLocation(bookcase, shelfNumber)
                } else {
                    null
                }
            feedbackEvent.value = LibraryFeedbackEvent.MovedToShelf(bookIds.size, destination)
        }
    }

    fun consumeFeedbackEvent() {
        feedbackEvent.value = null
    }

    class Factory(
        private val repository: LibraryRepository,
        private val preferencesRepository: UserPreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            LibraryViewModel(repository, preferencesRepository) as T
    }
}
