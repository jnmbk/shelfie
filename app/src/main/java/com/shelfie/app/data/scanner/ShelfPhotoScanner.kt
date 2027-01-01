package com.shelfie.app.data.scanner

import android.content.Context
import android.net.Uri
import com.shelfie.app.data.local.UserPreferences
import com.shelfie.app.data.remote.BookCatalogService
import com.shelfie.app.data.remote.CachingBookCatalogService
import com.shelfie.app.data.remote.CatalogRateLimitBus
import com.shelfie.app.data.remote.CatalogRateLimitListener
import com.shelfie.app.domain.matching.AuthorBibliographyMatcher
import com.shelfie.app.domain.matching.FuzzyBookMatcher
import com.shelfie.app.domain.matching.ScoredCatalogMatch
import com.shelfie.app.domain.matching.TextNormalizer
import com.shelfie.app.domain.model.Book
import com.shelfie.app.domain.model.BookCandidate
import com.shelfie.app.domain.model.CatalogBook
import com.shelfie.app.domain.model.RecognitionSource
import com.shelfie.app.domain.model.ScanMode
import com.shelfie.app.domain.scanner.AdaptiveConcurrencyLimiter
import com.shelfie.app.domain.scanner.ScanProgress
import com.shelfie.app.domain.scanner.ScanProgressCalculator
import com.shelfie.app.domain.scanner.ScanStage
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

data class ShelfScanOutcome(
    val candidates: List<BookCandidate>,
    val usedGemini: Boolean = false,
    val usedGeminiFallbackToOcr: Boolean = false,
    val processedPhotos: Int = 0,
    val errorMessage: String? = null
)

private data class ExtractedRawBook(
    val title: String,
    val authorHint: String?,
    val isbn: String?,
    val rawText: String,
    val confidence: Float,
    val dominantSpineRgb: Int?,
    val source: RecognitionSource,
    val alwaysKeep: Boolean
)

class ShelfPhotoScanner(
    private val context: Context,
    private val mlKitTextExtractor: MlKitTextExtractor,
    private val geminiVisionBookClient: GeminiVisionBookClient,
    private val catalogService: BookCatalogService,
    private val coverColorSampler: BookCoverColorSampler? = null,
    private val rateLimitBus: CatalogRateLimitBus? = null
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

        val scanCatalogService = CachingBookCatalogService(catalogService)
        val bookLimiter =
            AdaptiveConcurrencyLimiter(
                maxPermits = DEFAULT_BOOK_CONCURRENCY,
                throttledPermits = THROTTLED_BOOK_CONCURRENCY
            )
        val rateLimitListener =
            object : CatalogRateLimitListener {
                override fun onCatalogRateLimited(host: String) {
                    bookLimiter.onRateLimited()
                }

                override fun onCatalogRequestSucceeded(host: String) {
                    bookLimiter.onSuccess()
                }
            }
        rateLimitBus?.register(rateLimitListener)

        val accumulatedCandidates = mutableListOf<BookCandidate>()
        val candidatesLock = Any()
        val usedGemini = AtomicBoolean(false)
        val usedGeminiFallback = AtomicBoolean(false)
        val processedPhotos = AtomicInteger(0)
        val lastError = AtomicReference<String?>(null)

        val progressLock = Any()
        val photoFractions = FloatArray(photoUris.size)
        var lastFraction = 0f
        var highestPhotoStarted = 0
        var lastRecognitionStage = ScanStage.READING_IMAGE
        var lastOcrCompleted = 0
        var lastOcrTotal = 3
        var totalDiscoveredBooks = 0
        var totalMatchedBooks = 0
        var activeMatchingWorkers = 0
        var latestBookLabel: String? = null

        fun emitSnapshotLocked(finalizingSub: Float? = null) {
            val nextFraction =
                ScanProgressCalculator.computeAggregateFraction(
                    photoFractions = photoFractions,
                    finalizingSubFraction = finalizingSub,
                    previousFraction = lastFraction
                )
            lastFraction = nextFraction

            val effectiveStage =
                when {
                    finalizingSub != null -> ScanStage.FINALIZING
                    activeMatchingWorkers > 0 ||
                        (totalDiscoveredBooks > 0 && totalMatchedBooks < totalDiscoveredBooks) ->
                        ScanStage.MATCHING_CATALOG
                    else -> lastRecognitionStage
                }

            val detectedSize = synchronized(candidatesLock) { accumulatedCandidates.size }
            onProgress(
                ScanProgress(
                    currentPhotoIndex = (highestPhotoStarted + 1).coerceIn(1, photoUris.size),
                    totalPhotos = photoUris.size,
                    stage = effectiveStage,
                    progressFraction = nextFraction,
                    ocrOrientationsCompleted = lastOcrCompleted,
                    ocrOrientationsTotal = lastOcrTotal,
                    matchedItemsInPhoto = totalMatchedBooks,
                    totalItemsInPhoto = totalDiscoveredBooks,
                    activeBookLabel = latestBookLabel,
                    detectedCount = detectedSize,
                    usedGemini = usedGemini.get(),
                    activeParallelWorkers = activeMatchingWorkers,
                    isRateLimited = bookLimiter.isThrottled()
                )
            )
        }

        fun updatePhotoStage(
            photoIndex: Int,
            stage: ScanStage,
            subFraction: Float,
            ocrCompleted: Int? = null,
            ocrTotal: Int? = null
        ) {
            synchronized(progressLock) {
                highestPhotoStarted = max(highestPhotoStarted, photoIndex)
                val local = ScanProgressCalculator.computePhotoLocalFraction(stage, subFraction)
                photoFractions[photoIndex] = max(photoFractions[photoIndex], local)
                if (stage != ScanStage.MATCHING_CATALOG) {
                    lastRecognitionStage = stage
                }
                if (ocrCompleted != null) lastOcrCompleted = ocrCompleted
                if (ocrTotal != null) lastOcrTotal = ocrTotal
                emitSnapshotLocked()
            }
        }

        fun registerPhotoDiscoveredBooks(photoIndex: Int, bookCount: Int) {
            synchronized(progressLock) {
                highestPhotoStarted = max(highestPhotoStarted, photoIndex)
                totalDiscoveredBooks += bookCount
                emitSnapshotLocked()
            }
        }

        fun onBookWorkerStarted(bookTitle: String) {
            synchronized(progressLock) {
                activeMatchingWorkers++
                if (latestBookLabel.isNullOrBlank()) {
                    latestBookLabel = bookTitle
                }
                emitSnapshotLocked()
            }
        }

        fun onBookWorkerCompleted(photoIndex: Int, doneInPhoto: Int, totalInPhoto: Int, resolvedTitle: String) {
            synchronized(progressLock) {
                totalMatchedBooks++
                latestBookLabel = resolvedTitle
                val sub = doneInPhoto.toFloat() / totalInPhoto.coerceAtLeast(1).toFloat()
                val local = ScanProgressCalculator.computePhotoLocalFraction(ScanStage.MATCHING_CATALOG, sub)
                photoFractions[photoIndex] = max(photoFractions[photoIndex], local)
                emitSnapshotLocked()
            }
        }

        fun onBookWorkerExited() {
            synchronized(progressLock) {
                if (activeMatchingWorkers > 0) {
                    activeMatchingWorkers--
                }
                emitSnapshotLocked()
            }
        }

        val shouldTryGemini =
            when (preferences.scanMode) {
                ScanMode.GEMINI_VISION -> preferences.hasGeminiApiKey
                ScanMode.AUTO -> preferences.hasGeminiApiKey
                ScanMode.ON_DEVICE_OCR -> false
            }

        // Pipelined producer-consumer:
        // - ML Kit OCR runs 1 photo at a time to stay RAM-safe while prior photos match books in parallel.
        // - Gemini Vision sends up to 2 compressed JPEGs concurrently, releasing bitmaps before network I/O.
        val recognitionSemaphore = Semaphore(if (shouldTryGemini) MAX_GEMINI_CONCURRENCY else MAX_OCR_CONCURRENCY)
        val ocrMutex = Mutex()

        try {
            coroutineScope {
                val matchingJobs = Collections.synchronizedList(mutableListOf<Job>())

                val photoJobs =
                    photoUris.mapIndexed { photoIndex, uri ->
                        launch {
                            currentCoroutineContext().ensureActive()
                            val extractedItems =
                                recognitionSemaphore.withPermit {
                                    extractItemsFromPhoto(
                                        uri = uri,
                                        photoIndex = photoIndex,
                                        preferences = preferences,
                                        shouldTryGemini = shouldTryGemini,
                                        ocrMutex = ocrMutex,
                                        updatePhotoStage = ::updatePhotoStage,
                                        onGeminiSucceeded = { usedGemini.set(true) },
                                        onGeminiFallback = { err ->
                                            usedGeminiFallback.set(true)
                                            lastError.set(err)
                                        }
                                    )
                                }

                            if (extractedItems.isEmpty()) {
                                updatePhotoStage(photoIndex, ScanStage.MATCHING_CATALOG, 1.0f)
                                processedPhotos.incrementAndGet()
                                return@launch
                            }

                            registerPhotoDiscoveredBooks(photoIndex, extractedItems.size)
                            val doneInPhotoCounter = AtomicInteger(0)
                            val totalInPhoto = extractedItems.size

                            extractedItems.forEachIndexed { orderInPhoto, rawItem ->
                                val job =
                                    launch {
                                        bookLimiter.withPermit {
                                            currentCoroutineContext().ensureActive()
                                            onBookWorkerStarted(rawItem.title)
                                            try {
                                                val enriched =
                                                    enrichCandidate(
                                                        catalog = scanCatalogService,
                                                        title = rawItem.title,
                                                        authorHint = rawItem.authorHint,
                                                        isbn = rawItem.isbn,
                                                        rawText = rawItem.rawText,
                                                        baseConfidence = rawItem.confidence,
                                                        spineRgb = rawItem.dominantSpineRgb,
                                                        source = rawItem.source,
                                                        photoIndex = photoIndex,
                                                        orderInPhoto = orderInPhoto
                                                    )
                                                val hasCatalogMatch =
                                                    !enriched.coverUrl.isNullOrBlank() ||
                                                        !enriched.workKey.isNullOrBlank() ||
                                                        !enriched.isbn.isNullOrBlank() ||
                                                        enriched.author.isNotBlank()
                                                if (rawItem.alwaysKeep ||
                                                    hasCatalogMatch ||
                                                    rawItem.title.length >= 5
                                                ) {
                                                    synchronized(candidatesLock) {
                                                        accumulatedCandidates.add(enriched)
                                                    }
                                                    onCandidateFound(enriched)
                                                }
                                                val doneCount = doneInPhotoCounter.incrementAndGet()
                                                onBookWorkerCompleted(
                                                    photoIndex = photoIndex,
                                                    doneInPhoto = doneCount,
                                                    totalInPhoto = totalInPhoto,
                                                    resolvedTitle = enriched.title
                                                )
                                            } finally {
                                                onBookWorkerExited()
                                            }
                                        }
                                    }
                                matchingJobs.add(job)
                            }
                            processedPhotos.incrementAndGet()
                        }
                    }

                photoJobs.joinAll()
                matchingJobs.toList().joinAll()
            }

            currentCoroutineContext().ensureActive()
            synchronized(progressLock) {
                emitSnapshotLocked(finalizingSub = 0.5f)
            }

            val orderedCandidates =
                synchronized(candidatesLock) {
                    accumulatedCandidates.sortedWith(
                        compareBy<BookCandidate>({ it.sourcePhotoIndex }, { it.orderInPhoto })
                    )
                }

            val deduplicated =
                AuthorBibliographyMatcher.deduplicateAndAnnotateCandidates(
                    candidates = orderedCandidates,
                    existingLibraryBooks = existingBooks
                )

            synchronized(progressLock) {
                emitSnapshotLocked(finalizingSub = 1.0f)
            }

            ShelfScanOutcome(
                candidates = deduplicated,
                usedGemini = usedGemini.get(),
                usedGeminiFallbackToOcr = usedGeminiFallback.get(),
                processedPhotos = processedPhotos.get(),
                errorMessage = lastError.get()
            )
        } finally {
            rateLimitBus?.unregister(rateLimitListener)
        }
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

    private suspend fun extractItemsFromPhoto(
        uri: Uri,
        photoIndex: Int,
        preferences: UserPreferences,
        shouldTryGemini: Boolean,
        ocrMutex: Mutex,
        updatePhotoStage: (
            photoIndex: Int,
            stage: ScanStage,
            subFraction: Float,
            ocrCompleted: Int?,
            ocrTotal: Int?
        ) -> Unit,
        onGeminiSucceeded: () -> Unit,
        onGeminiFallback: (String?) -> Unit
    ): List<ExtractedRawBook> {
        currentCoroutineContext().ensureActive()
        updatePhotoStage(photoIndex, ScanStage.READING_IMAGE, 0.1f, null, null)

        if (shouldTryGemini) {
            // Decode and immediately release the bitmap before network I/O so up to 2 concurrent
            // Gemini requests never hold full-resolution bitmaps in memory simultaneously.
            val jpegBytes =
                ocrMutex.withLock {
                    currentCoroutineContext().ensureActive()
                    val bitmap = ShelfImageDecoder.decodeOrientedBitmap(context, uri) ?: return@withLock null
                    try {
                        updatePhotoStage(photoIndex, ScanStage.READING_IMAGE, 1.0f, null, null)
                        ShelfImageDecoder.compressToJpeg(bitmap)
                    } finally {
                        bitmap.recycle()
                    }
                } ?: return emptyList()

            currentCoroutineContext().ensureActive()
            updatePhotoStage(photoIndex, ScanStage.RUNNING_GEMINI, 0.25f, null, null)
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
                updatePhotoStage(photoIndex, ScanStage.RUNNING_GEMINI, 1.0f, null, null)
                return detected.map { item ->
                    ExtractedRawBook(
                        title = item.title,
                        authorHint = item.author.takeIf { it.isNotBlank() },
                        isbn = item.isbn,
                        rawText = "${item.title} ${item.author}".trim(),
                        confidence = item.confidence,
                        dominantSpineRgb = item.dominantSpineRgb,
                        source = RecognitionSource.GEMINI_VISION,
                        alwaysKeep = true
                    )
                }
            }

            onGeminiFallback(geminiResult.exceptionOrNull()?.message)
            if (preferences.scanMode == ScanMode.GEMINI_VISION) {
                return emptyList()
            }
        }

        // Guard on-device OCR with ocrMutex so at most one full-resolution bitmap runs ML Kit at a time.
        return ocrMutex.withLock {
            currentCoroutineContext().ensureActive()
            val bitmap = ShelfImageDecoder.decodeOrientedBitmap(context, uri) ?: return@withLock emptyList()
            try {
                updatePhotoStage(photoIndex, ScanStage.READING_IMAGE, 1.0f, null, null)
                currentCoroutineContext().ensureActive()
                updatePhotoStage(photoIndex, ScanStage.RUNNING_OCR, 0.05f, 0, 3)

                val ocrBlocks =
                    mlKitTextExtractor.extractBlocksMultiOrientation(bitmap) { completed, total ->
                        updatePhotoStage(
                            photoIndex,
                            ScanStage.RUNNING_OCR,
                            completed.toFloat() / total.coerceAtLeast(1).toFloat() * 0.90f,
                            completed,
                            total
                        )
                    }
                currentCoroutineContext().ensureActive()
                val spineCandidates = SpineCandidateExtractor.extractCandidates(ocrBlocks)
                updatePhotoStage(photoIndex, ScanStage.RUNNING_OCR, 1.0f, 3, 3)

                spineCandidates.map { spine ->
                    ExtractedRawBook(
                        title = spine.queryTitle,
                        authorHint = spine.authorHint,
                        isbn = spine.isbn,
                        rawText = spine.rawText,
                        confidence = spine.confidence,
                        dominantSpineRgb = spine.dominantSpineRgb,
                        source = RecognitionSource.ML_KIT_OCR,
                        alwaysKeep = false
                    )
                }
            } finally {
                bitmap.recycle()
            }
        }
    }

    private suspend fun enrichCandidate(
        catalog: BookCatalogService,
        title: String,
        authorHint: String?,
        isbn: String?,
        rawText: String,
        baseConfidence: Float,
        spineRgb: Int?,
        source: RecognitionSource,
        photoIndex: Int,
        orderInPhoto: Int
    ): BookCandidate {
        val scoredMatch =
            try {
                findBestFuzzyCatalogMatch(
                    catalog = catalog,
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
                sourcePhotoIndex = photoIndex,
                orderInPhoto = orderInPhoto
            )
        } else {
            BookCandidate(
                title = title,
                author = authorHint.orEmpty(),
                isbn = isbn,
                confidence = (baseConfidence - 0.15f).coerceAtLeast(0.30f),
                source = source,
                rawExtractedText = rawText,
                sourcePhotoIndex = photoIndex,
                orderInPhoto = orderInPhoto
            )
        }
    }

    private suspend fun findBestFuzzyCatalogMatch(
        catalog: BookCatalogService,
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
            catalog.searchByIsbn(isbn)?.let { addAllUnique(listOf(it)) }
        }

        val searchQueries = FuzzyBookMatcher.generateSearchQueries(title, authorHint)
        for (searchQuery in searchQueries) {
            currentCoroutineContext().ensureActive()
            val found = catalog.searchBooks(searchQuery.query, searchQuery.authorHint, limit = 8)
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
                val authorBooks = catalog.searchBooks(authorHint, null, limit = 10)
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

    companion object {
        const val DEFAULT_BOOK_CONCURRENCY = AdaptiveConcurrencyLimiter.DEFAULT_MAX_PERMITS
        const val THROTTLED_BOOK_CONCURRENCY = AdaptiveConcurrencyLimiter.DEFAULT_THROTTLED_PERMITS
        const val MAX_OCR_CONCURRENCY = 1
        const val MAX_GEMINI_CONCURRENCY = 2
    }
}
