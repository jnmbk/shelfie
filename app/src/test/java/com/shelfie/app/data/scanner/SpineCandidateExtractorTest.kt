package com.shelfie.app.data.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpineCandidateExtractorTest {
    @Test
    fun `filters publisher imprints and extracts title with author hint`() {
        val blocks =
            listOf(
                OcrBlock(
                    text = "YAPI KREDİ YAYINLARI",
                    left = 10,
                    top = 10,
                    right = 100,
                    bottom = 30,
                    rotationDegrees = 90
                ),
                OcrBlock(
                    text = "Sabahattin Ali - Kürk Mantolu Madonna",
                    left = 10,
                    top = 100,
                    right = 300,
                    bottom = 140,
                    rotationDegrees = 90
                ),
                OcrBlock(
                    text = "PENGUIN CLASSICS",
                    left = 10,
                    top = 210,
                    right = 150,
                    bottom = 240,
                    rotationDegrees = 90
                ),
                OcrBlock(
                    text = "Crime and Punishment",
                    left = 10,
                    top = 300,
                    right = 260,
                    bottom = 335,
                    rotationDegrees = 90
                )
            )

        val candidates = SpineCandidateExtractor.extractCandidates(blocks)

        assertEquals(2, candidates.size)
        assertFalse(candidates.any { it.queryTitle.contains("YAPI", ignoreCase = true) })
        assertFalse(candidates.any { it.queryTitle.contains("PENGUIN", ignoreCase = true) })

        val madonna = candidates.first { it.queryTitle.contains("Madonna") }
        assertEquals("Kürk Mantolu Madonna", madonna.queryTitle)
        assertEquals("Sabahattin Ali", madonna.authorHint)
    }

    @Test
    fun `deduplicates identical spine text detected across multiple rotations`() {
        val blocks =
            listOf(
                OcrBlock(text = "İnce Memed", rotationDegrees = 0),
                OcrBlock(text = "INCE MEMED", rotationDegrees = 90),
                OcrBlock(text = "ISBN 978-975-08-0714-5", rotationDegrees = 270)
            )

        val candidates = SpineCandidateExtractor.extractCandidates(blocks)

        assertEquals(2, candidates.size)
        assertTrue(candidates.any { it.isbn == "9789750807145" })
    }
}
