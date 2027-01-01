package com.shelfie.app.domain.matching

import com.shelfie.app.domain.model.CatalogBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FuzzyBookMatcherTest {
    @Test
    fun `matches book titles with OCR typos and missing Turkish diacritics`() {
        val score = FuzzyBookMatcher.titleSimilarity("Kurk Mantlu Madona", "Kürk Mantolu Madonna")
        assertTrue("Expected high fuzzy similarity, got $score", score >= 0.80f)

        val partialScore = FuzzyBookMatcher.titleSimilarity("TIP KANUNU", "El-Kanun fi't-Tıb: Tıp Kanunu")
        assertTrue("Expected strong partial spine match, got $partialScore", partialScore >= 0.75f)

        val splitSpaceScore = FuzzyBookMatcher.titleSimilarity("yagmur getiren fir tina", "yağmur getiren fırtına")
        assertTrue("Expected spaceless exact match, got $splitSpaceScore", splitSpaceScore >= 0.98f)

        val fusedSpaceScore = FuzzyBookMatcher.titleSimilarity("GOLGEKARDESUG", "Gölge Kardeşliği")
        assertTrue("Expected strong fused-word match, got $fusedSpaceScore", fusedSpaceScore >= 0.75f)
    }

    @Test
    fun `generates prioritized fallback queries for noisy spine text`() {
        val queries = FuzzyBookMatcher.generateSearchQueries("Kürk Mantlu Madona", "Sabahattin Ali")
        assertTrue(queries.size >= 3)
        assertEquals("Kürk Mantlu Madona", queries.first().query)
        assertEquals("Sabahattin Ali", queries.first().authorHint)
        assertTrue(queries.any { it.authorHint == null && it.query.contains("Kürk Mantlu") })
    }

    @Test
    fun `uses cover color similarity to pick the visually matching edition among close titles`() {
        val spineRedRgb = ColorSimilarity.rgb(160, 35, 38)
        val redCoverUrl = "https://example.com/dune-red.jpg"
        val blueCoverUrl = "https://example.com/dune-blue.jpg"

        val candidates =
            listOf(
                CatalogBook(
                    title = "Dune",
                    author = "Frank Herbert",
                    coverUrl = blueCoverUrl
                ),
                CatalogBook(
                    title = "Dune",
                    author = "Frank Herbert",
                    coverUrl = redCoverUrl
                )
            )

        val ranked =
            FuzzyBookMatcher.rankCandidates(
                queryTitle = "Dune",
                authorHint = "Frank Herbert",
                queryIsbn = null,
                spineRgb = spineRedRgb,
                candidates = candidates,
                coverRgbByUrl =
                mapOf(
                    blueCoverUrl to ColorSimilarity.rgb(30, 80, 190),
                    redCoverUrl to ColorSimilarity.rgb(178, 42, 40)
                )
            )

        assertEquals(redCoverUrl, ranked.first().book.coverUrl)
        assertTrue((ranked.first().colorScore ?: 0f) >= FuzzyBookMatcher.COLOR_MATCH_BADGE_THRESHOLD)
        assertTrue(ranked.first().totalScore > ranked[1].totalScore)
    }

    @Test
    fun `prevents color similarity from overriding an unrelated book title`() {
        val spineGreenRgb = ColorSimilarity.rgb(40, 145, 70)
        val unrelatedGreenUrl = "https://example.com/unrelated-green.jpg"
        val correctTitleBlueUrl = "https://example.com/correct-blue.jpg"

        val candidates =
            listOf(
                CatalogBook(
                    title = "Botanical Gardens Guide",
                    author = "Jane Doe",
                    coverUrl = unrelatedGreenUrl
                ),
                CatalogBook(
                    title = "Saatleri Ayarlama Enstitüsü",
                    author = "Ahmet Hamdi Tanpınar",
                    coverUrl = correctTitleBlueUrl
                )
            )

        val ranked =
            FuzzyBookMatcher.rankCandidates(
                queryTitle = "Saatleri Ayarlama Enstitus",
                authorHint = "Tanpinar",
                queryIsbn = null,
                spineRgb = spineGreenRgb,
                candidates = candidates,
                coverRgbByUrl =
                mapOf(
                    unrelatedGreenUrl to ColorSimilarity.rgb(42, 148, 72),
                    correctTitleBlueUrl to ColorSimilarity.rgb(35, 60, 175)
                )
            )

        assertEquals("Saatleri Ayarlama Enstitüsü", ranked.first().book.title)
    }
}
