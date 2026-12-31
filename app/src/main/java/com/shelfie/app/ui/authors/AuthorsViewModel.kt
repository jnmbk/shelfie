package com.shelfie.app.ui.authors

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shelfie.app.data.repository.LibraryRepository
import com.shelfie.app.domain.matching.TextNormalizer
import com.shelfie.app.domain.model.AuthorSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class AuthorsUiState(
    val authors: List<AuthorSummary> = emptyList(),
    val filteredAuthors: List<AuthorSummary> = emptyList(),
    val searchQuery: String = ""
)

class AuthorsViewModel(repository: LibraryRepository) : ViewModel() {
    private val searchQuery = MutableStateFlow("")

    val uiState: StateFlow<AuthorsUiState> =
        combine(
            repository.observeAuthorSummaries(),
            searchQuery
        ) { authors, query ->
            val normalizedQuery = TextNormalizer.normalize(query)
            val filtered =
                if (normalizedQuery.isBlank()) {
                    authors
                } else {
                    authors.filter { it.normalizedKey.contains(normalizedQuery) }
                }
            AuthorsUiState(
                authors = authors,
                filteredAuthors = filtered,
                searchQuery = query
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AuthorsUiState()
        )

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    class Factory(private val repository: LibraryRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = AuthorsViewModel(repository) as T
    }
}
