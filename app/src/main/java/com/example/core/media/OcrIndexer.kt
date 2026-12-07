package com.example.core.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import com.example.core.common.FarResult
import com.example.core.common.LocalDiagnostics
import com.example.core.common.batch
import com.example.core.common.safeDecode
import com.example.core.common.safeMl
import com.example.core.common.safeRoom
import com.example.core.database.FarDatabase
import com.example.core.database.OcrIndexEntity
import com.google.mlkit.common.sdkinternal.MlKitContext
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max

/** Offline on-device ML Kit OCR helper for Viewer Live Text and local Search indexing. */
class OcrIndexer(private val context: Context) {
    private val db: FarDatabase by lazy { FarDatabase.get(context) }

    suspend fun recognizeTextSafe(bitmap: Bitmap): FarResult<String> = withContext(Dispatchers.Default) {
        safeMl(timeoutMs = 15_000L) {
            runCatching { MlKitContext.initializeIfNeeded(context.applicationContext) }
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                val image = InputImage.fromBitmap(bitmap, 0)
                suspendCancellableCoroutine { cont ->
                    recognizer.process(image)
                        .addOnSuccessListener { result -> if (cont.isActive) cont.resume(result.text.trim()) }
                        .addOnFailureListener { err -> if (cont.isActive) cont.resumeWithException(err) }
                }
            } finally {
                runCatching { recognizer.close() }
            }
        }
    }

    suspend fun recognizeText(bitmap: Bitmap): String =
        when (val res = recognizeTextSafe(bitmap)) {
            is FarResult.Ok -> res.value
            is FarResult.Err -> {
                LocalDiagnostics.recordBreadcrumb(context, "ocr", "recognize_text", res.error.code)
                ""
            }
        }

    suspend fun extractAndIndex(mediaId: Long, uri: Uri): FarResult<String> = withContext(Dispatchers.IO) {
        val existingRes = safeRoom { db.ocr().get(mediaId) }
        val existing = (existingRes as? FarResult.Ok)?.value
        if (existing != null) return@withContext FarResult.Ok(existing.extractedText)

        when (val bmpRes = safeDecode { decodeBounded(uri, 1280) }) {
            is FarResult.Err -> bmpRes
            is FarResult.Ok -> {
                val bmp = bmpRes.value
                try {
                    when (val textRes = recognizeTextSafe(bmp)) {
                        is FarResult.Err -> textRes
                        is FarResult.Ok -> {
                            val saveRes = safeRoom {
                                db.ocr().upsert(OcrIndexEntity(mediaId, uri.toString(), textRes.value, System.currentTimeMillis()))
                                textRes.value
                            }
                            saveRes
                        }
                    }
                } finally {
                    bmp.recycle()
                }
            }
        }
    }

    suspend fun indexBatch(
        rows: List<MediaRow>,
        chunkSize: Int = 1000,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Int = withContext(Dispatchers.IO) {
        val safeChunk = chunkSize.coerceIn(ChunkedMediaIterator.MIN_CHUNK_SIZE, ChunkedMediaIterator.MAX_CHUNK_SIZE)
        val candidates = ArrayList<MediaRow>()
        val photoRows = rows.filter { !it.isVideo }
        for (slice in photoRows.chunked(safeChunk)) {
            currentCoroutineContext().ensureActive()
            val alreadyIndexed = db.ocr().existingIdsChunked(slice.map { it.id })
            for (row in slice) {
                if (row.id !in alreadyIndexed) {
                    candidates += row
                }
            }
        }
        if (candidates.isEmpty()) return@withContext 0
        runCatching { MlKitContext.initializeIfNeeded(context.applicationContext) }
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val total = candidates.size
        var doneCount = 0
        val result = try {
            batch(candidates, idSelector = { it.id }) { row ->
                val bmp = when (val decoded = safeDecode { decodeBounded(row.uri, 1024) }) {
                    is FarResult.Ok -> decoded.value
                    is FarResult.Err -> throw IllegalStateException(decoded.error.code)
                }
                val indexed = try {
                    val textRes = safeMl(timeoutMs = 15_000L) {
                        val image = InputImage.fromBitmap(bmp, 0)
                        suspendCancellableCoroutine { cont ->
                            recognizer.process(image)
                                .addOnSuccessListener { res -> if (cont.isActive) cont.resume(res.text.trim()) }
                                .addOnFailureListener { err -> if (cont.isActive) cont.resumeWithException(err) }
                        }
                    }
                    val text = when (textRes) {
                        is FarResult.Ok -> textRes.value
                        is FarResult.Err -> throw IllegalStateException(textRes.error.code)
                    }
                    db.ocr().upsert(OcrIndexEntity(row.id, row.uri.toString(), text, System.currentTimeMillis()))
                    text.isNotBlank()
                } finally {
                    bmp.recycle()
                }
                doneCount++
                onProgress(doneCount, total)
                indexed
            }
        } finally {
            runCatching { recognizer.close() }
        }
        if (result.failures.isNotEmpty()) {
            doneCount = total
            onProgress(doneCount, total)
            LocalDiagnostics.recordBreadcrumb(context, "ocr", "index_batch_partial", "${result.failures.size}_failed")
        }
        result.successes.count { it.second }
    }

    private fun decodeBounded(uri: Uri, maxEdge: Int): Bitmap {
        val src = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            val longEdge = max(info.size.width, info.size.height)
            if (longEdge > maxEdge) {
                val f = maxEdge.toFloat() / longEdge
                decoder.setTargetSize((info.size.width * f).toInt().coerceAtLeast(1), (info.size.height * f).toInt().coerceAtLeast(1))
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
        }
    }
}
