package com.shelfie.app.data.scanner

import android.content.Context
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.shelfie.app.domain.matching.TextNormalizer
import kotlinx.coroutines.tasks.await

sealed interface IsbnScanResult {
    data class Success(val isbn: String) : IsbnScanResult

    data object Cancelled : IsbnScanResult

    data class NotAnIsbn(val rawValue: String) : IsbnScanResult

    data class Error(val message: String) : IsbnScanResult
}

object IsbnBarcodeScanner {
    suspend fun scanIsbn(context: Context): IsbnScanResult = try {
        val options =
            GmsBarcodeScannerOptions
                .Builder()
                .setBarcodeFormats(
                    Barcode.FORMAT_EAN_13,
                    Barcode.FORMAT_EAN_8
                ).enableAutoZoom()
                .build()
        val scanner = GmsBarcodeScanning.getClient(context, options)
        val barcode = scanner.startScan().await()
        val rawValue = barcode.rawValue.orEmpty().trim()
        val isbn = TextNormalizer.normalizeIsbn(rawValue)
        if (isbn != null) {
            IsbnScanResult.Success(isbn)
        } else {
            IsbnScanResult.NotAnIsbn(rawValue)
        }
    } catch (e: Exception) {
        val message = e.message.orEmpty()
        if (message.contains("cancel", ignoreCase = true)) {
            IsbnScanResult.Cancelled
        } else {
            IsbnScanResult.Error(message.ifBlank { "Barcode scanner unavailable" })
        }
    }
}
