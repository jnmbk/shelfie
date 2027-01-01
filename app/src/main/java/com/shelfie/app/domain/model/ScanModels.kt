package com.shelfie.app.domain.model

import java.util.UUID

enum class RecognitionSource {
    ML_KIT_OCR,
    GEMINI_VISION,
    ISBN_BARCODE,
    CATALOG_SEARCH
}

enum class ScanMode {
    AUTO,
    ON_DEVICE_OCR,
    GEMINI_VISION
}

enum class AppLanguage(val tag: String) {
    SYSTEM(""),
    TURKISH("tr"),
    ENGLISH("en")
    ;

    companion object {
        fun fromTag(tag: String?): AppLanguage =
            entries.firstOrNull { it.tag.equals(tag.orEmpty(), ignoreCase = true) } ?: SYSTEM
    }
}

data class BookCandidate(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val author: String,
    val authorKey: String? = null,
    val workKey: String? = null,
    val isbn: String? = null,
    val publishedYear: Int? = null,
    val coverUrl: String? = null,
    val description: String? = null,
    val confidence: Float = 0.7f,
    val colorMatchScore: Float? = null,
    val source: RecognitionSource = RecognitionSource.ML_KIT_OCR,
    val rawExtractedText: String = "",
    val sourcePhotoIndex: Int = 0,
    val orderInPhoto: Int = 0,
    val alreadyInLibrary: Boolean = false,
    val selected: Boolean = !alreadyInLibrary
)

data class CatalogBook(
    val title: String,
    val author: String,
    val authorKey: String? = null,
    val workKey: String? = null,
    val isbn: String? = null,
    val publishedYear: Int? = null,
    val coverUrl: String? = null,
    val description: String? = null
)
