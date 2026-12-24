package com.example.ui.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

data class DualScanFrameOutput(
    val barcodes: List<String>,
    val formatLabels: List<String>,
    val ocrLines: List<String>
)

/**
 * Shared ML Kit dual processor: runs ALL-barcode detection AND Latin OCR text recognition
 * simultaneously on the same captured camera frame or gallery photo.
 */
object BarcodeScannerConfig {
    val options: BarcodeScannerOptions = BarcodeScannerOptions.Builder()
        .setBarcodeFormats(
            Barcode.FORMAT_CODE_128,
            Barcode.FORMAT_CODE_39,
            Barcode.FORMAT_CODE_93,
            Barcode.FORMAT_CODABAR,
            Barcode.FORMAT_EAN_13,
            Barcode.FORMAT_EAN_8,
            Barcode.FORMAT_ITF,
            Barcode.FORMAT_UPC_A,
            Barcode.FORMAT_UPC_E,
            Barcode.FORMAT_QR_CODE,
            Barcode.FORMAT_DATA_MATRIX,
            Barcode.FORMAT_PDF417,
            Barcode.FORMAT_AZTEC
        )
        .build()

    fun formatLabel(format: Int): String = when (format) {
        Barcode.FORMAT_CODE_128 -> "CODE-128"
        Barcode.FORMAT_CODE_39 -> "CODE-39"
        Barcode.FORMAT_CODE_93 -> "CODE-93"
        Barcode.FORMAT_CODABAR -> "CODABAR"
        Barcode.FORMAT_EAN_13 -> "EAN-13"
        Barcode.FORMAT_EAN_8 -> "EAN-8"
        Barcode.FORMAT_ITF -> "ITF"
        Barcode.FORMAT_UPC_A -> "UPC-A"
        Barcode.FORMAT_UPC_E -> "UPC-E"
        Barcode.FORMAT_QR_CODE -> "QR"
        Barcode.FORMAT_DATA_MATRIX -> "DATA MATRIX"
        Barcode.FORMAT_PDF417 -> "PDF417"
        Barcode.FORMAT_AZTEC -> "AZTEC"
        else -> "BARCODE"
    }

    suspend fun scanLabelFromUri(context: Context, uri: Uri): Result<DualScanFrameOutput> {
        return withContext(Dispatchers.IO) {
            runCatching {
                val inputImage = InputImage.fromFilePath(context, uri)
                runDualMlKit(inputImage)
            }
        }
    }

    suspend fun scanLabelFromBitmap(bitmap: Bitmap): Result<DualScanFrameOutput> {
        return withContext(Dispatchers.Default) {
            runCatching {
                val inputImage = InputImage.fromBitmap(bitmap, 0)
                runDualMlKit(inputImage)
            }
        }
    }

    private suspend fun runDualMlKit(image: InputImage): DualScanFrameOutput = coroutineScope {
        val barcodeDeferred = async { detectAllBarcodes(image) }
        val ocrDeferred = async { recognizeAllTextLines(image) }

        val barcodePairs = barcodeDeferred.await()
        val ocrLines = ocrDeferred.await()

        DualScanFrameOutput(
            barcodes = barcodePairs.map { it.first },
            formatLabels = barcodePairs.map { it.second }.distinct(),
            ocrLines = ocrLines
        )
    }

    private suspend fun detectAllBarcodes(image: InputImage): List<Pair<String, String>> {
        val scanner = BarcodeScanning.getClient(options)
        return try {
            suspendCancellableCoroutine { cont ->
                scanner.process(image)
                    .addOnSuccessListener { barcodes ->
                        val detected = barcodes.mapNotNull { bc ->
                            val raw = bc.rawValue?.trim()
                            if (raw.isNullOrEmpty()) null else raw to formatLabel(bc.format)
                        }
                        cont.resume(detected)
                    }
                    .addOnFailureListener {
                        cont.resume(emptyList())
                    }
            }
        } finally {
            scanner.close()
        }
    }

    private suspend fun recognizeAllTextLines(image: InputImage): List<String> {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            suspendCancellableCoroutine { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { visionText ->
                        val lines = visionText.textBlocks.flatMap { block ->
                            block.lines.map { line -> line.text.trim() }
                        }.filter { it.isNotEmpty() }
                        cont.resume(lines)
                    }
                    .addOnFailureListener {
                        cont.resume(emptyList())
                    }
            }
        } finally {
            recognizer.close()
        }
    }

    /**
     * Converts a CameraX ImageCapture ImageProxy (JPEG or YUV) into an upright Bitmap
     * safely bounded in memory for fast, crisp dual Barcode + OCR recognition.
     */
    fun imageProxyToRotatedBitmap(imageProxy: ImageProxy): Bitmap? {
        return runCatching {
            val rawBitmap = if (imageProxy.planes.size == 1) {
                val buffer = imageProxy.planes[0].buffer
                val bytes = ByteArray(buffer.remaining())
                buffer.get(bytes)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } else {
                imageProxy.toBitmap()
            } ?: return@runCatching null

            val rotation = imageProxy.imageInfo.rotationDegrees
            val maxDim = 1800f
            val scale = minOf(
                1f,
                maxDim / maxOf(rawBitmap.width, rawBitmap.height).toFloat()
            )

            if (rotation == 0 && scale >= 0.99f) {
                rawBitmap
            } else {
                val matrix = Matrix().apply {
                    if (scale < 0.99f) postScale(scale, scale)
                    if (rotation != 0) postRotate(rotation.toFloat())
                }
                val transformed = Bitmap.createBitmap(
                    rawBitmap,
                    0,
                    0,
                    rawBitmap.width,
                    rawBitmap.height,
                    matrix,
                    true
                )
                if (transformed != rawBitmap) {
                    rawBitmap.recycle()
                }
                transformed
            }
        }.getOrNull()
    }
}
