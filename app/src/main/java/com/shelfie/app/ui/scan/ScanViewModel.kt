package com.shelfie.app.ui.scan

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shelfie.app.data.local.UserPreferences
import com.shelfie.app.data.local.UserPreferencesRepository
import com.shelfie.app.data.repository.LibraryRepository
import com.shelfie.app.data.scanner.ShelfPhotoScanner
import com.shelfie.app.domain.matching.AuthorBibliographyMatcher
import com.shelfie.app.domain.model.Book
import com.shelfie.app.domain.model.BookCandidate
import com.shelfie.app.domain.model.BookStatus
import com.shelfie.app.domain.model.Bookcase
import com.shelfie.app.domain.model.BookcaseNaming
import com.shelfie.app.domain.model.RecognitionSource
import com.shelfie.app.domain.scanner.ScanProgress
import com.shelfie.app.domain.scanner.ScanProgressCalculator
import com.shelfie.app.domain.scanner.ScanSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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
    val scanSummary: ScanSummary? = null,
    val hasCompletedScan: Boolean = false,
    val candidates: List<BookCandidate> = emptyList(),
    val bookcases: List<Bookcase> = emptyList(),
    val selectedBookcaseId: Long? = null,
    val selectedShelfNumber: Int? = null,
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
    val scanSummary: ScanSummary? = null,
    val hasCompletedScan: Boolean = false,
    val candidates: List<BookCandidate> = emptyList(),
    val selectedBookcaseId: Long? = null,
    val selectedShelfNumber: Int? = null,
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
    private var scanJob: Job? = null
    private var scanStartTimeMillis: Long = 0L

    init {
        viewModelScope.launch {
            libraryRepository.ensureDefaultBookcaseExists()
        }
    }

    val uiState: StateFlow<ScanUiState> =
        combine(
            internalState,
            preferencesRepository.preferencesFlow,
            libraryRepository.observeAllBookcases()
        ) { state, prefs, bookcases ->
            val validBookcaseId = state.selectedBookcaseId?.takeIf { id -> bookcases.any { it.id == id } }
            val validShelf =
                if (validBookcaseId != null) {
                    val maxShelf = bookcases.first { it.id == validBookcaseId }.shelfCount
                    state.selectedShelfNumber?.coerceIn(1, maxShelf)
                } else {
                    null
                }
            ScanUiState(
                selectedPhotos = state.selectedPhotos,
                isScanning = state.isScanning,
                isLookingUpIsbn = state.isLookingUpIsbn,
                progress = state.progress,
                scanSummary = state.scanSummary,
                hasCompletedScan = state.hasCompletedScan,
                candidates = state.candidates,
                bookcases = bookcases,
                selectedBookcaseId = validBookcaseId,
                selectedShelfNumber = validShelf,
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
        scanJob?.cancel()
        scanJob = null
        internalState.update {
            ScanInternalState(
                selectedBookcaseId = it.selectedBookcaseId,
                selectedShelfNumber = it.selectedShelfNumber,
                batchShelfLabel = it.batchShelfLabel
            )
        }
    }

    fun updateBatchShelfLabel(label: String) {
        internalState.update { it.copy(batchShelfLabel = label) }
    }

    fun selectBatchShelf(bookcaseId: Long?, shelfNumber: Int?) {
        internalState.update {
            it.copy(
                selectedBookcaseId = bookcaseId,
                selectedShelfNumber = if (bookcaseId != null) shelfNumber else null
            )
        }
    }

    fun startScan() {
        val photos = internalState.value.selectedPhotos
        if (photos.isEmpty() || internalState.value.isScanning) return

        scanJob?.cancel()
        scanStartTimeMillis = System.currentTimeMillis()
        val candidateLock = Any()
        val streamedRawCandidates = mutableListOf<BookCandidate>()

        scanJob =
            viewModelScope.launch {
                internalState.update {
                    it.copy(
                        isScanning = true,
                        hasCompletedScan = false,
                        progress = null,
                        scanSummary = null,
                        candidates = emptyList(),
                        usedGeminiFallback = false,
                        errorMessage = null,
                        lastSavedCount = null
                    )
                }

                val prefs = preferencesRepository.getPreferencesOnce()
                val existingBooks = libraryRepository.getAllBooksOnce()

                try {
                    val outcome =
                        scanner.scanPhotos(
                            photoUris = photos,
                            preferences = prefs,
                            existingBooks = existingBooks,
                            onProgress = { progress ->
                                internalState.update { it.copy(progress = progress) }
                            },
                            onCandidateFound = { candidate ->
                                val snapshot =
                                    synchronized(candidateLock) {
                                        streamedRawCandidates.add(candidate)
                                        streamedRawCandidates.toList()
                                    }
                                val liveMerged =
                                    AuthorBibliographyMatcher.deduplicateAndAnnotateCandidates(
                                        candidates = snapshot,
                                        existingLibraryBooks = existingBooks
                                    )
                                internalState.update { it.copy(candidates = liveMerged) }
                            }
                        )

                    val elapsedMs = System.currentTimeMillis() - scanStartTimeMillis
                    val summary =
                        ScanProgressCalculator.buildSummary(
                            candidates = outcome.candidates,
                            cancelled = false,
                            finalPercent = 100,
                            totalPhotos = photos.size,
                            processedPhotos = outcome.processedPhotos,
                            durationMillis = elapsedMs,
                            usedGemini = outcome.usedGemini,
                            usedGeminiFallbackToOcr = outcome.usedGeminiFallbackToOcr
                        )

                    internalState.update {
                        it.copy(
                            isScanning = false,
                            hasCompletedScan = true,
                            progress = null,
                            scanSummary = summary,
                            candidates = outcome.candidates,
                            usedGeminiFallback = outcome.usedGeminiFallbackToOcr,
                            errorMessage = outcome.errorMessage
                        )
                    }
                } catch (_: CancellationException) {
                    val partialSnapshot =
                        synchronized(candidateLock) {
                            streamedRawCandidates.sortedWith(
                                compareBy<BookCandidate>({ it.sourcePhotoIndex }, { it.orderInPhoto })
                            )
                        }
                    finalizeCancelledScan(
                        totalPhotos = photos.size,
                        rawPartialCandidates = partialSnapshot,
                        existingBooks = existingBooks
                    )
                }
            }
    }

    fun cancelScan() {
        val activeJob = scanJob
        if (activeJob == null || !internalState.value.isScanning) return
        activeJob.cancel()
        scanJob = null
    }

    private fun finalizeCancelledScan(
        totalPhotos: Int,
        rawPartialCandidates: List<BookCandidate>,
        existingBooks: List<Book>
    ) {
        val snapshot = internalState.value
        val lastProgress = snapshot.progress
        val orderedPartial =
            rawPartialCandidates.sortedWith(
                compareBy<BookCandidate>({ it.sourcePhotoIndex }, { it.orderInPhoto })
            )
        val finalCandidates =
            AuthorBibliographyMatcher.deduplicateAndAnnotateCandidates(
                candidates = orderedPartial,
                existingLibraryBooks = existingBooks
            )
        val elapsedMs = System.currentTimeMillis() - scanStartTimeMillis
        val usedGemini =
            (lastProgress?.usedGemini == true) ||
                finalCandidates.any { it.source == RecognitionSource.GEMINI_VISION }

        val summary =
            ScanProgressCalculator.buildSummary(
                candidates = finalCandidates,
                cancelled = true,
                finalPercent = lastProgress?.percent ?: 0,
                totalPhotos = totalPhotos,
                processedPhotos = (lastProgress?.currentPhotoIndex ?: 0).coerceAtMost(totalPhotos),
                durationMillis = elapsedMs,
                usedGemini = usedGemini,
                usedGeminiFallbackToOcr = snapshot.usedGeminiFallback
            )

        internalState.update {
            it.copy(
                isScanning = false,
                hasCompletedScan = true,
                progress = null,
                scanSummary = summary,
                candidates = finalCandidates
            )
        }
    }

    fun dismissSummary() {
        internalState.update { it.copy(scanSummary = null) }
    }

    fun toggleCandidateSelection(candidateId: String) {
        if (internalState.value.isScanning) return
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
        if (internalState.value.isScanning) return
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
        if (internalState.value.isScanning) return
        internalState.update { current ->
            current.copy(
                candidates = current.candidates.map { it.copy(selected = false) }
            )
        }
    }

    fun updateCandidate(updated: BookCandidate) {
        if (internalState.value.isScanning) return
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
        if (internalState.value.isScanning) return
        internalState.update { current ->
            current.copy(
                candidates = current.candidates.filterNot { it.id == candidateId }
            )
        }
    }

    fun saveSelectedCandidates() {
        if (internalState.value.isScanning) return
        val currentState = uiState.value
        val toSave = currentState.candidates.filter { it.selected && it.title.isNotBlank() }
        if (toSave.isEmpty()) return

        val selectedBookcase =
            currentState.selectedBookcaseId?.let { id ->
                currentState.bookcases.firstOrNull { it.id == id }
            }
        val selectedShelfNum = currentState.selectedShelfNumber
        val shelf =
            if (selectedBookcase != null && selectedShelfNum != null) {
                BookcaseNaming.formatShelfLocation(selectedBookcase, selectedShelfNum)
            } else {
                currentState.batchShelfLabel.trim().takeIf { it.isNotBlank() }
            }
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
                        bookcaseId = if (selectedBookcase != null &&
                            selectedShelfNum != null
                        ) {
                            selectedBookcase.id
                        } else {
                            null
                        },
                        shelfNumber = if (selectedBookcase != null &&
                            selectedShelfNum != null
                        ) {
                            selectedShelfNum
                        } else {
                            null
                        },
                        shelfLabel = shelf,
                        status = BookStatus.OWNED
                    )
                }
            libraryRepository.saveBooks(books)
            internalState.update {
                ScanInternalState(
                    selectedBookcaseId = it.selectedBookcaseId,
                    selectedShelfNumber = it.selectedShelfNumber,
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
                        AuthorBibliographyMatcher.deduplicateAndAnnotateCandidates(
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
