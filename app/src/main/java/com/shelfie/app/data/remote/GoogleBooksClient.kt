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
private data class GoogleBooksResponse(val items: List<GoogleBooksVolume> = emptyList())

@Serializable
private data class GoogleBooksVolume(val id: String = "", val volumeInfo: GoogleBooksVolumeInfo? = null)

@Serializable
private data class GoogleBooksVolumeInfo(
    val title: String? = null,
    val subtitle: String? = null,
    val authors: List<String> = emptyList(),
    val publishedDate: String? = null,
    val description: String? = null,
    val language: String? = null,
    val industryIdentifiers: List<GoogleBooksIdentifier> = emptyList(),
    val imageLinks: GoogleBooksImageLinks? = null
)

@Serializable
private data class GoogleBooksIdentifier(val type: String? = null, val identifier: String? = null)

@Serializable
private data class GoogleBooksImageLinks(val smallThumbnail: String? = null, val thumbnail: String? = null)

class GoogleBooksClient(
    private val httpClient: OkHttpClient,
    private val json: Json,
    private val baseUrl: String = DEFAULT_BASE_URL
) {
    suspend fun searchBooks(query: String, authorHint: String? = null, limit: Int = 8): List<CatalogBook> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext emptyList()
            val formattedQuery =
                if (!authorHint.isNullOrBlank()) {
                    "${query.trim()} ${authorHint.trim()}"
                } else {
                    query.trim()
                }
            val volumes = fetchVolumes(formattedQuery, maxResults = limit.coerceIn(1, 40))
            volumes.mapNotNull { volume ->
                val info = volume.volumeInfo ?: return@mapNotNull null
                val title = info.title?.trim().orEmpty()
                if (title.isBlank()) return@mapNotNull null
                CatalogBook(
                    title = title,
                    author = info.authors.firstOrNull()?.trim().orEmpty(),
                    isbn = extractPreferredIsbn(info.industryIdentifiers),
                    publishedYear = extractYear(info.publishedDate),
                    coverUrl = normalizeCoverUrl(info.imageLinks?.thumbnail ?: info.imageLinks?.smallThumbnail),
                    description = info.description?.trim()
                )
            }
        }

    suspend fun searchByIsbn(isbn: String): CatalogBook? {
        val cleaned = TextNormalizer.normalizeIsbn(isbn) ?: return null
        return searchBooks(query = "isbn:$cleaned", limit = 3).firstOrNull()
    }

    suspend fun fetchAuthorWorks(authorName: String, limit: Int = 40): List<RemoteAuthorWork> =
        withContext(Dispatchers.IO) {
            if (authorName.isBlank()) return@withContext emptyList()
            val volumes =
                fetchVolumes(
                    query = "inauthor:\"${authorName.trim()}\"",
                    maxResults = limit.coerceIn(1, 40)
                )
            val normalizedAuthor = TextNormalizer.normalizeAuthor(authorName)
            volumes.mapNotNull { volume ->
                val info = volume.volumeInfo ?: return@mapNotNull null
                val title = info.title?.trim().orEmpty()
                if (title.isBlank()) return@mapNotNull null
                val authorMatches =
                    info.authors.any { candidate ->
                        val normCandidate = TextNormalizer.normalizeAuthor(candidate)
                        normCandidate == normalizedAuthor ||
                            normCandidate.contains(normalizedAuthor) ||
                            normalizedAuthor.contains(normCandidate)
                    }
                if (!authorMatches) return@mapNotNull null

                RemoteAuthorWork(
                    workId = "gb:${volume.id.ifBlank { TextNormalizer.normalizeTitle(title) }}",
                    authorName = info.authors.firstOrNull()?.trim().orEmpty().ifBlank { authorName },
                    title = title,
                    firstPublishYear = extractYear(info.publishedDate),
                    coverUrl = normalizeCoverUrl(info.imageLinks?.thumbnail ?: info.imageLinks?.smallThumbnail),
                    isbn = extractPreferredIsbn(info.industryIdentifiers),
                    language = info.language,
                    description = info.description?.trim()
                )
            }
        }

    private suspend fun fetchVolumes(query: String, maxResults: Int): List<GoogleBooksVolume> {
        val url =
            baseUrl
                .toHttpUrl()
                .newBuilder()
                .addPathSegments("books/v1/volumes")
                .addQueryParameter("q", query)
                .addQueryParameter("printType", "books")
                .addQueryParameter("maxResults", maxResults.toString())
                .build()
                .toString()

        val request =
            Request
                .Builder()
                .url(url)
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
            json.decodeFromString<GoogleBooksResponse>(body).items
        }.getOrDefault(emptyList())
    }

    private fun extractPreferredIsbn(identifiers: List<GoogleBooksIdentifier>): String? {
        val isbn13 =
            identifiers
                .firstOrNull { it.type.equals("ISBN_13", ignoreCase = true) }
                ?.identifier
        if (!isbn13.isNullOrBlank()) return TextNormalizer.normalizeIsbn(isbn13)
        val isbn10 =
            identifiers
                .firstOrNull { it.type.equals("ISBN_10", ignoreCase = true) }
                ?.identifier
        return TextNormalizer.normalizeIsbn(isbn10)
    }

    private fun normalizeCoverUrl(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return url.replace("http://", "https://")
    }

    private fun extractYear(rawDate: String?): Int? {
        if (rawDate.isNullOrBlank()) return null
        return YEAR_REGEX.find(rawDate)?.value?.toIntOrNull()
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://www.googleapis.com"
        private val YEAR_REGEX = Regex("\\b(1\\d{3}|20\\d{2})\\b")
    }
}
