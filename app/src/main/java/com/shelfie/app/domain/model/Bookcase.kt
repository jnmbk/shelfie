package com.shelfie.app.domain.model

import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

data class Bookcase(
    val id: Long = 0L,
    val code: String,
    val name: String = "",
    val shelfCount: Int = BookcaseNaming.DEFAULT_SHELF_COUNT,
    val sortOrder: Int = 0,
    val shelfNames: Map<Int, String> = emptyMap()
) {
    fun shelfName(shelfNumber: Int): String? = shelfNames[shelfNumber]?.takeIf { it.isNotBlank() }

    val displayLabel: String
        get() = if (name.isBlank()) code else "$code · $name"
}

object BookcaseNaming {
    const val MIN_SHELF_COUNT = 1
    const val MAX_SHELF_COUNT = 15
    const val DEFAULT_SHELF_COUNT = 5

    /**
     * Generates the next unused alphabetic bookcase code: A, B, ..., Z, AA, AB, ...
     */
    fun nextAvailableCode(existingCodes: Collection<String>): String {
        val normalized = existingCodes.map { it.trim().uppercase() }.toSet()
        var index = 0
        while (true) {
            val candidate = indexToLetters(index)
            if (candidate !in normalized) {
                return candidate
            }
            index++
        }
    }

    /**
     * Returns shelf numbers from physical top down to bottom (shelf 1 is always the bottom shelf).
     */
    fun shelfNumbersTopToBottom(shelfCount: Int): List<Int> {
        val clamped = shelfCount.coerceIn(MIN_SHELF_COUNT, MAX_SHELF_COUNT)
        return (clamped downTo 1).toList()
    }

    /**
     * Formats a concise, language-neutral shelf badge (e.g. "A · #3" or "A (Salon) · #3")
     * or localized badge when [shelfPrefix] is provided (e.g. "A · Raf 3" / "A · Shelf 3").
     */
    fun formatShelfLocation(bookcase: Bookcase, shelfNumber: Int, shelfPrefix: String? = null): String {
        val caseLabel =
            if (bookcase.name.isBlank()) {
                bookcase.code
            } else {
                "${bookcase.code} (${bookcase.name})"
            }
        return "$caseLabel · ${formatShelfTitle(bookcase, shelfNumber, shelfPrefix)}"
    }

    /** Shelf number plus optional custom name, e.g. "Raf 3" or "Raf 3 · Bilim Kurgu". */
    fun formatShelfTitle(bookcase: Bookcase, shelfNumber: Int, shelfPrefix: String? = null): String {
        val base = if (shelfPrefix.isNullOrBlank()) "#$shelfNumber" else "$shelfPrefix $shelfNumber"
        val name = bookcase.shelfName(shelfNumber)
        return if (name == null) base else "$base · $name"
    }

    private val shelfNamesSerializer = MapSerializer(Int.serializer(), String.serializer())

    const val MAX_SHELF_NAME_LENGTH = 32

    fun encodeShelfNames(names: Map<Int, String>): String {
        val cleaned = sanitizeShelfNames(names, MAX_SHELF_COUNT)
        return Json.encodeToString(shelfNamesSerializer, cleaned)
    }

    fun decodeShelfNames(json: String?): Map<Int, String> {
        if (json.isNullOrBlank()) return emptyMap()
        val parsed = runCatching { Json.decodeFromString(shelfNamesSerializer, json) }.getOrDefault(emptyMap())
        return sanitizeShelfNames(parsed, MAX_SHELF_COUNT)
    }

    /** Trims names, drops blanks, and removes entries for shelves above [shelfCount]. */
    fun sanitizeShelfNames(names: Map<Int, String>, shelfCount: Int): Map<Int, String> = names
        .mapValues { it.value.trim().take(MAX_SHELF_NAME_LENGTH) }
        .filter { (number, name) -> number in MIN_SHELF_COUNT..shelfCount && name.isNotBlank() }
        .toSortedMap()

    private fun indexToLetters(zeroBasedIndex: Int): String {
        var n = zeroBasedIndex
        val chars = StringBuilder()
        while (true) {
            chars.append(('A'.code + (n % 26)).toChar())
            n = (n / 26) - 1
            if (n < 0) break
        }
        return chars.reverse().toString()
    }
}
