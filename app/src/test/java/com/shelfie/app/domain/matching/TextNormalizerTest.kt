package com.shelfie.app.domain.matching

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextNormalizerTest {
    @Test
    fun `normalizes Turkish uppercase and lowercase characters consistently`() {
        assertEquals("kurk mantolu madonna", TextNormalizer.normalize("Kürk Mantolu Madonna"))
        assertEquals("kurk mantolu madonna", TextNormalizer.normalize("KÜRK MANTOLU MADONNA"))
        assertEquals("istanbul hatirasi", TextNormalizer.normalize("İstanbul Hatırası"))
        assertEquals("cagdas siir", TextNormalizer.normalize("Çağdaş Şiir"))
    }

    @Test
    fun `strips edition parentheticals and subtitles from titles`() {
        assertEquals(
            "kurk mantolu madonna",
            TextNormalizer.normalizeTitle("Kürk Mantolu Madonna (Roman)")
        )
        assertEquals(
            "dune",
            TextNormalizer.normalizeTitle("Dune: Deluxe Collector's Edition")
        )
        assertEquals(
            "tutunamayanlar",
            TextNormalizer.normalizeTitle("Tutunamayanlar - Bütün Eserleri [Ciltli]")
        )
    }

    @Test
    fun `extracts and normalizes ISBN-13 and ISBN-10`() {
        assertEquals(
            "9789753638029",
            TextNormalizer.extractIsbn("ISBN 978-975-363-802-9 Yapı Kredi")
        )
        assertEquals(
            "0141036141",
            TextNormalizer.extractIsbn("Code 0-14-103614-1 Penguin")
        )
        assertNull(TextNormalizer.extractIsbn("No isbn here 12345"))
    }
}
