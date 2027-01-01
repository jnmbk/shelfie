package com.shelfie.app.data.scanner

import android.util.Base64
import com.shelfie.app.data.remote.awaitResponse
import com.shelfie.app.data.remote.runCancellableCatching
import com.shelfie.app.domain.matching.ColorSimilarity
import com.shelfie.app.domain.matching.TextNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class GeminiDetectedBook(
    val title: String,
    val author: String = "",
    val isbn: String? = null,
    val confidence: Float = 0.88f,
    val dominantSpineRgb: Int? = null
)

@Serializable
private data class GeminiGenerateRequest(
    val contents: List<GeminiContent>,
    val generationConfig: GeminiGenerationConfig
)

@Serializable
private data class GeminiContent(val parts: List<GeminiPart>)

@Serializable
private data class GeminiPart(val text: String? = null, val inlineData: GeminiInlineData? = null)

@Serializable
private data class GeminiInlineData(val mimeType: String, val data: String)

@Serializable
private data class GeminiGenerationConfig(
    val responseMimeType: String = "application/json",
    val temperature: Double = 0.1
)

@Serializable
private data class GeminiGenerateResponse(val candidates: List<GeminiCandidate> = emptyList())

@Serializable
private data class GeminiCandidate(val content: GeminiResponseContent? = null)

@Serializable
private data class GeminiResponseContent(val parts: List<GeminiResponsePart> = emptyList())

@Serializable
private data class GeminiResponsePart(val text: String? = null)

@Serializable
private data class GeminiBookPayload(
    val title: String = "",
    val author: String = "",
    val isbn: String? = null,
    val confidence: Float = 0.88f,
    val spineColorHex: String? = null
)

@Serializable
private data class GeminiBookEnvelope(val books: List<GeminiBookPayload> = emptyList())

class GeminiVisionBookClient(
    private val httpClient: OkHttpClient,
    private val json: Json,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val base64Encoder: (ByteArray) -> String = { bytes ->
        Base64.encodeToString(bytes, Base64.NO_WRAP)
    }
) {
    suspend fun recognizeBooks(
        imageJpegBytes: ByteArray,
        apiKey: String,
        model: String = DEFAULT_MODEL
    ): Result<List<GeminiDetectedBook>> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Gemini API key is empty"))
        }

        runCancellableCatching {
            val safeModel = model.trim().ifBlank { DEFAULT_MODEL }
            val url = "${baseUrl.trimEnd('/')}/v1beta/models/$safeModel:generateContent"
            val requestPayload =
                GeminiGenerateRequest(
                    contents =
                    listOf(
                        GeminiContent(
                            parts =
                            listOf(
                                GeminiPart(text = BOOKSHELF_PROMPT),
                                GeminiPart(
                                    inlineData =
                                    GeminiInlineData(
                                        mimeType = "image/jpeg",
                                        data = base64Encoder(imageJpegBytes)
                                    )
                                )
                            )
                        )
                    ),
                    generationConfig =
                    GeminiGenerationConfig(
                        responseMimeType = "application/json",
                        temperature = 0.1
                    )
                )

            val bodyString = json.encodeToString(requestPayload)
            val request =
                Request
                    .Builder()
                    .url(url)
                    .header("x-goog-api-key", apiKey.trim())
                    .header("Content-Type", "application/json")
                    .post(bodyString.toRequestBody(JSON_MEDIA_TYPE))
                    .build()

            val responseBody =
                httpClient.newCall(request).awaitResponse().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        error("Gemini API error HTTP ${response.code}: ${raw.take(240)}")
                    }
                    raw
                }

            val parsedResponse = json.decodeFromString<GeminiGenerateResponse>(responseBody)
            val rawModelText =
                parsedResponse.candidates
                    .firstOrNull()
                    ?.content
                    ?.parts
                    ?.mapNotNull { it.text }
                    ?.joinToString("\n")
                    .orEmpty()

            parseDetectedBooksJson(rawModelText)
        }
    }

    internal fun parseDetectedBooksJson(rawText: String): List<GeminiDetectedBook> {
        val cleaned =
            rawText
                .trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        if (cleaned.isBlank()) return emptyList()

        val payloads: List<GeminiBookPayload> =
            if (cleaned.startsWith("[")) {
                runCatching { json.decodeFromString<List<GeminiBookPayload>>(cleaned) }.getOrDefault(emptyList())
            } else {
                runCatching { json.decodeFromString<GeminiBookEnvelope>(cleaned).books }.getOrDefault(emptyList())
            }

        return payloads.mapNotNull { payload ->
            val title = payload.title.trim()
            if (title.isBlank()) return@mapNotNull null
            GeminiDetectedBook(
                title = title,
                author = payload.author.trim(),
                isbn = TextNormalizer.normalizeIsbn(payload.isbn),
                confidence = payload.confidence.coerceIn(0.1f, 1.0f),
                dominantSpineRgb = ColorSimilarity.parseHexRgb(payload.spineColorHex)
            )
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com"
        const val DEFAULT_MODEL = "gemini-2.5-flash"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private val BOOKSHELF_PROMPT =
            """
            You are analyzing a photo of a personal bookshelf or stack of books.
            Identify every clearly readable book spine or book cover in the image (including vertical, rotated, Turkish, English, or any other language titles).
            Do not invent books that are unreadable or blurry. Exclude publisher names from the title field.
            Also include the dominant background hex color of each book's spine or cover as "spineColorHex" (e.g. "#8C3B2B").
            Return strict JSON with this exact schema:
            {
              "books": [
                {
                  "title": "Exact Book Title",
                  "author": "Author Full Name or empty string if unknown",
                  "isbn": "ISBN if visible else null",
                  "confidence": 0.92,
                  "spineColorHex": "#8C3B2B"
                }
              ]
            }
            """.trimIndent()
    }
}
