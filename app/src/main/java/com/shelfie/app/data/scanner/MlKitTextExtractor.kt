package com.shelfie.app.data.scanner

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class MlKitTextExtractor {
    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    /**
     * Runs ML Kit Latin OCR across 0, 90, and 270 degrees so horizontal stacks,
     * top-to-bottom spines, and bottom-to-top spines are all captured accurately.
     */
    suspend fun extractBlocksMultiOrientation(bitmap: Bitmap): List<OcrBlock> = withContext(Dispatchers.Default) {
        val allBlocks = mutableListOf<OcrBlock>()
        val orientations = listOf(0, 90, 270)

        for (degrees in orientations) {
            val targetBitmap =
                if (degrees == 0) {
                    bitmap
                } else {
                    ShelfImageDecoder.rotateBitmap(bitmap, degrees.toFloat())
                }
            try {
                val inputImage = InputImage.fromBitmap(targetBitmap, 0)
                val visionText = recognizer.process(inputImage).await()
                for (block in visionText.textBlocks) {
                    val box = block.boundingBox
                    allBlocks.add(
                        OcrBlock(
                            text = block.text,
                            left = box?.left ?: 0,
                            top = box?.top ?: 0,
                            right = box?.right ?: 0,
                            bottom = box?.bottom ?: 0,
                            rotationDegrees = degrees
                        )
                    )
                }
            } finally {
                if (targetBitmap !== bitmap) {
                    targetBitmap.recycle()
                }
            }
        }
        allBlocks
    }
}
