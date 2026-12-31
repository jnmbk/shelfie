package com.shelfie.app.data.scanner

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.shelfie.app.data.local.UserPreferences
import com.shelfie.app.data.remote.BookCatalogService
import com.shelfie.app.domain.matching.AuthorBibliographyMatcher
import com.shelfie.app.domain.model.Book
import com.shelfie.app.domain.model.BookCandidate
import com.shelfie.app.domain.model.CatalogBook
import com.shelfie.app.domain.model.RecognitionSource
import com.shelfie.app.domain.model.ScanMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class ScanStage {
    READING_IMAGE,
    RUNNING_GEMINI,
    RUNNING_OCR,
    MATCHING_CATALOG
}

data class ScanProgress(val currentPhotoIndex: Int, val totalPhotos: Int, val stage: ScanStage, val detectedCount: Int)

data class ShelfScanOutcome(
    val candidates: List<BookCandidate>,
    val usedGeminiFallbackToOcr: Boolean = false,
    val errorMessage: String? = null
)

class ShelfPhotoScanner(
    private val context: Context,
    private val mlKitTextExtractor: MlKitTextExtractor,
    private val geminiVisionBookClient: GeminiVisionBookClient,
    private val catalogService: BookCatalogService
) {
    suspend fun scanPhotos(
        photoUris: List<Uri>,
        preferences: UserPreferences,
        existingBooks: List<Book>,
        onProgress: (ScanProgress) -> Unit = {}
    ): ShelfScanOutcome = withContext(Dispatchers.IO) {
        if (photoUris.isEmpty()) {
            return@withContext ShelfScanOutcome(candidates = emptyList())
        }

        val accumulatedCandidates = mutableListOf<BookCandidate>()
        var usedGeminiFallback = false
        var lastError: String? = null

        photoUris.forEachIndexed { photoIndex, uri ->
            onProgress(
                ScanProgress(
                    currentPhotoIndex = photoIndex + 1,
                    totalPhotos = photoUris.size,
                    stage = ScanStage.READING_IMAGE,
                    detectedCount = accumulatedCandidates.size
                )
            )

            val bitmap = ShelfImageDecoder.decodeOrientedBitmap(context, uri)
            if (bitmap == null) {
                return@forEachIndexed
            }

            try {
                val photoCandidates =
                    scanSingleBitmap(
                        bitmap = bitmap,
                        photoIndex = photoIndex,
                        totalPhotos = photoUris.size,
                        preferences = preferences,
                        detectedSoFar = accumulatedCandidates.size,
                        onProgress = onProgress,
                        onGeminiFallback = { err ->
                            usedGeminiFallback = true
                            lastError = err
                        }
                    )
                accumulatedCandidates.addAll(photoCandidates)
            } finally {
                bitmap.recycle()
            }
        }

        val deduplicated =
            AuthorBibliographyMatcher.deduplicateAndAnnotateCandidates(
                candidates = accumulatedCandidates,
                existingLibraryBooks = existingBooks
            )

        ShelfScanOutcome(
            candidates = deduplicated,
            usedGeminiFallbackToOcr = usedGeminiFallback,
            errorMessage = lastError
        )
    }

    private suspend fun scanSingleBitmap(
        bitmap: Bitmap,
        photoIndex: Int,
        totalPhotos: Int,
        preferences: UserPreferences,
        detectedSoFar: Int,
        onProgress: (ScanProgress) -> Unit,
        onGeminiFallback: (String?) -> Unit
    ): List<BookCandidate> {
        val shouldTryGemini =
            when (preferences.scanMode) {
                ScanMode.GEMINI_VISION -> preferences.hasGeminiApiKey
                ScanMode.AUTO -> preferences.hasGeminiApiKey
                ScanMode.ON_DEVICE_OCR -> false
            }

        if (shouldTryGemini) {
            onProgress(
                ScanProgress(
                    currentPhotoIndex = photoIndex + 1,
                    totalPhotos = totalPhotos,
                    stage = ScanStage.RUNNING_GEMINI,
                    detectedCount = detectedSoFar
                )
            )
            val jpegBytes = ShelfImageDecoder.compressToJpeg(bitmap)
            val geminiResult =
                geminiVisionBookClient.recognizeBooks(
                    imageJpegBytes = jpegBytes,
                    apiKey = preferences.geminiApiKey,
                    model = preferences.geminiModel
                )

            val detected = geminiResult.getOrNull()
            if (detected != null) {
                onProgress(
                    ScanProgress(
                        currentPhotoIndex = photoIndex + 1,
                        totalPhotos = totalPhotos,
                        stage = ScanStage.MATCHING_CATALOG,
                        detectedCount = detectedSoFar + detected.size
                    )
                )
                return detected.map { item ->
                    enrichCandidate(
                        title = item.title,
                        authorHint = item.author.takeIf { it.isNotBlank() },
                        isbn = item.isbn,
                        rawText = "${item.title} ${item.author}".trim(),
                        confidence = item.confidence,
                        source = RecognitionSource.GEMINI_VISION,
                        photoIndex = photoIndex
                    )
                }
            }

            if (preferences.scanMode == ScanMode.GEMINI_VISION) {
                onGeminiFallback(geminiResult.exceptionOrNull()?.message)
                return emptyList()
            }
            onGeminiFallback(geminiResult.exceptionOrNull()?.message)
        }

        onProgress(
            ScanProgress(
                currentPhotoIndex = photoIndex + 1,
                totalPhotos = totalPhotos,
                stage = ScanStage.RUNNING_OCR,
                detectedCount = detectedSoFar
            )
        )
        val ocrBlocks = mlKitTextExtractor.extractBlocksMultiOrientation(bitmap)
        val spineCandidates = SpineCandidateExtractor.extractCandidates(ocrBlocks)

        onProgress(
            ScanProgress(
                currentPhotoIndex = photoIndex + 1,
                totalPhotos = totalPhotos,
                stage = ScanStage.MATCHING_CATALOG,
                detectedCount = detectedSoFar
            )
        )

        val resolved = mutableListOf<BookCandidate>()
        for (spine in spineCandidates) {
            val enriched =
                enrichCandidate(
                    title = spine.queryTitle,
                    authorHint = spine.authorHint,
                    isbn = spine.isbn,
                    rawText = spine.rawText,
                    confidence = spine.confidence,
                    source = RecognitionSource.ML_KIT_OCR,
                    photoIndex = photoIndex
                )
            val hasCatalogMatch = !enriched.coverUrl.isNullOrBlank() ||
                !enriched.workKey.isNullOrBlank() ||
                !enriched.isbn.isNullOrBlank() ||
                enriched.author.isNotBlank()
            if (hasCatalogMatch || spine.queryTitle.length >= 5) {
                resolved.add(enriched)
            }
        }
        return resolved
    }

    private suspend fun enrichCandidate(
        title: String,
        authorHint: String?,
        isbn: String?,
        rawText: String,
        confidence: Float,
        source: RecognitionSource,
        photoIndex: Int
    ): BookCandidate {
        val catalogMatch: CatalogBook? =
            runCatching {
                when {
                    !isbn.isNullOrBlank() -> {
                        catalogService.searchByIsbn(isbn)
                            ?: catalogService.searchBooks(title, authorHint, limit = 3).firstOrNull()
                    }
                    else -> {
                        val matches = catalogService.searchBooks(title, authorHint, limit = 5)
                        pickBestCatalogMatch(title, matches)
                    }
                }
            }.getOrNull()

        return if (catalogMatch != null) {
            BookCandidate(
                title = catalogMatch.title,
                author = catalogMatch.author.ifBlank { authorHint.orEmpty() },
                authorKey = catalogMatch.authorKey,
                workKey = catalogMatch.workKey,
                isbn = catalogMatch.isbn ?: isbn,
                publishedYear = catalogMatch.publishedYear,
                coverUrl = catalogMatch.coverUrl,
                description = catalogMatch.description,
                confidence = (confidence + 0.12f).coerceAtMost(0.99f),
                source = source,
                rawExtractedText = rawText,
                sourcePhotoIndex = photoIndex
            )
        } else {
            BookCandidate(
                title = title,
                author = authorHint.orEmpty(),
                isbn = isbn,
                confidence = (confidence - 0.15f).coerceAtLeast(0.30f),
                source = source,
                rawExtractedText = rawText,
                sourcePhotoIndex = photoIndex
            )
        }
    }

    private fun pickBestCatalogMatch(queryTitle: String, matches: List<CatalogBook>): CatalogBook? {
        if (matches.isEmpty()) return null
        return matches.firstOrNull { AuthorBibliographyMatcher.titlesMatch(queryTitle, it.title) }
            ?: matches.firstOrNull { it.author.isNotBlank() }
            ?: matches.first()
    }
}
