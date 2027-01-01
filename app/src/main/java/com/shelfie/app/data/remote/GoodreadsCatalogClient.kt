package com.shelfie.app.data.remote

import com.shelfie.app.domain.matching.TextNormalizer
import com.shelfie.app.domain.model.CatalogBook
import com.shelfie.app.domain.model.RemoteAuthorWork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
private data class GoodreadsAutoCompleteItem(
    val bookId: String = "",
    val workId: String = "",
    val title: String? = null,
    val bookTitleBare: String? = null,
    val imageUrl: String? = null,
    val author: GoodreadsAuthor? = null
)

@Serializable
private data class GoodreadsAuthor(val id: Long? = null, val name: String? = null)

class GoodreadsCatalogClient(
    private val httpClient: OkHttpClient,
    private val json: Json,
    private val baseUrl: String = DEFAULT_BASE_URL
) {
    suspend fun searchBooks(query: String, authorHint: String? = null, limit: Int = 8): List<CatalogBook> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext emptyList()
            val combined =
                if (!authorHint.isNullOrBlank()) {
                    "${query.trim()} ${authorHint.trim()}"
                } else {
                    query.trim()
                }
            val items = fetchAutoComplete(combined)
            items
                .mapNotNull { item ->
                    val title =
                        item.bookTitleBare
                            ?.trim()
                            ?.takeIf { it.isNotBlank() }
                            ?: item.title?.trim().orEmpty()
                    if (title.isBlank()) return@mapNotNull null

                    val authorName =
                        item.author
                            ?.name
                            ?.trim()
                            ?.takeUnless { it.equals("Unknown Author", ignoreCase = true) }
                            .orEmpty()

                    CatalogBook(
                        title = title,
                        author = authorName,
                        authorKey = item.author?.id?.let { "gr:$it" },
                        workKey = item.workId.takeIf { it.isNotBlank() }?.let { "gr:$it" },
                        coverUrl = upscaleCoverUrl(item.imageUrl)
                    )
                }.take(limit)
        }

    suspend fun searchByIsbn(isbn: String): CatalogBook? {
        val cleaned = TextNormalizer.normalizeIsbn(isbn) ?: return null
        return searchBooks(query = cleaned, limit = 3).firstOrNull()?.copy(isbn = cleaned)
    }

    suspend fun fetchAuthorWorks(authorName: String, limit: Int = 25): List<RemoteAuthorWork> =
        withContext(Dispatchers.IO) {
            if (authorName.isBlank()) return@withContext emptyList()
            val normalizedAuthor = TextNormalizer.normalizeAuthor(authorName)
            val items = fetchAutoComplete(authorName.trim())
            items
                .mapNotNull { item ->
                    val title =
                        item.bookTitleBare
                            ?.trim()
                            ?.takeIf { it.isNotBlank() }
                            ?: item.title?.trim().orEmpty()
                    if (title.isBlank()) return@mapNotNull null

                    val itemAuthor = item.author?.name?.trim().orEmpty()
                    val normItemAuthor = TextNormalizer.normalizeAuthor(itemAuthor)
                    val authorMatches =
                        normItemAuthor.isNotBlank() &&
                            (
                                normItemAuthor == normalizedAuthor ||
                                    normItemAuthor.contains(normalizedAuthor) ||
                                    normalizedAuthor.contains(normItemAuthor)
                                )
                    if (!authorMatches) return@mapNotNull null

                    RemoteAuthorWork(
                        workId =
                        item.workId
                            .takeIf { it.isNotBlank() }
                            ?.let { "gr:$it" }
                            ?: "gr:book:${item.bookId.ifBlank { TextNormalizer.normalizeTitle(title) }}",
                        authorName = itemAuthor.ifBlank { authorName },
                        authorKey = item.author?.id?.let { "gr:$it" },
                        title = title,
                        coverUrl = upscaleCoverUrl(item.imageUrl)
                    )
                }.take(limit)
        }

    private suspend fun fetchAutoComplete(query: String): List<GoodreadsAutoCompleteItem> {
        val url =
            baseUrl
                .toHttpUrl()
                .newBuilder()
                .addPathSegments("book/auto_complete")
                .addQueryParameter("format", "json")
                .addQueryParameter("q", query)
                .build()
                .toString()

        val request =
            Request
                .Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()

        val body =
            runCancellableCatching {
                httpClient.newCall(request).awaitResponse().use { response ->
                    if (!response.isSuccessful) return@use null
                    response.body?.string()
                }
            }.getOrNull() ?: return emptyList()

        return runCatching {
            json.decodeFromString<List<GoodreadsAutoCompleteItem>>(body)
        }.getOrDefault(emptyList())
    }

    internal fun upscaleCoverUrl(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        if (rawUrl.contains("/nophoto/", ignoreCase = true)) return null
        val httpsUrl = rawUrl.replace("http://", "https://")
        return THUMBNAIL_SUFFIX_REGEX.replace(httpsUrl, "._SY300_.")
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://www.goodreads.com"
        private const val USER_AGENT = "ShelfieAndroid/1.0 (https://github.com/jnmbk/shelfie)"
        private val THUMBNAIL_SUFFIX_REGEX = Regex("\\._S[XY]\\d+_\\.")
    }
}
