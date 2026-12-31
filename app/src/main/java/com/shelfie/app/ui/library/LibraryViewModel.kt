package com.shelfie.app.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shelfie.app.data.local.UserPreferencesRepository
import com.shelfie.app.data.repository.LibraryRepository
import com.shelfie.app.domain.matching.TextNormalizer
import com.shelfie.app.domain.model.Book
import com.shelfie.app.domain.model.BookStatus
import com.shelfie.app.domain.model.CatalogBook
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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

data class LibraryUiState(
    val books: List<Book> = emptyList(),
    val filteredBooks: List<Book> = emptyList(),
    val ownedCount: Int = 0,
    val authorCount: Int = 0,
    val wishlistCount: Int = 0,
    val searchQuery: String = "",
    val filter: LibraryFilter = LibraryFilter.ALL,
    val sort: LibrarySort = LibrarySort.RECENT,
    val defaultShelfLabel: String = "",
    val catalogResults: List<CatalogBook> = emptyList(),
    val isSearchingCatalog: Boolean = false
)

class LibraryViewModel(private val repository: LibraryRepository, preferencesRepository: UserPreferencesRepository) :
    ViewModel() {
    private val searchQuery = MutableStateFlow("")
    private val filter = MutableStateFlow(LibraryFilter.ALL)
    private val sort = MutableStateFlow(LibrarySort.RECENT)
    private val catalogResults = MutableStateFlow<List<CatalogBook>>(emptyList())
    private val isSearchingCatalog = MutableStateFlow(false)

    private val filterControlsFlow =
        combine(searchQuery, filter, sort) { query, selectedFilter, selectedSort ->
            Triple(query, selectedFilter, selectedSort)
        }

    private val catalogSearchFlow =
        combine(catalogResults, isSearchingCatalog) { results, searching ->
            results to searching
        }

    val uiState: StateFlow<LibraryUiState> =
        combine(
            repository.observeAllBooks(),
            preferencesRepository.preferencesFlow,
            filterControlsFlow,
            catalogSearchFlow
        ) { allBooks, prefs, controls, catalogState ->
            val (query, selectedFilter, selectedSort) = controls
            val (results, searching) = catalogState
            val normalizedQuery = TextNormalizer.normalize(query)

            val filtered =
                allBooks
                    .filter { book ->
                        when (selectedFilter) {
                            LibraryFilter.ALL -> true
                            LibraryFilter.OWNED -> book.status == BookStatus.OWNED
                            LibraryFilter.WISHLIST -> book.status == BookStatus.WISHLIST
                        }
                    }.filter { book ->
                        if (normalizedQuery.isBlank()) {
                            true
                        } else {
                            TextNormalizer.normalize(book.title).contains(normalizedQuery) ||
                                TextNormalizer.normalize(book.author).contains(normalizedQuery) ||
                                TextNormalizer.normalize(book.shelfLabel.orEmpty()).contains(normalizedQuery) ||
                                book.isbn.orEmpty().contains(query.trim(), ignoreCase = true)
                        }
                    }

            val sorted =
                when (selectedSort) {
                    LibrarySort.RECENT -> filtered.sortedByDescending { it.addedAtEpochMillis }
                    LibrarySort.TITLE -> filtered.sortedBy { TextNormalizer.normalizeTitle(it.title) }
                    LibrarySort.AUTHOR ->
                        filtered.sortedWith(
                            compareBy<Book> { TextNormalizer.normalizeAuthor(it.author) }
                                .thenBy { TextNormalizer.normalizeTitle(it.title) }
                        )
                }

            val ownedBooks = allBooks.filter { it.status == BookStatus.OWNED }
            val distinctAuthors =
                ownedBooks
                    .map { TextNormalizer.normalizeAuthor(it.author) }
                    .filter { it.isNotBlank() }
                    .toSet()
                    .size

            LibraryUiState(
                books = allBooks,
                filteredBooks = sorted,
                ownedCount = ownedBooks.size,
                authorCount = distinctAuthors,
                wishlistCount = allBooks.count { it.status == BookStatus.WISHLIST },
                searchQuery = query,
                filter = selectedFilter,
                sort = selectedSort,
                defaultShelfLabel = prefs.defaultShelfLabel,
                catalogResults = results,
                isSearchingCatalog = searching
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = LibraryUiState()
        )

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun onFilterChange(selected: LibraryFilter) {
        filter.value = selected
    }

    fun onSortChange(selected: LibrarySort) {
        sort.value = selected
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
            repository.saveBook(book)
        }
    }

    fun observeBook(bookId: Long) = repository.observeBookById(bookId)

    fun toggleBookStatus(book: Book) {
        val nextStatus = if (book.status == BookStatus.OWNED) BookStatus.WISHLIST else BookStatus.OWNED
        viewModelScope.launch {
            repository.updateBookStatus(book.id, nextStatus)
        }
    }

    fun deleteBook(bookId: Long) {
        viewModelScope.launch {
            repository.deleteBook(bookId)
        }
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
