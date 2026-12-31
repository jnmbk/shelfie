package com.shelfie.app.data.scanner

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.shelfie.app.data.local.UserPreferences
import com.shelfie.app.data.remote.BookCatalogService
import com.shelfie.app.domain.matching.AuthorBibliographyMatcher
import com.shelfie.app.domain.matching.FuzzyBookMatcher
import com.shelfie.app.domain.matching.ScoredCatalogMatch
import com.shelfie.app.domain.matching.TextNormalizer
import com.shelfie.app.domain.model.Book
import com.shelfie.app.domain.model.BookCandidate
import com.shelfie.app.domain.model.CatalogBook
import com.shelfie.app.domain.model.RecognitionSource
import com.shelfie.app.domain.model.ScanMode
import kotlin.math.max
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
    private val catalogService: BookCatalogService,
    private val coverColorSampler: BookCoverColorSampler? = null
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

    suspend fun lookupByIsbn(isbn: String, existingBooks: List<Book>): BookCandidate? = withContext(Dispatchers.IO) {
        val catalogBook = runCatching { catalogService.searchByIsbn(isbn) }.getOrNull() ?: return@withContext null
        val rawCandidate =
            BookCandidate(
                title = catalogBook.title,
                author = catalogBook.author,
                authorKey = catalogBook.authorKey,
                workKey = catalogBook.workKey,
                isbn = catalogBook.isbn ?: isbn,
                publishedYear = catalogBook.publishedYear,
                coverUrl = catalogBook.coverUrl,
                description = catalogBook.description,
                confidence = 0.99f,
                source = RecognitionSource.ISBN_BARCODE,
                rawExtractedText = isbn
            )
        AuthorBibliographyMatcher
            .deduplicateAndAnnotateCandidates(
                candidates = listOf(rawCandidate),
                existingLibraryBooks = existingBooks
            ).firstOrNull()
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
                        baseConfidence = item.confidence,
                        spineRgb = item.dominantSpineRgb,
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
                    baseConfidence = spine.confidence,
                    spineRgb = spine.dominantSpineRgb,
                    source = RecognitionSource.ML_KIT_OCR,
                    photoIndex = photoIndex
                )
            val hasCatalogMatch =
                !enriched.coverUrl.isNullOrBlank() ||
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
        baseConfidence: Float,
        spineRgb: Int?,
        source: RecognitionSource,
        photoIndex: Int
    ): BookCandidate {
        val scoredMatch =
            runCatching {
                findBestFuzzyCatalogMatch(
                    title = title,
                    authorHint = authorHint,
                    isbn = isbn,
                    spineRgb = spineRgb
                )
            }.getOrNull()

        return if (scoredMatch != null) {
            val matchedBook = scoredMatch.book
            val blendedConfidence =
                (0.45f * baseConfidence + 0.55f * scoredMatch.totalScore)
                    .coerceIn(0.45f, 0.99f)
            BookCandidate(
                title = matchedBook.title,
                author = matchedBook.author.ifBlank { authorHint.orEmpty() },
                authorKey = matchedBook.authorKey,
                workKey = matchedBook.workKey,
                isbn = matchedBook.isbn ?: isbn,
                publishedYear = matchedBook.publishedYear,
                coverUrl = matchedBook.coverUrl,
                description = matchedBook.description,
                confidence = max(blendedConfidence, scoredMatch.totalScore.coerceAtMost(0.99f)),
                colorMatchScore = scoredMatch.colorScore,
                source = source,
                rawExtractedText = rawText,
                sourcePhotoIndex = photoIndex
            )
        } else {
            BookCandidate(
                title = title,
                author = authorHint.orEmpty(),
                isbn = isbn,
                confidence = (baseConfidence - 0.15f).coerceAtLeast(0.30f),
                source = source,
                rawExtractedText = rawText,
                sourcePhotoIndex = photoIndex
            )
        }
    }

    private suspend fun findBestFuzzyCatalogMatch(
        title: String,
        authorHint: String?,
        isbn: String?,
        spineRgb: Int?
    ): ScoredCatalogMatch? {
        val pooledBooks = mutableListOf<CatalogBook>()
        val seenKeys = mutableSetOf<String>()

        fun addAllUnique(books: List<CatalogBook>) {
            for (book in books) {
                val key =
                    "${TextNormalizer.normalizeTitle(
                        book.title
                    )}|${TextNormalizer.normalizeAuthor(book.author)}|${book.coverUrl.orEmpty()}"
                if (seenKeys.add(key)) {
                    pooledBooks.add(book)
                }
            }
        }

        if (!isbn.isNullOrBlank()) {
            catalogService.searchByIsbn(isbn)?.let { addAllUnique(listOf(it)) }
        }

        val searchQueries = FuzzyBookMatcher.generateSearchQueries(title, authorHint)
        for (searchQuery in searchQueries) {
            val found = catalogService.searchBooks(searchQuery.query, searchQuery.authorHint, limit = 8)
            addAllUnique(found)

            val preliminaryBest =
                FuzzyBookMatcher
                    .rankCandidates(
                        queryTitle = title,
                        authorHint = authorHint,
                        queryIsbn = isbn,
                        spineRgb = null,
                        candidates = pooledBooks
                    ).firstOrNull()

            if (preliminaryBest != null && preliminaryBest.titleScore >= FuzzyBookMatcher.HIGH_CONFIDENCE_TEXT_SCORE) {
                break
            }
            if (pooledBooks.size >= 12) break
        }

        if (
            !authorHint.isNullOrBlank() &&
            pooledBooks.size < 16
        ) {
            val currentBestTitle =
                FuzzyBookMatcher
                    .rankCandidates(
                        queryTitle = title,
                        authorHint = authorHint,
                        queryIsbn = isbn,
                        spineRgb = null,
                        candidates = pooledBooks
                    ).firstOrNull()
                    ?.titleScore ?: 0f

            if (currentBestTitle < 0.65f) {
                val authorBooks = catalogService.searchBooks(authorHint, null, limit = 10)
                addAllUnique(authorBooks)
            }
        }

        if (pooledBooks.isEmpty()) return null

        val textRanked =
            FuzzyBookMatcher.rankCandidates(
                queryTitle = title,
                authorHint = authorHint,
                queryIsbn = isbn,
                spineRgb = null,
                candidates = pooledBooks
            )

        val topForColorCheck =
            textRanked
                .filter { it.titleScore >= FuzzyBookMatcher.MIN_TITLE_SCORE_WITH_STRONG_AUTHOR }
                .take(5)

        val coverRgbByUrl =
            if (spineRgb != null && coverColorSampler != null && topForColorCheck.isNotEmpty()) {
                val coverUrls = topForColorCheck.mapNotNull { it.book.coverUrl }
                coverColorSampler.fetchCoverColors(coverUrls)
            } else {
                emptyMap()
            }

        val finalRanked =
            if (coverRgbByUrl.isNotEmpty()) {
                FuzzyBookMatcher.rankCandidates(
                    queryTitle = title,
                    authorHint = authorHint,
                    queryIsbn = isbn,
                    spineRgb = spineRgb,
                    candidates = topForColorCheck.map { it.book },
                    coverRgbByUrl = coverRgbByUrl
                )
            } else {
                textRanked
            }

        val best = finalRanked.firstOrNull() ?: return null
        return best.takeIf { FuzzyBookMatcher.isAcceptableMatch(it) }
    }
}
