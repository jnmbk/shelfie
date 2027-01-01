package com.shelfie.app.domain.matching

import com.shelfie.app.domain.model.CatalogBook
import kotlin.math.max
import kotlin.math.min

data class CatalogSearchQuery(val query: String, val authorHint: String? = null)

data class ScoredCatalogMatch(
    val book: CatalogBook,
    val totalScore: Float,
    val titleScore: Float,
    val authorScore: Float,
    val colorScore: Float? = null
)

object FuzzyBookMatcher {
    const val MIN_ACCEPTABLE_TITLE_SCORE = 0.48f
    const val MIN_TITLE_SCORE_WITH_STRONG_AUTHOR = 0.34f
    const val STRONG_AUTHOR_SCORE = 0.78f
    const val HIGH_CONFIDENCE_TEXT_SCORE = 0.84f
    const val COLOR_MATCH_BADGE_THRESHOLD = 0.72f

    fun isAcceptableMatch(match: ScoredCatalogMatch): Boolean = match.titleScore >= MIN_ACCEPTABLE_TITLE_SCORE ||
        (match.authorScore >= STRONG_AUTHOR_SCORE && match.titleScore >= MIN_TITLE_SCORE_WITH_STRONG_AUTHOR)

    /**
     * Produces prioritized search queries to improve recall on noisy or partial spine OCR text.
     */
    fun generateSearchQueries(rawTitle: String, authorHint: String?): List<CatalogSearchQuery> {
        val queries = mutableListOf<CatalogSearchQuery>()
        val seen = mutableSetOf<String>()

        fun addQuery(query: String, author: String? = null) {
            val cleanQuery = query.trim()
            val cleanAuthor = author?.trim()?.takeIf { it.isNotBlank() }
            if (cleanQuery.length < 2) return
            val dedupKey = "${TextNormalizer.normalize(cleanQuery)}|${TextNormalizer.normalize(cleanAuthor.orEmpty())}"
            if (dedupKey.isBlank() || !seen.add(dedupKey)) return
            queries.add(CatalogSearchQuery(query = cleanQuery, authorHint = cleanAuthor))
        }

        if (!authorHint.isNullOrBlank()) {
            addQuery(rawTitle, authorHint)
            addQuery("$rawTitle $authorHint", null)
        }
        addQuery(rawTitle, null)

        val cleanedTokens =
            TextNormalizer
                .normalizeTitle(rawTitle)
                .split(' ')
                .filter { it.length >= 3 }
        if (cleanedTokens.size >= 2) {
            addQuery(cleanedTokens.take(4).joinToString(" "), null)
            addQuery(cleanedTokens.take(2).joinToString(" "), null)
            if (cleanedTokens.size >= 3) {
                addQuery(cleanedTokens.takeLast(2).joinToString(" "), null)
            }
            val longestTokens = cleanedTokens.sortedByDescending { it.length }.take(3)
            if (longestTokens.size >= 2) {
                addQuery(longestTokens.joinToString(" "), null)
            }
        }
        val longestSingleWord = cleanedTokens.maxByOrNull { it.length }
        if (longestSingleWord != null && longestSingleWord.length >= 5) {
            addQuery(longestSingleWord, null)
        }

        return queries
    }

    /**
     * Computes fuzzy similarity in [0f, 1f] between two book titles, tolerating OCR typos,
     * Turkish diacritic loss, split/merged spaces, subtitles, and partial spine text.
     */
    fun titleSimilarity(queryTitle: String, candidateTitle: String): Float {
        val normQuery = TextNormalizer.normalizeTitle(queryTitle)
        val normCandidate = TextNormalizer.normalizeTitle(candidateTitle)
        val fullQuery = TextNormalizer.normalize(queryTitle)
        val fullCandidate = TextNormalizer.normalize(candidateTitle)
        if (fullQuery.isBlank() || fullCandidate.isBlank()) return 0f
        if (normQuery.isNotBlank() && normQuery == normCandidate) return 1.0f
        if (fullQuery == fullCandidate) return 0.98f

        val mainScore = compareNormalizedTitles(normQuery, normCandidate)
        val fullScore = compareNormalizedTitles(fullQuery, fullCandidate)
        return max(mainScore, fullScore).coerceIn(0f, 1f)
    }

    private fun compareNormalizedTitles(query: String, candidate: String): Float {
        if (query.isBlank() || candidate.isBlank()) return 0f
        if (query == candidate) return 1.0f

        val editSim = damerauLevenshteinSimilarity(query, candidate)
        val spacelessQuery = query.replace(" ", "")
        val spacelessCandidate = candidate.replace(" ", "")
        val spacelessSim =
            if (spacelessQuery.length >= 5 && spacelessCandidate.length >= 5) {
                damerauLevenshteinSimilarity(spacelessQuery, spacelessCandidate)
            } else {
                0f
            }

        val queryTokens = query.split(' ').filter { it.length >= 2 }
        val candidateTokens = candidate.split(' ').filter { it.length >= 2 }
        val tokenSim = fuzzyTokenSetSimilarity(queryTokens, candidateTokens)

        val containmentSim =
            when {
                candidate.contains(query) && query.length >= 4 -> {
                    val lengthRatio = query.length.toFloat() / candidate.length.toFloat()
                    (0.76f + 0.20f * lengthRatio).coerceAtMost(0.95f)
                }
                query.contains(candidate) && candidate.length >= 4 -> {
                    val lengthRatio = candidate.length.toFloat() / query.length.toFloat()
                    (0.72f + 0.20f * lengthRatio).coerceAtMost(0.92f)
                }
                else -> 0f
            }

        return max(max(editSim, spacelessSim), max(tokenSim, containmentSim)).coerceIn(0f, 1f)
    }

    fun authorSimilarity(queryAuthor: String?, candidateAuthor: String): Float {
        if (queryAuthor.isNullOrBlank() || candidateAuthor.isBlank()) return 0f
        val normQuery = TextNormalizer.normalizeAuthor(queryAuthor)
        val normCandidate = TextNormalizer.normalizeAuthor(candidateAuthor)
        if (normQuery.isBlank() || normCandidate.isBlank()) return 0f
        if (normQuery == normCandidate) return 1.0f
        if (normCandidate.contains(normQuery) || normQuery.contains(normCandidate)) return 0.90f

        val queryTokens = normQuery.split(' ').filter { it.length >= 2 }
        val candidateTokens = normCandidate.split(' ').filter { it.length >= 2 }
        return max(
            damerauLevenshteinSimilarity(normQuery, normCandidate),
            fuzzyTokenSetSimilarity(queryTokens, candidateTokens)
        ).coerceIn(0f, 1f)
    }

    /**
     * Ranks catalog book matches combining fuzzy title similarity, author similarity,
     * ISBN identity, and optional perceptual spine-to-cover color similarity.
     */
    fun rankCandidates(
        queryTitle: String,
        authorHint: String?,
        queryIsbn: String?,
        spineRgb: Int?,
        candidates: List<CatalogBook>,
        coverRgbByUrl: Map<String, Int> = emptyMap()
    ): List<ScoredCatalogMatch> {
        val normalizedIsbn = TextNormalizer.normalizeIsbn(queryIsbn)
        val hasAuthorHint = !authorHint.isNullOrBlank()

        return candidates
            .map { book ->
                val isbnExact = normalizedIsbn != null && TextNormalizer.normalizeIsbn(book.isbn) == normalizedIsbn
                val tScore = titleSimilarity(queryTitle, book.title)
                val aScore = if (hasAuthorHint) authorSimilarity(authorHint, book.author) else 0f

                val textScore =
                    when {
                        isbnExact -> max(0.95f, tScore)
                        hasAuthorHint -> (0.76f * tScore + 0.24f * aScore)
                        else -> tScore
                    }

                val coverRgb = book.coverUrl?.let { coverRgbByUrl[it] }
                val colorScore =
                    if (spineRgb != null && coverRgb != null) {
                        ColorSimilarity.similarity(spineRgb, coverRgb)
                    } else {
                        null
                    }

                val colorAdjustedScore =
                    if (colorScore != null && (tScore >= 0.35f || isbnExact)) {
                        (0.80f * textScore + 0.20f * colorScore)
                    } else {
                        textScore
                    }

                val metadataBonus =
                    (if (!book.coverUrl.isNullOrBlank()) 0.015f else 0f) +
                        (if (book.author.isNotBlank()) 0.01f else 0f)

                ScoredCatalogMatch(
                    book = book,
                    totalScore = (colorAdjustedScore + metadataBonus).coerceIn(0f, 1f),
                    titleScore = if (isbnExact) max(0.95f, tScore) else tScore,
                    authorScore = aScore,
                    colorScore = colorScore
                )
            }.sortedByDescending { it.totalScore }
    }

    internal fun damerauLevenshteinSimilarity(first: String, second: String): Float {
        if (first == second) return 1f
        if (first.isEmpty() || second.isEmpty()) return 0f

        val lenA = first.length
        val lenB = second.length
        val dp = Array(lenA + 1) { IntArray(lenB + 1) }

        for (i in 0..lenA) dp[i][0] = i
        for (j in 0..lenB) dp[0][j] = j

        for (i in 1..lenA) {
            for (j in 1..lenB) {
                val cost = if (first[i - 1] == second[j - 1]) 0 else 1
                var value =
                    min(
                        min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                        dp[i - 1][j - 1] + cost
                    )
                if (
                    i > 1 &&
                    j > 1 &&
                    first[i - 1] == second[j - 2] &&
                    first[i - 2] == second[j - 1]
                ) {
                    value = min(value, dp[i - 2][j - 2] + 1)
                }
                dp[i][j] = value
            }
        }

        val distance = dp[lenA][lenB]
        return (1.0f - distance.toFloat() / max(lenA, lenB).toFloat()).coerceIn(0f, 1f)
    }

    private fun fuzzyTokenSetSimilarity(tokensA: List<String>, tokensB: List<String>): Float {
        if (tokensA.isEmpty() || tokensB.isEmpty()) return 0f

        val forwardScore = averageBestTokenMatch(tokensA, tokensB)
        val reverseScore = averageBestTokenMatch(tokensB, tokensA)
        val harmonic =
            if (forwardScore + reverseScore > 0f) {
                2f * forwardScore * reverseScore / (forwardScore + reverseScore)
            } else {
                0f
            }

        // Reward partial spine matches where every OCR token matches strongly inside a longer catalog title
        val partialCoverage =
            if (tokensA.size >= 2 && forwardScore >= 0.85f) {
                (0.75f * forwardScore + 0.25f * reverseScore)
            } else {
                0f
            }

        return max(harmonic, partialCoverage).coerceIn(0f, 1f)
    }

    private fun averageBestTokenMatch(source: List<String>, target: List<String>): Float {
        var weightedSum = 0f
        var totalWeight = 0f
        for (src in source) {
            val weight = src.length.toFloat()
            val best = target.maxOfOrNull { tgt -> damerauLevenshteinSimilarity(src, tgt) } ?: 0f
            // Ignore accidental very low similarity noise between unrelated short words
            val effective = if (best >= 0.55f) best else 0f
            weightedSum += effective * weight
            totalWeight += weight
        }
        return if (totalWeight > 0f) weightedSum / totalWeight else 0f
    }
}
