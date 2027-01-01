package com.shelfie.app.domain.scanner

import com.shelfie.app.domain.matching.FuzzyBookMatcher
import com.shelfie.app.domain.model.BookCandidate
import com.shelfie.app.domain.model.RecognitionSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanProgressCalculatorTest {
    @Test
    fun `single photo progresses smoothly and reaches 100 percent at finalizing`() {
        var fraction = 0f
        val samples = mutableListOf<Float>()

        fraction = ScanProgressCalculator.computeFraction(0, 1, ScanStage.READING_IMAGE, 0.1f, fraction)
        samples += fraction
        fraction = ScanProgressCalculator.computeFraction(0, 1, ScanStage.READING_IMAGE, 1.0f, fraction)
        samples += fraction

        for (orientation in 1..3) {
            fraction =
                ScanProgressCalculator.computeFraction(
                    photoIndexZeroBased = 0,
                    totalPhotos = 1,
                    stage = ScanStage.RUNNING_OCR,
                    subFraction = orientation / 3f,
                    previousFraction = fraction
                )
            samples += fraction
        }

        for (book in 1..4) {
            fraction =
                ScanProgressCalculator.computeFraction(
                    photoIndexZeroBased = 0,
                    totalPhotos = 1,
                    stage = ScanStage.MATCHING_CATALOG,
                    subFraction = book / 4f,
                    previousFraction = fraction
                )
            samples += fraction
        }

        assertEquals(0.96f, fraction, 0.001f)

        fraction = ScanProgressCalculator.computeFraction(0, 1, ScanStage.FINALIZING, 0.5f, fraction)
        samples += fraction
        fraction = ScanProgressCalculator.computeFraction(0, 1, ScanStage.FINALIZING, 1.0f, fraction)
        samples += fraction

        assertEquals(1.0f, fraction, 0.0001f)
        for (i in 1 until samples.size) {
            assertTrue("Expected strictly increasing sample at $i: $samples", samples[i] > samples[i - 1])
        }
    }

    @Test
    fun `multi photo scan distributes 96 percent evenly across photos`() {
        val afterFirstPhoto =
            ScanProgressCalculator.computeFraction(
                photoIndexZeroBased = 0,
                totalPhotos = 2,
                stage = ScanStage.MATCHING_CATALOG,
                subFraction = 1.0f,
                previousFraction = 0f
            )
        assertEquals(0.48f, afterFirstPhoto, 0.001f)

        val secondPhotoOcrMid =
            ScanProgressCalculator.computeFraction(
                photoIndexZeroBased = 1,
                totalPhotos = 2,
                stage = ScanStage.RUNNING_OCR,
                subFraction = 0.5f,
                previousFraction = afterFirstPhoto
            )
        assertTrue("Expected second photo progress > 0.55, got $secondPhotoOcrMid", secondPhotoOcrMid > 0.55f)

        val afterSecondPhoto =
            ScanProgressCalculator.computeFraction(
                photoIndexZeroBased = 1,
                totalPhotos = 2,
                stage = ScanStage.MATCHING_CATALOG,
                subFraction = 1.0f,
                previousFraction = secondPhotoOcrMid
            )
        assertEquals(0.96f, afterSecondPhoto, 0.001f)

        val done =
            ScanProgressCalculator.computeFraction(
                photoIndexZeroBased = 1,
                totalPhotos = 2,
                stage = ScanStage.FINALIZING,
                subFraction = 1.0f,
                previousFraction = afterSecondPhoto
            )
        assertEquals(1.0f, done, 0.0001f)
    }

    @Test
    fun `progress never moves backward when Gemini falls back to OCR`() {
        val duringGemini =
            ScanProgressCalculator.computeFraction(
                photoIndexZeroBased = 0,
                totalPhotos = 1,
                stage = ScanStage.RUNNING_GEMINI,
                subFraction = 0.5f,
                previousFraction = 0f
            )
        val fallbackToOcrStart =
            ScanProgressCalculator.computeFraction(
                photoIndexZeroBased = 0,
                totalPhotos = 1,
                stage = ScanStage.RUNNING_OCR,
                subFraction = 0.0f,
                previousFraction = duringGemini
            )
        assertEquals(duringGemini, fallbackToOcrStart, 0.0001f)

        val progress =
            ScanProgress(
                currentPhotoIndex = 1,
                totalPhotos = 1,
                stage = ScanStage.RUNNING_OCR,
                progressFraction = fallbackToOcrStart
            )
        assertTrue(progress.percent in 1..100)
    }

    @Test
    fun `stepState maps every scan stage cleanly across the four checklist steps`() {
        assertEquals(ScanStepState.ACTIVE, ScanProgressCalculator.stepState(ScanStage.READING_IMAGE, 0))
        assertEquals(ScanStepState.PENDING, ScanProgressCalculator.stepState(ScanStage.READING_IMAGE, 1))

        assertEquals(ScanStepState.COMPLETED, ScanProgressCalculator.stepState(ScanStage.RUNNING_GEMINI, 0))
        assertEquals(ScanStepState.ACTIVE, ScanProgressCalculator.stepState(ScanStage.RUNNING_GEMINI, 1))
        assertEquals(ScanStepState.PENDING, ScanProgressCalculator.stepState(ScanStage.RUNNING_GEMINI, 2))

        assertEquals(ScanStepState.COMPLETED, ScanProgressCalculator.stepState(ScanStage.RUNNING_OCR, 0))
        assertEquals(ScanStepState.ACTIVE, ScanProgressCalculator.stepState(ScanStage.RUNNING_OCR, 1))

        assertEquals(ScanStepState.COMPLETED, ScanProgressCalculator.stepState(ScanStage.MATCHING_CATALOG, 1))
        assertEquals(ScanStepState.ACTIVE, ScanProgressCalculator.stepState(ScanStage.MATCHING_CATALOG, 2))
        assertEquals(ScanStepState.PENDING, ScanProgressCalculator.stepState(ScanStage.MATCHING_CATALOG, 3))

        assertEquals(ScanStepState.COMPLETED, ScanProgressCalculator.stepState(ScanStage.FINALIZING, 2))
        assertEquals(ScanStepState.ACTIVE, ScanProgressCalculator.stepState(ScanStage.FINALIZING, 3))
    }

    @Test
    fun `buildSummary computes catalog, color, and library counts for completed and cancelled scans`() {
        val candidates =
            listOf(
                BookCandidate(
                    title = "Kürk Mantolu Madonna",
                    author = "Sabahattin Ali",
                    coverUrl = "https://example.com/cover1.jpg",
                    colorMatchScore = FuzzyBookMatcher.COLOR_MATCH_BADGE_THRESHOLD + 0.1f,
                    alreadyInLibrary = true,
                    source = RecognitionSource.ML_KIT_OCR
                ),
                BookCandidate(
                    title = "İnce Memed",
                    author = "Yaşar Kemal",
                    isbn = "9789750807145",
                    colorMatchScore = 0.25f,
                    alreadyInLibrary = false,
                    source = RecognitionSource.ML_KIT_OCR
                ),
                BookCandidate(
                    title = "Unmatched Spine Text",
                    author = "",
                    source = RecognitionSource.ML_KIT_OCR
                )
            )

        val completed =
            ScanProgressCalculator.buildSummary(
                candidates = candidates,
                cancelled = false,
                finalPercent = 100,
                totalPhotos = 2,
                processedPhotos = 2,
                durationMillis = 8_400L,
                usedGemini = false,
                usedGeminiFallbackToOcr = false
            )

        assertFalse(completed.cancelled)
        assertEquals(100, completed.finalPercent)
        assertEquals(3, completed.totalFound)
        assertEquals(2, completed.catalogMatchedCount)
        assertEquals(1, completed.colorMatchedCount)
        assertEquals(1, completed.alreadyInLibraryCount)
        assertEquals(8_400L, completed.durationMillis)

        val cancelled =
            ScanProgressCalculator.buildSummary(
                candidates = candidates.take(1),
                cancelled = true,
                finalPercent = 55,
                totalPhotos = 2,
                processedPhotos = 1,
                durationMillis = 4_200L,
                usedGemini = false,
                usedGeminiFallbackToOcr = true
            )

        assertTrue(cancelled.cancelled)
        assertEquals(55, cancelled.finalPercent)
        assertEquals(1, cancelled.totalFound)
        assertEquals(1, cancelled.catalogMatchedCount)
        assertEquals(1, cancelled.colorMatchedCount)
        assertEquals(1, cancelled.alreadyInLibraryCount)
        assertTrue(cancelled.usedGeminiFallbackToOcr)
    }

    @Test
    fun `computeAggregateFraction merges overlapping pipelined photos monotonically`() {
        val fractions = FloatArray(2)
        var overall = 0f

        // Photo 0 finishes OCR (0.32) while Photo 1 has not started (0.0)
        fractions[0] = ScanProgressCalculator.computePhotoLocalFraction(ScanStage.RUNNING_OCR, 1.0f)
        overall = ScanProgressCalculator.computeAggregateFraction(fractions, previousFraction = overall)
        assertEquals(0.96f * (0.32f / 2f), overall, 0.001f)

        // Photo 0 matches half its books (0.66) while Photo 1 runs OCR halfway (0.20) in parallel
        fractions[0] = ScanProgressCalculator.computePhotoLocalFraction(ScanStage.MATCHING_CATALOG, 0.5f)
        fractions[1] = ScanProgressCalculator.computePhotoLocalFraction(ScanStage.RUNNING_OCR, 0.5f)
        val overlapped = ScanProgressCalculator.computeAggregateFraction(fractions, previousFraction = overall)
        assertTrue("Expected overlapped progress > $overall, got $overlapped", overlapped > overall)
        overall = overlapped

        // Both photos complete catalog matching -> 96%
        fractions[0] = 1.0f
        fractions[1] = 1.0f
        overall = ScanProgressCalculator.computeAggregateFraction(fractions, previousFraction = overall)
        assertEquals(0.96f, overall, 0.001f)

        // Finalizing reaches 100%
        overall =
            ScanProgressCalculator.computeAggregateFraction(
                fractions,
                finalizingSubFraction = 1.0f,
                previousFraction = overall
            )
        assertEquals(1.0f, overall, 0.0001f)
    }
}
