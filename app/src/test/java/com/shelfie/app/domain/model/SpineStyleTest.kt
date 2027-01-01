package com.shelfie.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpineStyleTest {
    @Test
    fun darkTextOnLightBackgroundAndLightTextOnDark() {
        assertEquals(0x1B1B1B, SpineStyle.contrastingTextRgb(0xF5F0E0))
        assertEquals(0xFFFFFF, SpineStyle.contrastingTextRgb(0x1F2A44))
    }

    @Test
    fun chosenTextColorMeetsReadableContrast() {
        listOf(0xFF0000, 0x00AA00, 0x0000FF, 0xFFFF00, 0x808080, 0x8C3B2E).forEach { bg ->
            val text = SpineStyle.contrastingTextRgb(bg)
            assertTrue("bg=$bg", SpineStyle.contrastRatio(bg, text) >= 3.0)
        }
    }

    @Test
    fun sizesAreDeterministicAndWithinBounds() {
        repeat(200) { i ->
            val seed = "book-$i"
            assertEquals(SpineStyle.widthDp(seed), SpineStyle.widthDp(seed))
            assertEquals(SpineStyle.heightDp(seed), SpineStyle.heightDp(seed))
            assertTrue(SpineStyle.widthDp(seed) in SpineStyle.MIN_WIDTH_DP..SpineStyle.MAX_WIDTH_DP)
            assertTrue(SpineStyle.heightDp(seed) in SpineStyle.MIN_HEIGHT_DP..SpineStyle.MAX_HEIGHT_DP)
        }
    }

    @Test
    fun sizesVaryAcrossBooks() {
        val widths = (0 until 50).map { SpineStyle.widthDp("b$it") }.toSet()
        assertTrue(widths.size > 3)
    }

    @Test
    fun spineColorUsesCoverColorOrFallbackPalette() {
        assertEquals(0x336699, SpineStyle.spineColorRgb(0xFF336699.toInt(), "x"))
        val fallback = SpineStyle.spineColorRgb(null, "Some Title")
        assertTrue(fallback in SpineStyle.FALLBACK_PALETTE.toList())
        assertEquals(fallback, SpineStyle.spineColorRgb(null, "Some Title"))
    }

    @Test
    fun shelfViewStyleParsesCurrentAndLegacyPreferenceValues() {
        assertEquals(ShelfViewStyle.SPINE, ShelfViewStyle.fromStoredName("SPINE"))
        assertEquals(ShelfViewStyle.SPINE, ShelfViewStyle.fromStoredName("SPINE_3D"))
        assertEquals(ShelfViewStyle.COVER, ShelfViewStyle.fromStoredName("COVER"))
        assertEquals(ShelfViewStyle.COVER, ShelfViewStyle.fromStoredName("FLAT_COVERS"))
        assertEquals(ShelfViewStyle.SPINE, ShelfViewStyle.fromStoredName(null))
        assertEquals(ShelfViewStyle.SPINE, ShelfViewStyle.fromStoredName("UNKNOWN"))
    }
}
