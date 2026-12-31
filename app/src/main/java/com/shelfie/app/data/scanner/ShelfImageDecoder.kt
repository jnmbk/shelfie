package com.shelfie.app.data.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import kotlin.math.max

object ShelfImageDecoder {
    const val MAX_OCR_DIMENSION_PX = 2800
    const val MAX_GEMINI_DIMENSION_PX = 1600
    private const val JPEG_QUALITY = 85

    fun decodeOrientedBitmap(context: Context, uri: Uri, maxDimensionPx: Int = MAX_OCR_DIMENSION_PX): Bitmap? {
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

        return scaleDownIfNeeded(oriented, maxDimensionPx, recycleSource = true)
    }

    /**
     * Applies a gentle contrast boost and shadow lift so low-light or low-contrast
     * book spine typography is easier for on-device ML Kit OCR to segment.
     */
    fun enhanceForOcr(source: Bitmap): Bitmap {
        val enhanced = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(enhanced)
        val contrast = 1.24f
        val translate = (-0.5f * contrast + 0.5f) * 255f + 8f
        val matrix =
            ColorMatrix(
                floatArrayOf(
                    contrast, 0f, 0f, 0f, translate,
                    0f, contrast, 0f, 0f, translate,
                    0f, 0f, contrast, 0f, translate,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        val paint =
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(matrix)
            }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return enhanced
    }

    fun rotateBitmap(source: Bitmap, degrees: Float): Bitmap {
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    fun compressToJpeg(
        bitmap: Bitmap,
        maxDimensionPx: Int = MAX_GEMINI_DIMENSION_PX,
        quality: Int = JPEG_QUALITY
    ): ByteArray {
        val sized = scaleDownIfNeeded(bitmap, maxDimensionPx, recycleSource = false)
        return try {
            val output = ByteArrayOutputStream()
            sized.compress(Bitmap.CompressFormat.JPEG, quality, output)
            output.toByteArray()
        } finally {
            if (sized !== bitmap) sized.recycle()
        }
    }

    private fun scaleDownIfNeeded(source: Bitmap, maxDimensionPx: Int, recycleSource: Boolean): Bitmap {
        val largestSide = max(source.width, source.height)
        if (largestSide <= maxDimensionPx) return source
        val scale = maxDimensionPx.toFloat() / largestSide.toFloat()
        val scaledWidth = (source.width * scale).toInt().coerceAtLeast(1)
        val scaledHeight = (source.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(source, scaledWidth, scaledHeight, true)
        if (recycleSource && scaled !== source) source.recycle()
        return scaled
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
