package com.shelfie.app.data.remote

import com.shelfie.app.domain.matching.TextNormalizer
import com.shelfie.app.domain.model.CatalogBook
import com.shelfie.app.domain.model.RemoteAuthorWork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
private data class OpenLibrarySearchResponse(val docs: List<OpenLibrarySearchDoc> = emptyList())

@Serializable
private data class OpenLibrarySearchDoc(
    val key: String? = null,
    val title: String? = null,
    @SerialName("author_name") val authorNames: List<String> = emptyList(),
    @SerialName("author_key") val authorKeys: List<String> = emptyList(),
    @SerialName("first_publish_year") val firstPublishYear: Int? = null,
    @SerialName("cover_i") val coverId: Long? = null,
    val isbn: List<String> = emptyList(),
    val language: List<String> = emptyList()
)

@Serializable
private data class OpenLibraryAuthorSearchResponse(val docs: List<OpenLibraryAuthorDoc> = emptyList())

@Serializable
private data class OpenLibraryAuthorDoc(
    val key: String? = null,
    val name: String? = null,
    @SerialName("work_count") val workCount: Int = 0
)

@Serializable
private data class OpenLibraryWorksResponse(val entries: List<OpenLibraryWorkEntry> = emptyList())

@Serializable
private data class OpenLibraryWorkEntry(
    val key: String? = null,
    val title: String? = null,
    val covers: List<Long> = emptyList(),
    @SerialName("first_publish_date") val firstPublishDate: String? = null
)

class OpenLibraryClient(
    private val httpClient: OkHttpClient,
    private val json: Json,
    private val baseUrl: String = DEFAULT_BASE_URL
) {
    suspend fun searchBooks(query: String, authorHint: String? = null, limit: Int = 8): List<CatalogBook> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext emptyList()
            val urlBuilder =
                baseUrl
                    .toHttpUrl()
                    .newBuilder()
                    .addPathSegment("search.json")
                    .addQueryParameter("limit", limit.toString())
                    .addQueryParameter("fields", SEARCH_FIELDS)

            val combinedQuery =
                if (!authorHint.isNullOrBlank()) {
                    "${query.trim()} ${authorHint.trim()}"
                } else {
                    query.trim()
                }
            urlBuilder.addQueryParameter("q", combinedQuery)

            val body = executeGet(urlBuilder.build().toString()) ?: return@withContext emptyList()
            val response =
                runCatching {
                    json.decodeFromString<OpenLibrarySearchResponse>(body)
                }.getOrNull() ?: return@withContext emptyList()

            response.docs.mapNotNull { doc ->
                val title = doc.title?.trim().orEmpty()
                if (title.isBlank()) return@mapNotNull null
                CatalogBook(
                    title = title,
                    author = doc.authorNames.firstOrNull()?.trim().orEmpty(),
                    authorKey = doc.authorKeys.firstOrNull()?.removePrefix("/authors/"),
                    workKey = doc.key,
                    isbn = doc.isbn.firstOrNull { it.length == 13 } ?: doc.isbn.firstOrNull(),
                    publishedYear = doc.firstPublishYear,
                    coverUrl = doc.coverId?.let(::buildCoverUrl)
                )
            }
        }

    suspend fun searchByIsbn(isbn: String): CatalogBook? {
        val cleaned = TextNormalizer.normalizeIsbn(isbn) ?: return null
        return searchBooks(query = "isbn:$cleaned", limit = 3).firstOrNull()
    }

    suspend fun resolveAuthorKey(authorName: String): String? = withContext(Dispatchers.IO) {
        if (authorName.isBlank()) return@withContext null
        val url =
            baseUrl
                .toHttpUrl()
                .newBuilder()
                .addPathSegments("search/authors.json")
                .addQueryParameter("q", authorName.trim())
                .addQueryParameter("limit", "5")
                .build()
                .toString()

        val body = executeGet(url) ?: return@withContext null
        val response =
            runCatching {
                json.decodeFromString<OpenLibraryAuthorSearchResponse>(body)
            }.getOrNull() ?: return@withContext null

        val normalizedTarget = TextNormalizer.normalizeAuthor(authorName)
        val bestMatch =
            response.docs
                .filter { !it.key.isNullOrBlank() }
                .sortedWith(
                    compareByDescending<OpenLibraryAuthorDoc> {
                        TextNormalizer.normalizeAuthor(it.name.orEmpty()) == normalizedTarget
                    }.thenByDescending { it.workCount }
                )
                .firstOrNull()

        bestMatch?.key?.removePrefix("/authors/")
    }

    suspend fun fetchAuthorWorks(
        authorName: String,
        authorKey: String? = null,
        limit: Int = 100
    ): Pair<String?, List<RemoteAuthorWork>> = withContext(Dispatchers.IO) {
        val resolvedKey =
            authorKey?.removePrefix("/authors/")?.takeIf { it.isNotBlank() }
                ?: resolveAuthorKey(authorName)

        val worksFromAuthorEndpoint =
            if (!resolvedKey.isNullOrBlank()) {
                fetchWorksByKey(resolvedKey, authorName, limit)
            } else {
                emptyList()
            }

        val worksFromSearch = fetchWorksByAuthorSearch(authorName, resolvedKey, limit = 50)
        resolvedKey to (worksFromAuthorEndpoint + worksFromSearch)
    }

    private suspend fun fetchWorksByKey(authorKey: String, authorName: String, limit: Int): List<RemoteAuthorWork> {
        val url =
            baseUrl
                .toHttpUrl()
                .newBuilder()
                .addPathSegment("authors")
                .addPathSegment(authorKey)
                .addPathSegment("works.json")
                .addQueryParameter("limit", limit.toString())
                .build()
                .toString()

        val body = executeGet(url) ?: return emptyList()
        val response =
            runCatching {
                json.decodeFromString<OpenLibraryWorksResponse>(body)
            }.getOrNull() ?: return emptyList()

        return response.entries.mapNotNull { entry ->
            val title = entry.title?.trim().orEmpty()
            val key = entry.key?.trim().orEmpty()
            if (title.isBlank() || key.isBlank()) return@mapNotNull null
            RemoteAuthorWork(
                workId = key,
                authorName = authorName,
                authorKey = authorKey,
                title = title,
                firstPublishYear = extractYear(entry.firstPublishDate),
                coverUrl = entry.covers.firstOrNull { it > 0 }?.let(::buildCoverUrl)
            )
        }
    }

    private suspend fun fetchWorksByAuthorSearch(
        authorName: String,
        authorKey: String?,
        limit: Int
    ): List<RemoteAuthorWork> {
        val url =
            baseUrl
                .toHttpUrl()
                .newBuilder()
                .addPathSegment("search.json")
                .addQueryParameter("author", authorName.trim())
                .addQueryParameter("limit", limit.toString())
                .addQueryParameter("fields", SEARCH_FIELDS)
                .build()
                .toString()

        val body = executeGet(url) ?: return emptyList()
        val response =
            runCatching {
                json.decodeFromString<OpenLibrarySearchResponse>(body)
            }.getOrNull() ?: return emptyList()

        val normalizedAuthor = TextNormalizer.normalizeAuthor(authorName)
        return response.docs.mapNotNull { doc ->
            val title = doc.title?.trim().orEmpty()
            if (title.isBlank()) return@mapNotNull null
            val authorMatches =
                doc.authorNames.any { candidateAuthor ->
                    val normalizedCandidate = TextNormalizer.normalizeAuthor(candidateAuthor)
                    normalizedCandidate == normalizedAuthor ||
                        normalizedCandidate.contains(normalizedAuthor) ||
                        normalizedAuthor.contains(normalizedCandidate)
                }
            if (!authorMatches) return@mapNotNull null

            RemoteAuthorWork(
                workId = doc.key ?: "ol:${TextNormalizer.normalizeTitle(title)}",
                authorName = doc.authorNames.firstOrNull()?.trim().orEmpty().ifBlank { authorName },
                authorKey = doc.authorKeys.firstOrNull()?.removePrefix("/authors/") ?: authorKey,
                title = title,
                firstPublishYear = doc.firstPublishYear,
                coverUrl = doc.coverId?.let(::buildCoverUrl),
                isbn = doc.isbn.firstOrNull { it.length == 13 } ?: doc.isbn.firstOrNull(),
                language = doc.language.firstOrNull()
            )
        }
    }

    private suspend fun executeGet(url: String): String? {
        val request =
            Request
                .Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()
        return runCancellableCatching {
            httpClient.newCall(request).awaitResponse().use { response ->
                if (!response.isSuccessful) return@use null
                response.body?.string()
            }
        }.getOrNull()
    }

    private fun extractYear(rawDate: String?): Int? {
        if (rawDate.isNullOrBlank()) return null
        return YEAR_REGEX.find(rawDate)?.value?.toIntOrNull()
    }

    private fun buildCoverUrl(coverId: Long): String = "https://covers.openlibrary.org/b/id/$coverId-M.jpg"

    companion object {
        const val DEFAULT_BASE_URL = "https://openlibrary.org"
        private const val USER_AGENT = "ShelfieAndroid/1.0 (https://github.com/jnmbk/shelfie)"
        private const val SEARCH_FIELDS =
            "key,title,author_name,author_key,first_publish_year,cover_i,isbn,language"
        private val YEAR_REGEX = Regex("\\b(1\\d{3}|20\\d{2})\\b")
    }
}
