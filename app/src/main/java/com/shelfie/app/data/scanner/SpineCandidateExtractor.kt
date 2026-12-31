package com.shelfie.app.data.scanner

import com.shelfie.app.domain.matching.TextNormalizer
import kotlin.math.abs
import kotlin.math.max

data class OcrBlock(
    val text: String,
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
    val rotationDegrees: Int = 0,
    val dominantSpineRgb: Int? = null
) {
    val width: Int get() = max(1, right - left)
    val height: Int get() = max(1, bottom - top)
    val centerY: Float get() = (top + bottom) / 2f
}

data class RawSpineCandidate(
    val queryTitle: String,
    val authorHint: String? = null,
    val isbn: String? = null,
    val rawText: String,
    val confidence: Float = 0.65f,
    val dominantSpineRgb: Int? = null
)

object SpineCandidateExtractor {
    private val publisherNoise =
        setOf(
            "yky",
            "can",
            "can yayinlari",
            "yapi kredi yayinlari",
            "yapi kredi",
            "is bankasi",
            "turkiye is bankasi",
            "turkiye is bankasi kultur yayinlari",
            "modern klasikler",
            "modern klasikler dizisi",
            "hasan ali yucel",
            "hasan ali yucel klasikler dizisi",
            "ithaki",
            "ithaki yayinlari",
            "everest",
            "everest yayinlari",
            "dogan kitap",
            "metis",
            "metis yayinlari",
            "iletisim",
            "iletisim yayinlari",
            "sel",
            "sel yayincilik",
            "alfa",
            "pegasus",
            "kronik",
            "ayrinti",
            "penguin",
            "penguin classics",
            "vintage",
            "harpercollins",
            "random house",
            "bloomsbury",
            "oxford",
            "faber",
            "roman",
            "oyku",
            "siir",
            "deneme",
            "novel",
            "classics",
            "edition",
            "baski"
        )

    private val whitespaceRegex = Regex("\\s+")
    private val onlyDigitsOrSymbolsRegex = Regex("^[\\d\\W_]+$")

    /**
     * Converts raw OCR text blocks gathered across multiple image orientations
     * into deduplicated book spine search candidates.
     */
    fun extractCandidates(blocks: List<OcrBlock>, maxCandidates: Int = 25): List<RawSpineCandidate> {
        if (blocks.isEmpty()) return emptyList()

        val groupedByRotation = blocks.groupBy { it.rotationDegrees }
        val rawCandidates = mutableListOf<RawSpineCandidate>()

        for ((_, rotationBlocks) in groupedByRotation) {
            val spineClusters = clusterIntoSpines(rotationBlocks)
            for (cluster in spineClusters) {
                buildCandidateFromCluster(cluster)?.let { rawCandidates.add(it) }
            }
        }

        val deduplicated = mutableListOf<RawSpineCandidate>()
        for (candidate in rawCandidates.sortedByDescending { candidateRichnessScore(it) }) {
            val normalizedKey = TextNormalizer.normalize("${candidate.queryTitle} ${candidate.authorHint.orEmpty()}")
            if (normalizedKey.length < 3) continue

            val duplicate =
                deduplicated.any { existing ->
                    (candidate.isbn != null && candidate.isbn == existing.isbn) ||
                        isNearDuplicate(existing, candidate)
                }
            if (!duplicate) {
                deduplicated.add(candidate)
            }
            if (deduplicated.size >= maxCandidates) break
        }
        return deduplicated
    }

    private fun clusterIntoSpines(blocks: List<OcrBlock>): List<List<OcrBlock>> {
        val meaningfulBlocks =
            blocks
                .map { it.copy(text = cleanLine(it.text)) }
                .filter { isMeaningfulText(it.text) }

        if (meaningfulBlocks.isEmpty()) return emptyList()

        val hasGeometry = meaningfulBlocks.any { it.right > it.left && it.bottom > it.top }
        if (!hasGeometry) {
            return meaningfulBlocks.map { listOf(it) }
        }

        val sorted = meaningfulBlocks.sortedWith(compareBy<OcrBlock> { it.top }.thenBy { it.left })
        val clusters = mutableListOf<MutableList<OcrBlock>>()

        for (block in sorted) {
            val matchingCluster =
                clusters.firstOrNull { cluster ->
                    val anchor = cluster.last()
                    val avgHeight = max(anchor.height, block.height).toFloat()
                    val sameRow = abs(anchor.centerY - block.centerY) <= avgHeight * 0.75f
                    val adjacentVertically =
                        block.top >= anchor.top &&
                            (block.top - anchor.bottom) <= avgHeight * 0.55f &&
                            horizontalOverlapRatio(anchor, block) >= 0.35f
                    sameRow || adjacentVertically
                }
            if (matchingCluster != null) {
                matchingCluster.add(block)
            } else {
                clusters.add(mutableListOf(block))
            }
        }
        return clusters
    }

    private fun buildCandidateFromCluster(cluster: List<OcrBlock>): RawSpineCandidate? {
        val joinedRaw = cluster.joinToString(" ") { it.text }.trim()
        val isbn = TextNormalizer.extractIsbn(joinedRaw)

        val cleanedLines =
            cluster
                .flatMap { it.text.split('\n') }
                .map(::cleanLine)
                .filter(::isMeaningfulText)
                .filterNot { TextNormalizer.normalize(it) in publisherNoise }
                .distinctBy { TextNormalizer.normalize(it) }

        if (cleanedLines.isEmpty() && isbn == null) return null

        val queryTitle: String
        val authorHint: String?

        when {
            cleanedLines.isEmpty() -> {
                queryTitle = isbn.orEmpty()
                authorHint = null
            }
            cleanedLines.size == 1 -> {
                val single = cleanedLines.first()
                val splitParts = splitAuthorAndTitle(single)
                queryTitle = splitParts.first
                authorHint = splitParts.second
            }
            else -> {
                val sortedLines =
                    cleanedLines.sortedByDescending { it.length }
                val first = cleanedLines.first()
                val second = cleanedLines[1]
                if (looksLikePersonName(first) && !looksLikePersonName(second)) {
                    authorHint = first
                    queryTitle = cleanedLines.drop(1).joinToString(" ")
                } else if (looksLikePersonName(second) && !looksLikePersonName(first)) {
                    queryTitle = first
                    authorHint = second
                } else {
                    queryTitle = sortedLines.first()
                    authorHint = sortedLines.getOrNull(1)?.takeIf { looksLikePersonName(it) }
                }
            }
        }

        if (queryTitle.length < 2 && isbn == null) return null

        val confidence =
            when {
                isbn != null -> 0.92f
                !authorHint.isNullOrBlank() -> 0.78f
                queryTitle.length >= 6 -> 0.68f
                else -> 0.55f
            }

        val representativeSpineRgb =
            cluster
                .sortedByDescending { it.width * it.height }
                .firstNotNullOfOrNull { it.dominantSpineRgb }

        return RawSpineCandidate(
            queryTitle = queryTitle.take(120),
            authorHint = authorHint?.take(80),
            isbn = isbn,
            rawText = joinedRaw.take(200),
            confidence = confidence,
            dominantSpineRgb = representativeSpineRgb
        )
    }

    private val titleOnlyWords =
        setOf("and", "of", "the", "in", "for", "on", "to", "ve", "ile", "bir", "veya", "icin")

    private fun splitAuthorAndTitle(line: String): Pair<String, String?> {
        val separators = listOf(" - ", " — ", " | ", " / ")
        for (sep in separators) {
            if (line.contains(sep)) {
                val parts = line.split(sep, limit = 2).map { it.trim() }
                if (parts.size == 2 && parts[0].length >= 2 && parts[1].length >= 2) {
                    val leftIsPerson = looksLikePersonName(parts[0])
                    val rightIsPerson = looksLikePersonName(parts[1])
                    return when {
                        leftIsPerson && !rightIsPerson -> parts[1] to parts[0]
                        rightIsPerson && !leftIsPerson -> parts[0] to parts[1]
                        leftIsPerson && rightIsPerson -> {
                            val leftWords = parts[0].split(whitespaceRegex).size
                            val rightWords = parts[1].split(whitespaceRegex).size
                            if (leftWords == 2 && rightWords > 2) {
                                parts[1] to parts[0]
                            } else if (rightWords == 2 && leftWords > 2) {
                                parts[0] to parts[1]
                            } else {
                                parts[1] to parts[0]
                            }
                        }
                        else -> parts[0] to parts[1]
                    }
                }
            }
        }
        return line to null
    }

    private fun looksLikePersonName(text: String): Boolean {
        val words = text.trim().split(whitespaceRegex).filter { it.isNotBlank() }
        if (words.size !in 2..3) return false
        if (text.any { it.isDigit() }) return false
        if (words.any { TextNormalizer.normalize(it) in titleOnlyWords }) return false
        return words.all { word ->
            word.length >= 2 && word.all { ch -> ch.isLetter() || ch == '.' || ch == '-' || ch == '\'' }
        }
    }

    private fun cleanLine(raw: String): String = raw
        .replace(whitespaceRegex, " ")
        .trim()
        .trim('|', '-', '_', '*', '•', '·', '—', '–')
        .trim()

    private fun isMeaningfulText(text: String): Boolean {
        if (text.length < 3) return false
        if (onlyDigitsOrSymbolsRegex.matches(text) && TextNormalizer.extractIsbn(text) == null) return false
        val letterCount = text.count { it.isLetter() }
        if (letterCount < 2 && TextNormalizer.extractIsbn(text) == null) return false
        return TextNormalizer.normalize(text) !in publisherNoise
    }

    private fun horizontalOverlapRatio(first: OcrBlock, second: OcrBlock): Float {
        val overlapLeft = max(first.left, second.left)
        val overlapRight = kotlin.math.min(first.right, second.right)
        if (overlapRight <= overlapLeft) return 0f
        val overlap = (overlapRight - overlapLeft).toFloat()
        val minWidth = kotlin.math.min(first.width, second.width).toFloat()
        return if (minWidth <= 0f) 0f else overlap / minWidth
    }

    private fun isNearDuplicate(first: RawSpineCandidate, second: RawSpineCandidate): Boolean {
        val normA = TextNormalizer.normalizeTitle(first.queryTitle)
        val normB = TextNormalizer.normalizeTitle(second.queryTitle)
        if (normA == normB) return true
        val tokensA = TextNormalizer.significantTokens(first.queryTitle)
        val tokensB = TextNormalizer.significantTokens(second.queryTitle)
        if (tokensA.isEmpty() || tokensB.isEmpty()) return false
        val intersection = tokensA.intersect(tokensB).size
        val union = tokensA.union(tokensB).size
        return intersection.toDouble() / union.toDouble() >= 0.75
    }

    private fun candidateRichnessScore(candidate: RawSpineCandidate): Int {
        var score = (candidate.confidence * 100).toInt()
        if (candidate.isbn != null) score += 40
        if (!candidate.authorHint.isNullOrBlank()) score += 20
        score += candidate.queryTitle.length.coerceAtMost(35)
        return score
    }
}
