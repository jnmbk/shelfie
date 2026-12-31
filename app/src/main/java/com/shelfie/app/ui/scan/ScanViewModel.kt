package com.shelfie.app.ui.scan

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shelfie.app.data.local.UserPreferences
import com.shelfie.app.data.local.UserPreferencesRepository
import com.shelfie.app.data.repository.LibraryRepository
import com.shelfie.app.data.scanner.ScanProgress
import com.shelfie.app.data.scanner.ShelfPhotoScanner
import com.shelfie.app.domain.model.Book
import com.shelfie.app.domain.model.BookCandidate
import com.shelfie.app.domain.model.BookStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface IsbnFeedbackEvent {
    data class Found(val title: String) : IsbnFeedbackEvent
    data class NotFound(val isbn: String) : IsbnFeedbackEvent
}

data class ScanUiState(
    val selectedPhotos: List<Uri> = emptyList(),
    val isScanning: Boolean = false,
    val isLookingUpIsbn: Boolean = false,
    val progress: ScanProgress? = null,
    val hasCompletedScan: Boolean = false,
    val candidates: List<BookCandidate> = emptyList(),
    val batchShelfLabel: String = "",
    val usedGeminiFallback: Boolean = false,
    val errorMessage: String? = null,
    val lastSavedCount: Int? = null,
    val isbnFeedback: IsbnFeedbackEvent? = null,
    val preferences: UserPreferences = UserPreferences()
) {
    val selectedCandidateCount: Int get() = candidates.count { it.selected }
}

private data class ScanInternalState(
    val selectedPhotos: List<Uri> = emptyList(),
    val isScanning: Boolean = false,
    val isLookingUpIsbn: Boolean = false,
    val progress: ScanProgress? = null,
    val hasCompletedScan: Boolean = false,
    val candidates: List<BookCandidate> = emptyList(),
    val batchShelfLabel: String? = null,
    val usedGeminiFallback: Boolean = false,
    val errorMessage: String? = null,
    val lastSavedCount: Int? = null,
    val isbnFeedback: IsbnFeedbackEvent? = null
)

class ScanViewModel(
    private val scanner: ShelfPhotoScanner,
    private val libraryRepository: LibraryRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {
    private val internalState = MutableStateFlow(ScanInternalState())

    val uiState: StateFlow<ScanUiState> =
        combine(
            internalState,
            preferencesRepository.preferencesFlow
        ) { state, prefs ->
            ScanUiState(
                selectedPhotos = state.selectedPhotos,
                isScanning = state.isScanning,
                isLookingUpIsbn = state.isLookingUpIsbn,
                progress = state.progress,
                hasCompletedScan = state.hasCompletedScan,
                candidates = state.candidates,
                batchShelfLabel = state.batchShelfLabel ?: prefs.defaultShelfLabel,
                usedGeminiFallback = state.usedGeminiFallback,
                errorMessage = state.errorMessage,
                lastSavedCount = state.lastSavedCount,
                isbnFeedback = state.isbnFeedback,
                preferences = prefs
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ScanUiState()
        )

    fun addPhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        internalState.update { current ->
            val updated = (current.selectedPhotos + uris).distinctBy { it.toString() }.take(MAX_PHOTOS)
            current.copy(
                selectedPhotos = updated,
                errorMessage = null
            )
        }
    }

    fun removePhoto(uri: Uri) {
        internalState.update { current ->
            current.copy(selectedPhotos = current.selectedPhotos.filterNot { it == uri })
        }
    }

    fun clearPhotos() {
        internalState.update {
            ScanInternalState(batchShelfLabel = it.batchShelfLabel)
        }
    }

    fun updateBatchShelfLabel(label: String) {
        internalState.update { it.copy(batchShelfLabel = label) }
    }

    fun startScan() {
        val photos = internalState.value.selectedPhotos
        if (photos.isEmpty() || internalState.value.isScanning) return

        viewModelScope.launch {
            internalState.update {
                it.copy(
                    isScanning = true,
                    hasCompletedScan = false,
                    progress = null,
                    candidates = emptyList(),
                    usedGeminiFallback = false,
                    errorMessage = null,
                    lastSavedCount = null
                )
            }

            val prefs = preferencesRepository.getPreferencesOnce()
            val existingBooks = libraryRepository.getAllBooksOnce()

            val outcome =
                scanner.scanPhotos(
                    photoUris = photos,
                    preferences = prefs,
                    existingBooks = existingBooks,
                    onProgress = { progress ->
                        internalState.update { it.copy(progress = progress) }
                    }
                )

            internalState.update {
                it.copy(
                    isScanning = false,
                    hasCompletedScan = true,
                    candidates = outcome.candidates,
                    usedGeminiFallback = outcome.usedGeminiFallbackToOcr,
                    errorMessage = outcome.errorMessage
                )
            }
        }
    }

    fun toggleCandidateSelection(candidateId: String) {
        internalState.update { current ->
            current.copy(
                candidates =
                current.candidates.map { candidate ->
                    if (candidate.id == candidateId) {
                        candidate.copy(selected = !candidate.selected)
                    } else {
                        candidate
                    }
                }
            )
        }
    }

    fun selectAllNewCandidates() {
        internalState.update { current ->
            current.copy(
                candidates =
                current.candidates.map { candidate ->
                    candidate.copy(selected = !candidate.alreadyInLibrary)
                }
            )
        }
    }

    fun deselectAllCandidates() {
        internalState.update { current ->
            current.copy(
                candidates = current.candidates.map { it.copy(selected = false) }
            )
        }
    }

    fun updateCandidate(updated: BookCandidate) {
        internalState.update { current ->
            current.copy(
                candidates =
                current.candidates.map { candidate ->
                    if (candidate.id == updated.id) updated else candidate
                }
            )
        }
    }

    fun removeCandidate(candidateId: String) {
        internalState.update { current ->
            current.copy(
                candidates = current.candidates.filterNot { it.id == candidateId }
            )
        }
    }

    fun saveSelectedCandidates() {
        val currentState = uiState.value
        val toSave = currentState.candidates.filter { it.selected && it.title.isNotBlank() }
        if (toSave.isEmpty()) return

        val shelf = currentState.batchShelfLabel.trim().takeIf { it.isNotBlank() }
        viewModelScope.launch {
            val books =
                toSave.map { candidate ->
                    Book(
                        title = candidate.title.trim(),
                        author = candidate.author.trim(),
                        authorKey = candidate.authorKey,
                        workKey = candidate.workKey,
                        isbn = candidate.isbn,
                        publishedYear = candidate.publishedYear,
                        coverUrl = candidate.coverUrl,
                        description = candidate.description,
                        shelfLabel = shelf,
                        status = BookStatus.OWNED
                    )
                }
            libraryRepository.saveBooks(books)
            internalState.update {
                ScanInternalState(
                    batchShelfLabel = it.batchShelfLabel,
                    lastSavedCount = books.size
                )
            }
        }
    }

    fun lookupIsbn(isbn: String) {
        if (isbn.isBlank() || internalState.value.isLookingUpIsbn) return
        viewModelScope.launch {
            internalState.update { it.copy(isLookingUpIsbn = true, isbnFeedback = null) }
            val existingBooks = libraryRepository.getAllBooksOnce()
            val candidate = scanner.lookupByIsbn(isbn, existingBooks)
            if (candidate != null) {
                internalState.update { current ->
                    val merged =
                        com.shelfie.app.domain.matching.AuthorBibliographyMatcher.deduplicateAndAnnotateCandidates(
                            candidates = listOf(candidate) + current.candidates,
                            existingLibraryBooks = existingBooks
                        )
                    current.copy(
                        isLookingUpIsbn = false,
                        candidates = merged,
                        isbnFeedback = IsbnFeedbackEvent.Found(candidate.title)
                    )
                }
            } else {
                internalState.update { current ->
                    current.copy(
                        isLookingUpIsbn = false,
                        isbnFeedback = IsbnFeedbackEvent.NotFound(isbn)
                    )
                }
            }
        }
    }

    fun consumeIsbnFeedback() {
        internalState.update { it.copy(isbnFeedback = null) }
    }

    fun consumeSavedEvent() {
        internalState.update { it.copy(lastSavedCount = null) }
    }

    companion object {
        const val MAX_PHOTOS = 10
    }

    class Factory(
        private val scanner: ShelfPhotoScanner,
        private val libraryRepository: LibraryRepository,
        private val preferencesRepository: UserPreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ScanViewModel(scanner, libraryRepository, preferencesRepository) as T
    }
}
