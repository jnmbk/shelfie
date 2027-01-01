package com.shelfie.app

import android.content.Context
import com.shelfie.app.data.local.ShelfieDatabase
import com.shelfie.app.data.local.UserPreferencesRepository
import com.shelfie.app.data.remote.BookCatalogService
import com.shelfie.app.data.remote.CatalogRateLimitBus
import com.shelfie.app.data.remote.CombinedBookCatalogService
import com.shelfie.app.data.remote.GoodreadsCatalogClient
import com.shelfie.app.data.remote.GoogleBooksClient
import com.shelfie.app.data.remote.OpenLibraryClient
import com.shelfie.app.data.repository.LibraryRepository
import com.shelfie.app.data.scanner.BookCoverColorSampler
import com.shelfie.app.data.scanner.GeminiVisionBookClient
import com.shelfie.app.data.scanner.MlKitTextExtractor
import com.shelfie.app.data.scanner.ShelfPhotoScanner
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import okhttp3.Dispatcher
import okhttp3.OkHttpClient

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val json: Json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

    val catalogRateLimitBus: CatalogRateLimitBus = CatalogRateLimitBus()

    val httpClient: OkHttpClient =
        OkHttpClient
            .Builder()
            .dispatcher(
                Dispatcher().apply {
                    maxRequests = 32
                    maxRequestsPerHost = 8
                }
            )
            .addInterceptor { chain ->
                val request = chain.request()
                val response = chain.proceed(request)
                val host = request.url.host
                if (response.code == 429) {
                    catalogRateLimitBus.notifyRateLimited(host)
                } else if (response.isSuccessful) {
                    catalogRateLimitBus.notifySuccess(host)
                }
                response
            }
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

    val database: ShelfieDatabase = ShelfieDatabase.create(appContext)

    val preferencesRepository: UserPreferencesRepository = UserPreferencesRepository(appContext)

    private val openLibraryClient = OpenLibraryClient(httpClient = httpClient, json = json)
    private val googleBooksClient = GoogleBooksClient(httpClient = httpClient, json = json)
    private val goodreadsClient = GoodreadsCatalogClient(httpClient = httpClient, json = json)

    val catalogService: BookCatalogService =
        CombinedBookCatalogService(
            openLibraryClient = openLibraryClient,
            googleBooksClient = googleBooksClient,
            goodreadsClient = goodreadsClient
        )

    private val bookCoverColorSampler = BookCoverColorSampler(httpClient = httpClient)

    val libraryRepository: LibraryRepository =
        LibraryRepository(
            bookDao = database.bookDao(),
            authorWorkCacheDao = database.authorWorkCacheDao(),
            catalogService = catalogService,
            bookcaseDao = database.bookcaseDao(),
            coverColorSampler = bookCoverColorSampler
        )

    private val mlKitTextExtractor = MlKitTextExtractor()
    private val geminiVisionBookClient = GeminiVisionBookClient(httpClient = httpClient, json = json)

    val shelfPhotoScanner: ShelfPhotoScanner =
        ShelfPhotoScanner(
            context = appContext,
            mlKitTextExtractor = mlKitTextExtractor,
            geminiVisionBookClient = geminiVisionBookClient,
            catalogService = catalogService,
            coverColorSampler = bookCoverColorSampler,
            rateLimitBus = catalogRateLimitBus
        )
}
