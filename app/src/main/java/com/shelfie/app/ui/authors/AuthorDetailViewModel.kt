package com.shelfie.app.ui.authors

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shelfie.app.data.local.UserPreferencesRepository
import com.shelfie.app.data.repository.LibraryRepository
import com.shelfie.app.domain.matching.AuthorBibliographyMatcher
import com.shelfie.app.domain.matching.SaveBookOutcomeType
import com.shelfie.app.domain.matching.TextNormalizer
import com.shelfie.app.domain.model.AuthorWork
import com.shelfie.app.domain.model.BookStatus
import com.shelfie.app.domain.model.RemoteAuthorWork
import com.shelfie.app.domain.model.WorkOwnership
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AuthorWorksFilter {
    ALL,
    MISSING,
    OWNED
}

sealed interface AuthorDetailFeedbackEvent {
    data class AlreadyInWishlist(val title: String) : AuthorDetailFeedbackEvent

    data class AlreadyOwned(val title: String) : AuthorDetailFeedbackEvent
}

data class AuthorDetailUiState(
    val authorName: String = "",
    val isLoading: Boolean = true,
    val fromCache: Boolean = false,
    val remoteFetchFailed: Boolean = false,
    val allWorks: List<AuthorWork> = emptyList(),
    val filteredWorks: List<AuthorWork> = emptyList(),
    val ownedCount: Int = 0,
    val missingCount: Int = 0,
    val wishlistCount: Int = 0,
    val filter: AuthorWorksFilter = AuthorWorksFilter.ALL,
    val searchQuery: String = "",
    val feedbackEvent: AuthorDetailFeedbackEvent? = null
)

class AuthorDetailViewModel(
    private val authorName: String,
    private val initialAuthorKey: String?,
    private val repository: LibraryRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {
    private val remoteWorks = MutableStateFlow<List<RemoteAuthorWork>>(emptyList())
    private val isLoading = MutableStateFlow(true)
    private val fromCache = MutableStateFlow(false)
    private val remoteFetchFailed = MutableStateFlow(false)
    private val filter = MutableStateFlow(AuthorWorksFilter.ALL)
    private val searchQuery = MutableStateFlow("")
    private val feedbackEvent = MutableStateFlow<AuthorDetailFeedbackEvent?>(null)
    private val inFlightWorkKeys = mutableSetOf<String>()
    private var resolvedAuthorKey: String? = initialAuthorKey

    private val loadStatusFlow =
        combine(isLoading, fromCache, remoteFetchFailed) { loading, cached, failed ->
            Triple(loading, cached, failed)
        }

    private val filterControlsFlow =
        combine(filter, searchQuery, feedbackEvent) { selectedFilter, query, event ->
            Triple(selectedFilter, query, event)
        }

    val uiState: StateFlow<AuthorDetailUiState> =
        combine(
            repository.observeBooksForAuthor(authorName),
            remoteWorks,
            loadStatusFlow,
            filterControlsFlow
        ) { localBooks, remote, loadStatus, controls ->
            val (loading, cached, failed) = loadStatus
            val (selectedFilter, query, event) = controls

            val merged =
                AuthorBibliographyMatcher.mergeBibliography(
                    authorName = authorName,
                    authorBooksInLibrary = localBooks,
                    remoteWorks = remote
                )

            val normalizedQuery = TextNormalizer.normalize(query)
            val filtered =
                merged
                    .filter { work ->
                        when (selectedFilter) {
                            AuthorWorksFilter.ALL -> true
                            AuthorWorksFilter.MISSING -> work.ownership != WorkOwnership.OWNED
                            AuthorWorksFilter.OWNED -> work.ownership == WorkOwnership.OWNED
                        }
                    }.filter { work ->
                        if (normalizedQuery.isBlank()) {
                            true
                        } else {
                            TextNormalizer.normalize(work.title).contains(normalizedQuery)
                        }
                    }

            AuthorDetailUiState(
                authorName = authorName,
                isLoading = loading,
                fromCache = cached,
                remoteFetchFailed = failed,
                allWorks = merged,
                filteredWorks = filtered,
                ownedCount = merged.count { it.ownership == WorkOwnership.OWNED },
                missingCount = merged.count { it.ownership != WorkOwnership.OWNED },
                wishlistCount = merged.count { it.ownership == WorkOwnership.WISHLIST },
                filter = selectedFilter,
                searchQuery = query,
                feedbackEvent = event
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AuthorDetailUiState(authorName = authorName, isLoading = true)
        )

    init {
        loadBibliography(forceRefresh = false)
    }

    fun loadBibliography(forceRefresh: Boolean) {
        viewModelScope.launch {
            isLoading.value = true
            val result =
                repository.loadAuthorBibliography(
                    authorName = authorName,
                    authorKey = resolvedAuthorKey,
                    forceRefresh = forceRefresh
                )
            resolvedAuthorKey = result.resolvedAuthorKey ?: resolvedAuthorKey
            remoteWorks.value =
                result.works.map { work ->
                    RemoteAuthorWork(
                        workId = work.workId,
                        authorName = work.authorName,
                        authorKey = work.authorKey,
                        title = work.title,
                        firstPublishYear = work.firstPublishYear,
                        coverUrl = work.coverUrl,
                        isbn = work.isbn,
                        language = work.language,
                        description = work.description
                    )
                }
            fromCache.value = result.fromCache
            remoteFetchFailed.value = result.remoteFetchFailed
            isLoading.value = false
        }
    }

    fun onFilterChange(selected: AuthorWorksFilter) {
        filter.value = selected
    }

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun markWorkAsOwned(work: AuthorWork) {
        val lockKey = work.workId.ifBlank { TextNormalizer.normalizeTitle(work.title) }
        if (!inFlightWorkKeys.add(lockKey)) return
        viewModelScope.launch {
            try {
                val defaultShelf =
                    preferencesRepository.getPreferencesOnce().defaultShelfLabel.takeIf { it.isNotBlank() }
                val result =
                    repository.addAuthorWorkToLibrary(
                        work = work,
                        status = BookStatus.OWNED,
                        shelfLabel = defaultShelf
                    )
                if (result.outcome == SaveBookOutcomeType.ALREADY_OWNED) {
                    feedbackEvent.value = AuthorDetailFeedbackEvent.AlreadyOwned(work.title)
                }
            } finally {
                inFlightWorkKeys.remove(lockKey)
            }
        }
    }

    fun toggleWorkWishlist(work: AuthorWork) {
        val lockKey = work.workId.ifBlank { TextNormalizer.normalizeTitle(work.title) }
        if (!inFlightWorkKeys.add(lockKey)) return
        viewModelScope.launch {
            try {
                val matchedId = work.matchedLibraryBookId
                if (work.ownership == WorkOwnership.WISHLIST && matchedId != null) {
                    repository.deleteBook(matchedId)
                } else {
                    val result =
                        repository.addAuthorWorkToLibrary(
                            work = work,
                            status = BookStatus.WISHLIST
                        )
                    when (result.outcome) {
                        SaveBookOutcomeType.ALREADY_IN_WISHLIST ->
                            feedbackEvent.value = AuthorDetailFeedbackEvent.AlreadyInWishlist(work.title)
                        SaveBookOutcomeType.ALREADY_OWNED ->
                            feedbackEvent.value = AuthorDetailFeedbackEvent.AlreadyOwned(work.title)
                        SaveBookOutcomeType.SAVED, SaveBookOutcomeType.UPDATED -> Unit
                    }
                }
            } finally {
                inFlightWorkKeys.remove(lockKey)
            }
        }
    }

    fun consumeFeedbackEvent() {
        feedbackEvent.value = null
    }

    class Factory(
        private val authorName: String,
        private val authorKey: String?,
        private val repository: LibraryRepository,
        private val preferencesRepository: UserPreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            AuthorDetailViewModel(authorName, authorKey, repository, preferencesRepository) as T
    }
}
