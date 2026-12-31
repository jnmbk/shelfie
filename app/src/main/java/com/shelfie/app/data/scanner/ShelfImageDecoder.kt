package com.shelfie.app.data.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import kotlin.math.max

object ShelfImageDecoder {
    private const val MAX_DIMENSION_PX = 1600
    private const val JPEG_QUALITY = 85

    fun decodeOrientedBitmap(context: Context, uri: Uri, maxDimensionPx: Int = MAX_DIMENSION_PX): Bitmap? {
        val bounds =
            BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val decodeOptions =
            BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
            }
        val rawBitmap =
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return null

        val rotationDegrees = readExifRotationDegrees(context, uri)
        val oriented =
            if (rotationDegrees != 0) {
                rotateBitmap(rawBitmap, rotationDegrees.toFloat()).also {
                    if (it !== rawBitmap) rawBitmap.recycle()
                }
            } else {
                rawBitmap
            }

        val largestSide = max(oriented.width, oriented.height)
        if (largestSide <= maxDimensionPx) return oriented

        val scale = maxDimensionPx.toFloat() / largestSide.toFloat()
        val scaledWidth = (oriented.width * scale).toInt().coerceAtLeast(1)
        val scaledHeight = (oriented.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(oriented, scaledWidth, scaledHeight, true)
        if (scaled !== oriented) oriented.recycle()
        return scaled
    }

    fun rotateBitmap(source: Bitmap, degrees: Float): Bitmap {
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    fun compressToJpeg(bitmap: Bitmap, quality: Int = JPEG_QUALITY): ByteArray {
        val output = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)
        return output.toByteArray()
    }

    private fun readExifRotationDegrees(context: Context, uri: Uri): Int = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val exif = ExifInterface(stream)
            when (
                exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            ) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } ?: 0
    }.getOrDefault(0)

    private fun calculateInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
        var sampleSize = 1
        while (width / (sampleSize * 2) >= maxDimension && height / (sampleSize * 2) >= maxDimension) {
            sampleSize *= 2
        }
        return sampleSize
    }
}
