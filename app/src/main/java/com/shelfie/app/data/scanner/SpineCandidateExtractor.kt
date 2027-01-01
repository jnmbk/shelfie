package com.shelfie.app.data.scanner

import com.shelfie.app.domain.matching.ColorSimilarity
import com.shelfie.app.domain.matching.TextNormalizer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class OcrBlock(
    val text: String,
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
    val rotationDegrees: Int = 0,
    val dominantSpineRgb: Int? = null,
    val confidence: Float = 0.72f,
    val imageWidth: Int = 0,
    val imageHeight: Int = 0
) {
    val width: Int get() = max(1, right - left)
    val height: Int get() = max(1, bottom - top)
    val centerX: Float get() = (left + right) / 2f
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

private data class NormalizedRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val area: Float get() = max(0f, right - left) * max(0f, bottom - top)
}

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
            "timas",
            "timas yayinlari",
            "koridor",
            "epsilonyayinevi",
            "epsilon",
            "nemesis",
            "marti",
            "dex",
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

    private val titleOnlyWords =
        setOf(
            "and",
            "of",
            "the",
            "in",
            "for",
            "on",
            "to",
            "ve",
            "ile",
            "bir",
            "veya",
            "icin",
            "mi",
            "mu",
            "da",
            "de",
            "ben"
        )

    private val whitespaceRegex = Regex("\\s+")
    private val onlyDigitsOrSymbolsRegex = Regex("^[\\d\\W_]+$")
    private val separatorSplitRegex = Regex("\\s*[•·/|—]\\s*|\\s+-\\s+")
    private val vowels = setOf('a', 'e', 'i', 'o', 'u', 'y')

    /**
     * Converts raw OCR lines gathered across multiple image orientations into deduplicated
     * per-book spine search candidates, suppressing upside-down reads and keeping adjacent
     * books and separate shelves cleanly separated.
     */
    fun extractCandidates(blocks: List<OcrBlock>, maxCandidates: Int = 30): List<RawSpineCandidate> {
        if (blocks.isEmpty()) return emptyList()

        val cleanedBlocks =
            blocks
                .map { it.copy(text = cleanLine(it.text)) }
                .filter { isMeaningfulText(it.text) }
                .filter { block ->
                    TextNormalizer.extractIsbn(block.text) != null ||
                        readabilityScore(block.text, block.confidence) >= 0.40f
                }

        if (cleanedBlocks.isEmpty()) return emptyList()

        val orientedBlocks = suppressCrossRotationDuplicates(cleanedBlocks)
        val groupedByRotation = orientedBlocks.groupBy { it.rotationDegrees }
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

    /**
     * Maps blocks from 0/90/270 rotations back into original image space and removes
     * overlapping reads from competing orientations (e.g. upside-down 90° gibberish on a 270° spine).
     */
    private fun suppressCrossRotationDuplicates(blocks: List<OcrBlock>): List<OcrBlock> {
        val withOriginalRects =
            blocks.map { block ->
                block to toNormalizedOriginalRect(block)
            }
        val ranked =
            withOriginalRects.sortedByDescending { (block, _) ->
                readabilityScore(block.text, block.confidence) * 100f +
                    block.text.length.coerceAtMost(30) * 0.5f
            }

        val kept = mutableListOf<Pair<OcrBlock, NormalizedRect?>>()
        for (entry in ranked) {
            val (block, rect) = entry
            val suppressedByBetterRotation =
                rect != null &&
                    kept.any { (existingBlock, existingRect) ->
                        existingRect != null &&
                            existingBlock.rotationDegrees != block.rotationDegrees &&
                            overlapFraction(rect, existingRect) >= 0.32f
                    }
            if (!suppressedByBetterRotation) {
                kept.add(entry)
            }
        }
        return kept.map { it.first }
    }

    private fun clusterIntoSpines(blocks: List<OcrBlock>): List<List<OcrBlock>> {
        if (blocks.isEmpty()) return emptyList()

        val hasGeometry = blocks.any { it.right > it.left && it.bottom > it.top }
        if (!hasGeometry) {
            return blocks.map { listOf(it) }
        }

        val sorted = blocks.sortedWith(compareBy<OcrBlock> { it.top }.thenBy { it.left })
        val clusters = mutableListOf<MutableList<OcrBlock>>()

        for (block in sorted) {
            val matchingCluster =
                clusters.firstOrNull { cluster ->
                    canJoinSpineCluster(cluster, block)
                }
            if (matchingCluster != null) {
                matchingCluster.add(block)
            } else {
                clusters.add(mutableListOf(block))
            }
        }
        return clusters
    }

    private fun canJoinSpineCluster(cluster: List<OcrBlock>, candidate: OcrBlock): Boolean {
        if (cluster.size >= 4) return false

        // Rule A: Same horizontal spine line on the SAME shelf (must be horizontally close — never across shelves!)
        val sameRowMatch =
            cluster.any { existing ->
                val minHeight = min(existing.height, candidate.height).toFloat()
                val maxHeight = max(existing.height, candidate.height).toFloat()
                val verticallyAligned = abs(existing.centerY - candidate.centerY) <= minHeight * 0.65f
                if (!verticallyAligned) return@any false

                val horizontalGap = horizontalGap(existing, candidate)
                val maxAllowedGapByFont = maxHeight * 5.2f
                val maxAllowedGapByImage =
                    if (existing.imageWidth > 0) existing.imageWidth * 0.22f else Float.MAX_VALUE
                if (horizontalGap > min(maxAllowedGapByFont, maxAllowedGapByImage)) return@any false

                // Reject merging distant fragments if their spine colors strongly clash
                val rgbA = existing.dominantSpineRgb
                val rgbB = candidate.dominantSpineRgb
                if (rgbA != null && rgbB != null) {
                    val colorSim = ColorSimilarity.similarity(rgbA, rgbB)
                    colorSim >= 0.54f || horizontalGap <= maxHeight * 1.8f
                } else {
                    true
                }
            }
        if (sameRowMatch) return true

        // Rule B: Multi-line stacked title+author inside ONE thick spine (e.g. "İbni Sînâ" over "TIP KANUNU").
        // Strictly gated by high spine color match, centered horizontal alignment, tight vertical gap,
        // and short single-part lines so adjacent books of similar color or duplicate copies NEVER merge.
        val distinctRows = countDistinctVerticalRows(cluster)
        if (distinctRows >= 2) return false
        if (looksLikeCompleteSingleLineSpine(candidate.text)) return false

        return cluster.any { existing ->
            if (looksLikeCompleteSingleLineSpine(existing.text)) return@any false
            if (TextNormalizer.normalizeTitle(existing.text) == TextNormalizer.normalizeTitle(candidate.text)) {
                return@any false
            }

            val rgbA = existing.dominantSpineRgb ?: return@any false
            val rgbB = candidate.dominantSpineRgb ?: return@any false
            val colorSim = ColorSimilarity.similarity(rgbA, rgbB)
            if (colorSim < 0.86f) return@any false

            val minHeight = min(existing.height, candidate.height).toFloat()
            val maxWidth = max(existing.width, candidate.width).toFloat()
            val verticalGap = candidate.top - existing.bottom
            val stackedTightly = verticalGap >= -(minHeight * 0.20f) && verticalGap <= minHeight * 0.42f
            val overlap = horizontalOverlapRatio(existing, candidate)
            val centered = abs(existing.centerX - candidate.centerX) <= maxWidth * 0.28f
            stackedTightly && overlap >= 0.55f && centered
        }
    }

    private fun looksLikeCompleteSingleLineSpine(text: String): Boolean {
        if (separatorSplitRegex.containsMatchIn(text)) return true
        val words = text.trim().split(whitespaceRegex).filter { it.isNotBlank() }
        return words.size >= 4
    }

    private fun buildCandidateFromCluster(cluster: List<OcrBlock>): RawSpineCandidate? {
        val rowUnit = max(1, cluster.minOf { it.height })
        val orderedCluster =
            cluster.sortedWith(
                compareBy<OcrBlock> { it.centerY.toInt() / max(1, (rowUnit * 0.7f).toInt()) }
                    .thenBy { it.left }
            )
        val joinedRaw = orderedCluster.joinToString(" ") { it.text }.trim()
        val isbn = TextNormalizer.extractIsbn(joinedRaw)

        val cleanedSegments =
            orderedCluster
                .flatMap { it.text.split('\n') }
                .map(::cleanLine)
                .filter(::isMeaningfulText)
                .filterNot { TextNormalizer.normalize(it) in publisherNoise }
                .distinctBy { TextNormalizer.normalize(it) }

        if (cleanedSegments.isEmpty() && isbn == null) return null

        val queryTitle: String
        val authorHint: String?

        when {
            cleanedSegments.isEmpty() -> {
                queryTitle = isbn.orEmpty()
                authorHint = null
            }
            cleanedSegments.size == 1 -> {
                val splitParts = splitAuthorAndTitle(cleanedSegments.first())
                queryTitle = splitParts.first
                authorHint = splitParts.second
            }
            else -> {
                val personCandidates = cleanedSegments.filter { looksLikePersonName(it) }
                val authorSegment =
                    personCandidates.firstOrNull { hasMixedPersonNameCasing(it) }
                        ?: personCandidates.firstOrNull()
                val nonAuthorSegments =
                    if (authorSegment != null) {
                        cleanedSegments.filterNot { it == authorSegment }
                    } else {
                        cleanedSegments
                    }

                if (authorSegment != null && nonAuthorSegments.isNotEmpty()) {
                    authorHint = authorSegment
                    queryTitle = nonAuthorSegments.joinToString(" ")
                } else {
                    val splitJoined = splitAuthorAndTitle(cleanedSegments.joinToString(" "))
                    queryTitle = splitJoined.first
                    authorHint = splitJoined.second
                }
            }
        }

        if (queryTitle.length < 2 && isbn == null) return null

        val avgConfidence = orderedCluster.map { it.confidence }.average().toFloat()
        val readability = readabilityScore(joinedRaw, avgConfidence)
        if (isbn == null && readability < 0.42f) return null

        val confidence =
            when {
                isbn != null -> 0.92f
                !authorHint.isNullOrBlank() -> (0.70f + 0.16f * readability).coerceAtMost(0.88f)
                queryTitle.length >= 6 -> (0.58f + 0.18f * readability).coerceAtMost(0.80f)
                else -> (0.48f + 0.14f * readability).coerceAtMost(0.68f)
            }

        val representativeSpineRgb =
            orderedCluster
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

    private fun splitAuthorAndTitle(line: String): Pair<String, String?> {
        val parts =
            line
                .split(separatorSplitRegex, limit = 2)
                .map { cleanLine(it) }
                .filter { it.length >= 2 }

        if (parts.size == 2) {
            val leftIsPerson = looksLikePersonName(parts[0])
            val rightIsPerson = looksLikePersonName(parts[1])
            return when {
                leftIsPerson && !rightIsPerson -> parts[1] to parts[0]
                rightIsPerson && !leftIsPerson -> parts[0] to parts[1]
                leftIsPerson && rightIsPerson -> {
                    val leftWords = parts[0].split(whitespaceRegex).size
                    val rightWords = parts[1].split(whitespaceRegex).size
                    val leftMixedCase = hasMixedPersonNameCasing(parts[0])
                    val rightMixedCase = hasMixedPersonNameCasing(parts[1])
                    when {
                        rightMixedCase && !leftMixedCase -> parts[0] to parts[1]
                        leftMixedCase && !rightMixedCase -> parts[1] to parts[0]
                        leftWords == 2 && rightWords > 2 -> parts[1] to parts[0]
                        rightWords == 2 && leftWords > 2 -> parts[0] to parts[1]
                        else -> parts[1] to parts[0]
                    }
                }
                else -> parts[0] to parts[1]
            }
        }
        return line to null
    }

    private fun hasMixedPersonNameCasing(text: String): Boolean {
        val words = text.trim().split(whitespaceRegex).filter { it.isNotBlank() }
        if (words.size < 2) return false
        val firstWord = words.first()
        val firstIsTitleCase =
            firstWord.length >= 2 &&
                firstWord.first().isUpperCase() &&
                firstWord.drop(1).all { it.isLowerCase() || !it.isLetter() }
        val isAllCaps = text.any { it.isLetter() } && text.filter { it.isLetter() }.all { it.isUpperCase() }
        return firstIsTitleCase && !isAllCaps
    }

    internal fun readabilityScore(text: String, ocrConfidence: Float = 0.72f): Float {
        if (text.isBlank()) return 0f
        val nonSpace = text.filterNot { it.isWhitespace() }
        if (nonSpace.isEmpty()) return 0f

        val letterRatio = nonSpace.count { it.isLetter() }.toFloat() / nonSpace.length.toFloat()
        val normalizedWords =
            TextNormalizer
                .normalize(text)
                .split(' ')
                .filter { it.isNotBlank() }

        if (normalizedWords.isEmpty()) return 0f

        val readableWordsRatio =
            normalizedWords.count { word ->
                if (word.length <= 2) {
                    word.all { it.isLetter() || it.isDigit() }
                } else {
                    val vowelCount = word.count { it in vowels }
                    val vowelRatio = vowelCount.toFloat() / word.length.toFloat()
                    vowelCount >= 1 && vowelRatio in 0.16f..0.78f && !hasExcessiveConsonantRun(word)
                }
            }.toFloat() / normalizedWords.size.toFloat()

        val rawWords = text.split(whitespaceRegex).filter { it.length >= 4 }
        val weirdMidCasePenalty =
            if (rawWords.isEmpty()) {
                0f
            } else {
                val weirdCount =
                    rawWords.count { word ->
                        val letters = word.filter { it.isLetter() }
                        if (letters.length < 4) {
                            false
                        } else {
                            val interior = letters.drop(1)
                            val hasLower = interior.any { it.isLowerCase() }
                            val hasUpper = interior.any { it.isUpperCase() }
                            hasLower && hasUpper
                        }
                    }
                (weirdCount.toFloat() / rawWords.size.toFloat()) * 0.28f
            }

        val score =
            0.38f * letterRatio +
                0.38f * readableWordsRatio +
                0.24f * ocrConfidence.coerceIn(0f, 1f) -
                weirdMidCasePenalty

        return score.coerceIn(0f, 1f)
    }

    private fun hasExcessiveConsonantRun(word: String): Boolean {
        var run = 0
        for (ch in word) {
            if (ch.isLetter() && ch !in vowels) {
                run++
                if (run >= 5) return true
            } else {
                run = 0
            }
        }
        return false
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
        .trim('|', '-', '_', '*', '•', '·', '—', '–', '/')
        .trim()

    private fun isMeaningfulText(text: String): Boolean {
        if (text.length < 3) return false
        if (onlyDigitsOrSymbolsRegex.matches(text) && TextNormalizer.extractIsbn(text) == null) return false
        val letterCount = text.count { it.isLetter() }
        if (letterCount < 2 && TextNormalizer.extractIsbn(text) == null) return false
        return TextNormalizer.normalize(text) !in publisherNoise
    }

    private fun horizontalGap(first: OcrBlock, second: OcrBlock): Float = when {
        second.left >= first.right -> (second.left - first.right).toFloat()
        first.left >= second.right -> (first.left - second.right).toFloat()
        else -> 0f
    }

    private fun horizontalOverlapRatio(first: OcrBlock, second: OcrBlock): Float {
        val overlapLeft = max(first.left, second.left)
        val overlapRight = min(first.right, second.right)
        if (overlapRight <= overlapLeft) return 0f
        val overlap = (overlapRight - overlapLeft).toFloat()
        val minWidth = min(first.width, second.width).toFloat()
        return if (minWidth <= 0f) 0f else overlap / minWidth
    }

    private fun countDistinctVerticalRows(cluster: List<OcrBlock>): Int {
        val rowCenters = mutableListOf<Pair<Float, Float>>()
        for (block in cluster) {
            val matchesRow =
                rowCenters.any { (cy, h) ->
                    abs(cy - block.centerY) <= min(h, block.height.toFloat()) * 0.65f
                }
            if (!matchesRow) {
                rowCenters.add(block.centerY to block.height.toFloat())
            }
        }
        return rowCenters.size
    }

    private fun toNormalizedOriginalRect(block: OcrBlock): NormalizedRect? {
        if (block.imageWidth <= 0 || block.imageHeight <= 0) return null
        if (block.right <= block.left || block.bottom <= block.top) return null
        val w = block.imageWidth.toFloat()
        val h = block.imageHeight.toFloat()
        val l = (block.left / w).coerceIn(0f, 1f)
        val t = (block.top / h).coerceIn(0f, 1f)
        val r = (block.right / w).coerceIn(0f, 1f)
        val b = (block.bottom / h).coerceIn(0f, 1f)

        return when (block.rotationDegrees) {
            90 -> NormalizedRect(left = t, top = 1f - r, right = b, bottom = 1f - l)
            270 -> NormalizedRect(left = 1f - b, top = l, right = 1f - t, bottom = r)
            180 -> NormalizedRect(left = 1f - r, top = 1f - b, right = 1f - l, bottom = 1f - t)
            else -> NormalizedRect(left = l, top = t, right = r, bottom = b)
        }
    }

    private fun overlapFraction(first: NormalizedRect, second: NormalizedRect): Float {
        val interLeft = max(first.left, second.left)
        val interTop = max(first.top, second.top)
        val interRight = min(first.right, second.right)
        val interBottom = min(first.bottom, second.bottom)
        if (interRight <= interLeft || interBottom <= interTop) return 0f
        val interArea = (interRight - interLeft) * (interBottom - interTop)
        val minArea = min(first.area, second.area)
        return if (minArea <= 0f) 0f else interArea / minArea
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
