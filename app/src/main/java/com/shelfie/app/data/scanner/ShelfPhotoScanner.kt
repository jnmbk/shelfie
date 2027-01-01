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
import com.shelfie.app.domain.scanner.ScanProgress
import com.shelfie.app.domain.scanner.ScanProgressCalculator
import com.shelfie.app.domain.scanner.ScanStage
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class ShelfScanOutcome(
    val candidates: List<BookCandidate>,
    val usedGemini: Boolean = false,
    val usedGeminiFallbackToOcr: Boolean = false,
    val processedPhotos: Int = 0,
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
        onProgress: (ScanProgress) -> Unit = {},
        onCandidateFound: (BookCandidate) -> Unit = {}
    ): ShelfScanOutcome = withContext(Dispatchers.IO) {
        if (photoUris.isEmpty()) {
            return@withContext ShelfScanOutcome(candidates = emptyList())
        }

        val accumulatedCandidates = mutableListOf<BookCandidate>()
        var usedGemini = false
        var usedGeminiFallback = false
        var processedPhotos = 0
        var lastError: String? = null
        var lastFraction = 0f

        fun emitProgress(
            photoIndexZeroBased: Int,
            stage: ScanStage,
            subFraction: Float = 0f,
            ocrCompleted: Int = 0,
            ocrTotal: Int = 3,
            matchedItems: Int = 0,
            totalItems: Int = 0,
            activeBookLabel: String? = null,
            geminiActive: Boolean = usedGemini
        ) {
            val nextFraction =
                ScanProgressCalculator.computeFraction(
                    photoIndexZeroBased = photoIndexZeroBased,
                    totalPhotos = photoUris.size,
                    stage = stage,
                    subFraction = subFraction,
                    previousFraction = lastFraction
                )
            lastFraction = nextFraction
            onProgress(
                ScanProgress(
                    currentPhotoIndex = (photoIndexZeroBased + 1).coerceIn(1, photoUris.size),
                    totalPhotos = photoUris.size,
                    stage = stage,
                    progressFraction = nextFraction,
                    ocrOrientationsCompleted = ocrCompleted,
                    ocrOrientationsTotal = ocrTotal,
                    matchedItemsInPhoto = matchedItems,
                    totalItemsInPhoto = totalItems,
                    activeBookLabel = activeBookLabel,
                    detectedCount = accumulatedCandidates.size,
                    usedGemini = geminiActive
                )
            )
        }

        photoUris.forEachIndexed { photoIndex, uri ->
            currentCoroutineContext().ensureActive()
            emitProgress(
                photoIndexZeroBased = photoIndex,
                stage = ScanStage.READING_IMAGE,
                subFraction = 0.1f
            )

            val bitmap = ShelfImageDecoder.decodeOrientedBitmap(context, uri)
            if (bitmap == null) {
                processedPhotos++
                return@forEachIndexed
            }

            emitProgress(
                photoIndexZeroBased = photoIndex,
                stage = ScanStage.READING_IMAGE,
                subFraction = 1.0f
            )

            try {
                val photoCandidates =
                    scanSingleBitmap(
                        bitmap = bitmap,
                        photoIndex = photoIndex,
                        preferences = preferences,
                        emitProgress = { stage, sub, ocrDone, ocrTot, matched, total, label, gemini ->
                            emitProgress(
                                photoIndexZeroBased = photoIndex,
                                stage = stage,
                                subFraction = sub,
                                ocrCompleted = ocrDone,
                                ocrTotal = ocrTot,
                                matchedItems = matched,
                                totalItems = total,
                                activeBookLabel = label,
                                geminiActive = gemini
                            )
                        },
                        onCandidateResolved = { candidate ->
                            accumulatedCandidates.add(candidate)
                            onCandidateFound(candidate)
                        },
                        onGeminiSucceeded = { usedGemini = true },
                        onGeminiFallback = { err ->
                            usedGeminiFallback = true
                            lastError = err
                        }
                    )
                if (photoCandidates.isEmpty()) {
                    emitProgress(
                        photoIndexZeroBased = photoIndex,
                        stage = ScanStage.MATCHING_CATALOG,
                        subFraction = 1.0f
                    )
                }
                processedPhotos++
            } finally {
                bitmap.recycle()
            }
        }

        currentCoroutineContext().ensureActive()
        emitProgress(
            photoIndexZeroBased = photoUris.size - 1,
            stage = ScanStage.FINALIZING,
            subFraction = 0.5f
        )

        val deduplicated =
            AuthorBibliographyMatcher.deduplicateAndAnnotateCandidates(
                candidates = accumulatedCandidates,
                existingLibraryBooks = existingBooks
            )

        emitProgress(
            photoIndexZeroBased = photoUris.size - 1,
            stage = ScanStage.FINALIZING,
            subFraction = 1.0f
        )

        ShelfScanOutcome(
            candidates = deduplicated,
            usedGemini = usedGemini,
            usedGeminiFallbackToOcr = usedGeminiFallback,
            processedPhotos = processedPhotos,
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
        preferences: UserPreferences,
        emitProgress: (
            stage: ScanStage,
            subFraction: Float,
            ocrCompleted: Int,
            ocrTotal: Int,
            matchedItems: Int,
            totalItems: Int,
            activeBookLabel: String?,
            geminiActive: Boolean
        ) -> Unit,
        onCandidateResolved: (BookCandidate) -> Unit,
        onGeminiSucceeded: () -> Unit,
        onGeminiFallback: (String?) -> Unit
    ): List<BookCandidate> {
        val shouldTryGemini =
            when (preferences.scanMode) {
                ScanMode.GEMINI_VISION -> preferences.hasGeminiApiKey
                ScanMode.AUTO -> preferences.hasGeminiApiKey
                ScanMode.ON_DEVICE_OCR -> false
            }

        if (shouldTryGemini) {
            currentCoroutineContext().ensureActive()
            emitProgress(ScanStage.RUNNING_GEMINI, 0.15f, 0, 3, 0, 0, null, true)
            val jpegBytes = ShelfImageDecoder.compressToJpeg(bitmap)
            val geminiResult =
                geminiVisionBookClient.recognizeBooks(
                    imageJpegBytes = jpegBytes,
                    apiKey = preferences.geminiApiKey,
                    model = preferences.geminiModel
                )
            currentCoroutineContext().ensureActive()

            val detected = geminiResult.getOrNull()
            if (detected != null) {
                onGeminiSucceeded()
                emitProgress(ScanStage.RUNNING_GEMINI, 1.0f, 0, 3, 0, detected.size, null, true)
                val resolved = mutableListOf<BookCandidate>()
                val total = detected.size
                detected.forEachIndexed { index, item ->
                    currentCoroutineContext().ensureActive()
                    emitProgress(
                        ScanStage.MATCHING_CATALOG,
                        index.toFloat() / total.coerceAtLeast(1).toFloat(),
                        0,
                        3,
                        index,
                        total,
                        item.title,
                        true
                    )
                    val enriched =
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
                    resolved.add(enriched)
                    onCandidateResolved(enriched)
                    emitProgress(
                        ScanStage.MATCHING_CATALOG,
                        (index + 1).toFloat() / total.coerceAtLeast(1).toFloat(),
                        0,
                        3,
                        index + 1,
                        total,
                        enriched.title,
                        true
                    )
                }
                return resolved
            }

            if (preferences.scanMode == ScanMode.GEMINI_VISION) {
                onGeminiFallback(geminiResult.exceptionOrNull()?.message)
                return emptyList()
            }
            onGeminiFallback(geminiResult.exceptionOrNull()?.message)
        }

        currentCoroutineContext().ensureActive()
        emitProgress(ScanStage.RUNNING_OCR, 0.05f, 0, 3, 0, 0, null, false)
        val ocrBlocks =
            mlKitTextExtractor.extractBlocksMultiOrientation(bitmap) { completed, total ->
                emitProgress(
                    ScanStage.RUNNING_OCR,
                    completed.toFloat() / total.coerceAtLeast(1).toFloat() * 0.90f,
                    completed,
                    total,
                    0,
                    0,
                    null,
                    false
                )
            }
        currentCoroutineContext().ensureActive()
        val spineCandidates = SpineCandidateExtractor.extractCandidates(ocrBlocks)
        emitProgress(ScanStage.RUNNING_OCR, 1.0f, 3, 3, 0, spineCandidates.size, null, false)

        val resolved = mutableListOf<BookCandidate>()
        val totalSpines = spineCandidates.size
        spineCandidates.forEachIndexed { index, spine ->
            currentCoroutineContext().ensureActive()
            emitProgress(
                ScanStage.MATCHING_CATALOG,
                index.toFloat() / totalSpines.coerceAtLeast(1).toFloat(),
                3,
                3,
                index,
                totalSpines,
                spine.queryTitle,
                false
            )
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
                onCandidateResolved(enriched)
            }
            emitProgress(
                ScanStage.MATCHING_CATALOG,
                (index + 1).toFloat() / totalSpines.coerceAtLeast(1).toFloat(),
                3,
                3,
                index + 1,
                totalSpines,
                enriched.title,
                false
            )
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
            try {
                findBestFuzzyCatalogMatch(
                    title = title,
                    authorHint = authorHint,
                    isbn = isbn,
                    spineRgb = spineRgb
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                null
            }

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
            currentCoroutineContext().ensureActive()
            catalogService.searchByIsbn(isbn)?.let { addAllUnique(listOf(it)) }
        }

        val searchQueries = FuzzyBookMatcher.generateSearchQueries(title, authorHint)
        for (searchQuery in searchQueries) {
            currentCoroutineContext().ensureActive()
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
            currentCoroutineContext().ensureActive()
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
                currentCoroutineContext().ensureActive()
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
