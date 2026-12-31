package com.shelfie.app.domain.matching

import java.text.Normalizer
import java.util.Locale

object TextNormalizer {
    private val combiningMarksRegex = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val parentheticalNoiseRegex = Regex("[(\\[{][^)\\]}]*[)\\]}]")
    private val nonAlphanumericRegex = Regex("[^a-z0-9\\s]+")
    private val whitespaceRegex = Regex("\\s+")
    private val isbn13Regex = Regex("\\b97[89][-\\s]?\\d{1,5}[-\\s]?\\d{1,7}[-\\s]?\\d{1,7}[-\\s]?\\d\\b")
    private val isbn10Regex = Regex("\\b\\d{1,5}[-\\s]?\\d{1,7}[-\\s]?\\d{1,7}[-\\s]?[\\dXx]\\b")

    private val stopWords =
        setOf(
            "the",
            "a",
            "an",
            "of",
            "and",
            "to",
            "in",
            "ve",
            "ile",
            "bir",
            "roman",
            "oyku",
            "hikaye",
            "siir",
            "deneme",
            "novel",
            "edition",
            "baski",
            "cilt"
        )

    fun normalize(text: String): String {
        if (text.isBlank()) return ""
        val turkishFolded =
            text
                .replace('İ', 'i')
                .replace('I', 'i')
                .replace('ı', 'i')
                .replace('Ş', 's')
                .replace('ş', 's')
                .replace('Ğ', 'g')
                .replace('ğ', 'g')
                .replace('Ü', 'u')
                .replace('ü', 'u')
                .replace('Ö', 'o')
                .replace('ö', 'o')
                .replace('Ç', 'c')
                .replace('ç', 'c')
                .lowercase(Locale.ROOT)

        val decomposed = Normalizer.normalize(turkishFolded, Normalizer.Form.NFD)
        val ascii = combiningMarksRegex.replace(decomposed, "")
        return nonAlphanumericRegex
            .replace(ascii, " ")
            .replace(whitespaceRegex, " ")
            .trim()
    }

    fun normalizeTitle(title: String): String {
        val withoutParens = parentheticalNoiseRegex.replace(title, " ")
        val mainSegment =
            withoutParens
                .substringBefore(':')
                .substringBefore(" - ")
                .substringBefore(" / ")
                .ifBlank { withoutParens }
        return normalize(mainSegment)
    }

    fun normalizeAuthor(author: String): String = normalize(author)

    fun normalizeIsbn(isbn: String?): String? {
        if (isbn.isNullOrBlank()) return null
        val cleaned = isbn.filter { it.isDigit() || it == 'X' || it == 'x' }.uppercase(Locale.ROOT)
        return if (cleaned.length == 10 || cleaned.length == 13) cleaned else null
    }

    fun extractIsbn(rawText: String): String? {
        val match13 = isbn13Regex.find(rawText)?.value
        if (match13 != null) {
            return normalizeIsbn(match13)
        }
        val match10 = isbn10Regex.find(rawText)?.value
        return normalizeIsbn(match10)
    }

    fun significantTokens(text: String): Set<String> {
        val tokens =
            normalizeTitle(text)
                .split(' ')
                .filter { it.length >= 2 }
        val filtered = tokens.filterNot { it in stopWords }.toSet()
        return filtered.ifEmpty { tokens.toSet() }
    }
}
