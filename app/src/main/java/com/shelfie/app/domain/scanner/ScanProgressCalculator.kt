package com.shelfie.app.domain.scanner

import com.shelfie.app.domain.matching.FuzzyBookMatcher
import com.shelfie.app.domain.model.BookCandidate
import kotlin.math.max
import kotlin.math.roundToInt

enum class ScanStage {
    READING_IMAGE,
    RUNNING_GEMINI,
    RUNNING_OCR,
    MATCHING_CATALOG,
    FINALIZING
}

enum class ScanStepState {
    PENDING,
    ACTIVE,
    COMPLETED
}

data class ScanProgress(
    val currentPhotoIndex: Int,
    val totalPhotos: Int,
    val stage: ScanStage,
    val progressFraction: Float,
    val ocrOrientationsCompleted: Int = 0,
    val ocrOrientationsTotal: Int = 3,
    val matchedItemsInPhoto: Int = 0,
    val totalItemsInPhoto: Int = 0,
    val activeBookLabel: String? = null,
    val detectedCount: Int = 0,
    val usedGemini: Boolean = false,
    val activeParallelWorkers: Int = 0,
    val isRateLimited: Boolean = false
) {
    val percent: Int get() = (progressFraction * 100f).roundToInt().coerceIn(0, 100)
}

data class ScanSummary(
    val cancelled: Boolean,
    val finalPercent: Int,
    val totalPhotos: Int,
    val processedPhotos: Int,
    val durationMillis: Long,
    val totalFound: Int,
    val catalogMatchedCount: Int,
    val colorMatchedCount: Int,
    val alreadyInLibraryCount: Int,
    val usedGemini: Boolean,
    val usedGeminiFallbackToOcr: Boolean
)

object ScanProgressCalculator {
    private const val PHOTOS_WEIGHT = 0.96f
    private const val READING_START = 0.00f
    private const val READING_END = 0.08f
    private const val RECOGNITION_END = 0.32f
    private const val MATCHING_END = 1.00f

    /**
     * Computes a single photo's local progress fraction in [0f, 1f]:
     * image prep (0%..8%), OCR/Gemini (8%..32%), catalog & cover color matching (32%..100%).
     */
    fun computePhotoLocalFraction(stage: ScanStage, subFraction: Float): Float {
        val clampedSub = subFraction.coerceIn(0f, 1f)
        return when (stage) {
            ScanStage.READING_IMAGE ->
                READING_START + (READING_END - READING_START) * clampedSub
            ScanStage.RUNNING_GEMINI, ScanStage.RUNNING_OCR ->
                READING_END + (RECOGNITION_END - READING_END) * clampedSub
            ScanStage.MATCHING_CATALOG ->
                RECOGNITION_END + (MATCHING_END - RECOGNITION_END) * clampedSub
            ScanStage.FINALIZING -> 1.0f
        }
    }

    /**
     * Computes a strictly monotonic overall progress fraction in [0f, 1f] across pipelined
     * photos by averaging each photo's local progress fraction into the 0..96% band and
     * reserving 96..100% for final deduplication.
     */
    fun computeAggregateFraction(
        photoFractions: FloatArray,
        finalizingSubFraction: Float? = null,
        previousFraction: Float = 0f
    ): Float {
        val raw =
            if (finalizingSubFraction != null) {
                PHOTOS_WEIGHT + (1.0f - PHOTOS_WEIGHT) * finalizingSubFraction.coerceIn(0f, 1f)
            } else if (photoFractions.isEmpty()) {
                0f
            } else {
                var sum = 0f
                for (fraction in photoFractions) {
                    sum += fraction.coerceIn(0f, 1f)
                }
                PHOTOS_WEIGHT * (sum / photoFractions.size.toFloat())
            }
        return max(previousFraction, raw).coerceIn(0f, 1f)
    }

    /**
     * Computes a strictly monotonic overall progress fraction in [0f, 1f] across all photos,
     * weighted by real wall-clock stages: image prep (8%), OCR/Gemini (24%), per-book catalog
     * and cover color matching (68%), plus final deduplication (4%).
     */
    fun computeFraction(
        photoIndexZeroBased: Int,
        totalPhotos: Int,
        stage: ScanStage,
        subFraction: Float = 0f,
        previousFraction: Float = 0f
    ): Float {
        val safeTotalPhotos = totalPhotos.coerceAtLeast(1)
        val clampedSub = subFraction.coerceIn(0f, 1f)

        val raw =
            if (stage == ScanStage.FINALIZING) {
                PHOTOS_WEIGHT + (1.0f - PHOTOS_WEIGHT) * clampedSub
            } else {
                val safePhotoIdx = photoIndexZeroBased.coerceIn(0, safeTotalPhotos - 1)
                val photoSlice = PHOTOS_WEIGHT / safeTotalPhotos.toFloat()
                val photoBase = safePhotoIdx * photoSlice
                val localFraction = computePhotoLocalFraction(stage, clampedSub)
                photoBase + photoSlice * localFraction
            }

        return max(previousFraction, raw).coerceIn(0f, 1f)
    }

    /**
     * Maps the active [ScanProgress] stage to the visual state of each of the 4 fixed steps:
     * 0 = Image preparation, 1 = Recognition (OCR/Gemini), 2 = Catalog & cover color matching, 3 = Finalizing.
     */
    fun stepState(stage: ScanStage, stepIndex: Int): ScanStepState {
        val activeIndex =
            when (stage) {
                ScanStage.READING_IMAGE -> 0
                ScanStage.RUNNING_GEMINI, ScanStage.RUNNING_OCR -> 1
                ScanStage.MATCHING_CATALOG -> 2
                ScanStage.FINALIZING -> 3
            }
        return when {
            stepIndex < activeIndex -> ScanStepState.COMPLETED
            stepIndex == activeIndex -> ScanStepState.ACTIVE
            else -> ScanStepState.PENDING
        }
    }

    fun buildSummary(
        candidates: List<BookCandidate>,
        cancelled: Boolean,
        finalPercent: Int,
        totalPhotos: Int,
        processedPhotos: Int,
        durationMillis: Long,
        usedGemini: Boolean,
        usedGeminiFallbackToOcr: Boolean
    ): ScanSummary {
        val catalogMatched =
            candidates.count { candidate ->
                !candidate.coverUrl.isNullOrBlank() ||
                    !candidate.workKey.isNullOrBlank() ||
                    !candidate.isbn.isNullOrBlank()
            }
        val colorMatched =
            candidates.count { candidate ->
                (candidate.colorMatchScore ?: 0f) >= FuzzyBookMatcher.COLOR_MATCH_BADGE_THRESHOLD
            }
        val alreadyOwned = candidates.count { it.alreadyInLibrary }

        return ScanSummary(
            cancelled = cancelled,
            finalPercent = finalPercent.coerceIn(0, 100),
            totalPhotos = totalPhotos,
            processedPhotos = processedPhotos.coerceIn(0, totalPhotos),
            durationMillis = durationMillis.coerceAtLeast(0L),
            totalFound = candidates.size,
            catalogMatchedCount = catalogMatched,
            colorMatchedCount = colorMatched,
            alreadyInLibraryCount = alreadyOwned,
            usedGemini = usedGemini,
            usedGeminiFallbackToOcr = usedGeminiFallbackToOcr
        )
    }
}
