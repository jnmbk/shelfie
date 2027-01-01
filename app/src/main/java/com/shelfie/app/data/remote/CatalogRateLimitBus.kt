package com.shelfie.app.data.remote

import java.util.concurrent.CopyOnWriteArrayList

interface CatalogRateLimitListener {
    fun onCatalogRateLimited(host: String)

    fun onCatalogRequestSucceeded(host: String)
}

/**
 * Lightweight event bus connecting OkHttp responses from catalog hosts (Goodreads, Open Library,
 * Google Books) to active scan sessions so any HTTP 429 globally throttles parallel workers.
 */
class CatalogRateLimitBus {
    private val listeners = CopyOnWriteArrayList<CatalogRateLimitListener>()

    fun register(listener: CatalogRateLimitListener) {
        listeners.addIfAbsent(listener)
    }

    fun unregister(listener: CatalogRateLimitListener) {
        listeners.remove(listener)
    }

    fun notifyRateLimited(host: String) {
        if (!isCatalogHost(host)) return
        for (listener in listeners) {
            listener.onCatalogRateLimited(host)
        }
    }

    fun notifySuccess(host: String) {
        if (!isCatalogHost(host)) return
        for (listener in listeners) {
            listener.onCatalogRequestSucceeded(host)
        }
    }

    companion object {
        private val CATALOG_HOST_SUFFIXES =
            listOf(
                "goodreads.com",
                "openlibrary.org",
                "googleapis.com"
            )

        fun isCatalogHost(host: String): Boolean {
            val lower = host.lowercase()
            return CATALOG_HOST_SUFFIXES.any { suffix -> lower == suffix || lower.endsWith(".$suffix") }
        }
    }
}
