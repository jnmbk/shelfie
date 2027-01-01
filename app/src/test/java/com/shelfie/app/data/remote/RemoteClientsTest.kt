package com.shelfie.app.data.remote

import com.shelfie.app.data.scanner.GeminiVisionBookClient
import java.util.Base64
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RemoteClientsTest {
    private lateinit var server: MockWebServer
    private lateinit var httpClient: OkHttpClient
    private lateinit var json: Json

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        httpClient = OkHttpClient()
        json =
            Json {
                ignoreUnknownKeys = true
                isLenient = true
                coerceInputValues = true
            }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `OpenLibraryClient parses book search and author works`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                    {
                      "docs": [
                        {
                          "key": "/works/OL27448W",
                          "title": "Dune",
                          "author_name": ["Frank Herbert"],
                          "author_key": ["OL79034A"],
                          "first_publish_year": 1965,
                          "cover_i": 12345,
                          "isbn": ["9780441172719"]
                        }
                      ]
                    }
                """.trimIndent()
            )
        )

        val client =
            OpenLibraryClient(
                httpClient = httpClient,
                json = json,
                baseUrl = server.url("/").toString()
            )

        val books = client.searchBooks("Dune")
        assertEquals(1, books.size)
        assertEquals("Dune", books.first().title)
        assertEquals("Frank Herbert", books.first().author)
        assertEquals("OL79034A", books.first().authorKey)
        assertEquals("https://covers.openlibrary.org/b/id/12345-M.jpg", books.first().coverUrl)

        val recorded = server.takeRequest()
        assertTrue(recorded.getHeader("User-Agent").orEmpty().startsWith("ShelfieAndroid"))
    }

    @Test
    fun `GoogleBooksClient upgrades http cover links to https and filters author works`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                    {
                      "items": [
                        {
                          "id": "vol1",
                          "volumeInfo": {
                            "title": "Tutunamayanlar",
                            "authors": ["Oğuz Atay"],
                            "publishedDate": "1972-01-01",
                            "industryIdentifiers": [
                              { "type": "ISBN_13", "identifier": "9789754700114" }
                            ],
                            "imageLinks": {
                              "thumbnail": "http://books.google.com/thumb.jpg"
                            }
                          }
                        }
                      ]
                    }
                """.trimIndent()
            )
        )

        val client =
            GoogleBooksClient(
                httpClient = httpClient,
                json = json,
                baseUrl = server.url("/").toString()
            )

        val works = client.fetchAuthorWorks("Oğuz Atay")
        assertEquals(1, works.size)
        assertEquals("Tutunamayanlar", works.first().title)
        assertEquals(1972, works.first().firstPublishYear)
        assertEquals("https://books.google.com/thumb.jpg", works.first().coverUrl)
        assertEquals("9789754700114", works.first().isbn)
    }

    @Test
    fun `GeminiVisionBookClient sends key in header and parses book JSON`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                    {
                      "candidates": [
                        {
                          "content": {
                            "parts": [
                              {
                                "text": "```json\n{\"books\":[{\"title\":\"Saatleri Ayarlama Enstitüsü\",\"author\":\"Ahmet Hamdi Tanpınar\",\"confidence\":0.95,\"spineColorHex\":\"#8C3B2B\"}]}\n```"
                              }
                            ]
                          }
                        }
                      ]
                    }
                """.trimIndent()
            )
        )

        val client =
            GeminiVisionBookClient(
                httpClient = httpClient,
                json = json,
                baseUrl = server.url("/").toString(),
                base64Encoder = { bytes -> Base64.getEncoder().encodeToString(bytes) }
            )

        val result =
            client.recognizeBooks(
                imageJpegBytes = byteArrayOf(1, 2, 3),
                apiKey = "test-api-key",
                model = "gemini-2.5-flash"
            )

        assertTrue(result.isSuccess)
        val books = result.getOrThrow()
        assertEquals(1, books.size)
        assertEquals("Saatleri Ayarlama Enstitüsü", books.first().title)
        assertEquals("Ahmet Hamdi Tanpınar", books.first().author)
        assertEquals(0x8C3B2B, books.first().dominantSpineRgb)

        val recorded = server.takeRequest()
        assertEquals("test-api-key", recorded.getHeader("x-goog-api-key"))
        assertTrue(recorded.path.orEmpty().contains("gemini-2.5-flash:generateContent"))
    }

    @Test
    fun `GoodreadsCatalogClient parses Turkish books and upscales cover thumbnails`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                    [
                      {
                        "bookId": "107344844",
                        "workId": "130405589",
                        "bookTitleBare": "Gençlik Hazinesi",
                        "imageUrl": "https://i.gr-assets.com/images/S/compressed.photo.goodreads.com/books/1679340022i/107344844._SX50_.jpg",
                        "author": {
                          "id": 9838672,
                          "name": "Sait Çamlıca"
                        }
                      },
                      {
                        "bookId": "999",
                        "workId": "888",
                        "bookTitleBare": "No Photo Book",
                        "imageUrl": "https://i.gr-assets.com/images/S/compressed.photo.goodreads.com/nophoto/book/111x148._SX50_.png",
                        "author": {
                          "id": 1,
                          "name": "Unknown Author"
                        }
                      }
                    ]
                """.trimIndent()
            )
        )

        val client =
            GoodreadsCatalogClient(
                httpClient = httpClient,
                json = json,
                baseUrl = server.url("/").toString()
            )

        val books = client.searchBooks("gençlik hazinesi")
        assertEquals(2, books.size)
        assertEquals("Gençlik Hazinesi", books.first().title)
        assertEquals("Sait Çamlıca", books.first().author)
        assertEquals(
            "https://i.gr-assets.com/images/S/compressed.photo.goodreads.com/books/1679340022i/107344844._SY300_.jpg",
            books.first().coverUrl
        )
        assertEquals("", books[1].author)
        assertEquals(null, books[1].coverUrl)
    }
}
