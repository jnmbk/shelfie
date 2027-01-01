package com.shelfie.app.data.scanner

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class MlKitTextExtractor {
    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    /**
     * Runs ML Kit Latin OCR across 270, 90, and 0 degrees on a contrast-enhanced bitmap,
     * extracting individual Text.Line items, reporting per-orientation progress, and respecting
     * coroutine cancellation between passes.
     */
    suspend fun extractBlocksMultiOrientation(
        bitmap: Bitmap,
        onOrientationProgress: (completed: Int, total: Int) -> Unit = { _, _ -> }
    ): List<OcrBlock> = withContext(Dispatchers.Default) {
        val allLines = mutableListOf<OcrBlock>()
        val enhanced = ShelfImageDecoder.enhanceForOcr(bitmap)
        val orientations = listOf(270, 90, 0)

        try {
            orientations.forEachIndexed { index, degrees ->
                currentCoroutineContext().ensureActive()
                val ocrBitmap =
                    if (degrees == 0) {
                        enhanced
                    } else {
                        ShelfImageDecoder.rotateBitmap(enhanced, degrees.toFloat())
                    }
                val colorBitmap =
                    if (degrees == 0) {
                        bitmap
                    } else {
                        ShelfImageDecoder.rotateBitmap(bitmap, degrees.toFloat())
                    }

                try {
                    val inputImage = InputImage.fromBitmap(ocrBitmap, 0)
                    val visionText = recognizer.process(inputImage).await()
                    currentCoroutineContext().ensureActive()

                    for (block in visionText.textBlocks) {
                        for (line in block.lines) {
                            val angle = line.angle
                            if (abs(angle) > MAX_LINE_ANGLE_DEGREES) continue

                            val lineConfidence = line.confidence ?: DEFAULT_LINE_CONFIDENCE
                            if (lineConfidence < MIN_LINE_CONFIDENCE) continue

                            val box = line.boundingBox ?: continue
                            val padX = (box.height() * 0.25f).toInt().coerceIn(4, 14)
                            val padY = (box.height() * 0.14f).toInt().coerceIn(2, 6)
                            val sampledRgb =
                                BookCoverColorSampler.sampleDominantRgbFromBitmap(
                                    bitmap = colorBitmap,
                                    left = box.left - padX,
                                    top = box.top - padY,
                                    right = box.right + padX,
                                    bottom = box.bottom + padY
                                )

                            allLines.add(
                                OcrBlock(
                                    text = line.text,
                                    left = box.left,
                                    top = box.top,
                                    right = box.right,
                                    bottom = box.bottom,
                                    rotationDegrees = degrees,
                                    dominantSpineRgb = sampledRgb,
                                    confidence = lineConfidence,
                                    imageWidth = ocrBitmap.width,
                                    imageHeight = ocrBitmap.height
                                )
                            )
                        }
                    }
                } finally {
                    if (ocrBitmap !== enhanced) ocrBitmap.recycle()
                    if (colorBitmap !== bitmap) colorBitmap.recycle()
                }
                onOrientationProgress(index + 1, orientations.size)
            }
        } finally {
            if (enhanced !== bitmap) enhanced.recycle()
        }
        allLines
    }

    companion object {
        private const val MAX_LINE_ANGLE_DEGREES = 24f
        private const val MIN_LINE_CONFIDENCE = 0.34f
        private const val DEFAULT_LINE_CONFIDENCE = 0.72f
    }
}
