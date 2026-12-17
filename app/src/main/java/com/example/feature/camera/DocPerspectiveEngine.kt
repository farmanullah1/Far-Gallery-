package com.example.feature.camera

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.geometry.Offset
import com.example.R
import com.example.core.common.FarResult
import com.example.core.common.farCatching
import com.example.core.media.MediaScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class DocScanFilter(val labelRes: Int) {
    Original(R.string.doc_scan_filter_original),
    Enhanced(R.string.doc_scan_filter_enhanced),
    BlackAndWhite(R.string.doc_scan_filter_bw),
}

/** Normalized [0f..1f] quadrilateral corner coordinates in bitmap space. */
data class QuadCorners(
    val topLeft: Offset,
    val topRight: Offset,
    val bottomRight: Offset,
    val bottomLeft: Offset,
) {
    fun clamped(): QuadCorners = QuadCorners(
        topLeft = Offset(topLeft.x.coerceIn(0.02f, 0.98f), topLeft.y.coerceIn(0.02f, 0.98f)),
        topRight = Offset(topRight.x.coerceIn(0.02f, 0.98f), topRight.y.coerceIn(0.02f, 0.98f)),
        bottomRight = Offset(bottomRight.x.coerceIn(0.02f, 0.98f), bottomRight.y.coerceIn(0.02f, 0.98f)),
        bottomLeft = Offset(bottomLeft.x.coerceIn(0.02f, 0.98f), bottomLeft.y.coerceIn(0.02f, 0.98f)),
    )

    companion object {
        val DEFAULT = QuadCorners(
            topLeft = Offset(0.10f, 0.12f),
            topRight = Offset(0.90f, 0.12f),
            bottomRight = Offset(0.90f, 0.88f),
            bottomLeft = Offset(0.10f, 0.88f),
        )
    }
}

object DocPerspectiveEngine {
    /**
     * Lightweight offline heuristic estimating the inner document quad when strong border edges exist,
     * falling back safely to [QuadCorners.DEFAULT].
     */
    fun detectDefaultCorners(bitmap: Bitmap): QuadCorners {
        if (bitmap.width < 32 || bitmap.height < 32) return QuadCorners.DEFAULT
        val stepX = max(1, bitmap.width / 64)
        val stepY = max(1, bitmap.height / 64)
        val w = bitmap.width
        val h = bitmap.height

        fun lumaAt(x: Int, y: Int): Int {
            val px = bitmap.getPixel(x.coerceIn(0, w - 1), y.coerceIn(0, h - 1))
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            return (77 * r + 150 * g + 29 * b) shr 8
        }

        // Probe brightness gradient inward along 4 edge midlines to catch page borders on darker desks
        val borderSamples = listOf(
            lumaAt(4, 4),
            lumaAt(w - 5, 4),
            lumaAt(4, h - 5),
            lumaAt(w - 5, h - 5),
        )
        val centerLuma = lumaAt(w / 2, h / 2)
        val borderAvg = borderSamples.average()
        if (centerLuma - borderAvg < 24.0) return QuadCorners.DEFAULT

        val threshold = ((centerLuma + borderAvg) * 0.5).roundToInt()
        var topFrac = 0.08f
        for (y in 0 until h / 2 step stepY) {
            if (lumaAt(w / 2, y) >= threshold) {
                topFrac = (y.toFloat() / h).coerceIn(0.05f, 0.30f)
                break
            }
        }
        var bottomFrac = 0.92f
        for (y in (h - 1) downTo h / 2 step stepY) {
            if (lumaAt(w / 2, y) >= threshold) {
                bottomFrac = (y.toFloat() / h).coerceIn(0.70f, 0.95f)
                break
            }
        }
        var leftFrac = 0.08f
        for (x in 0 until w / 2 step stepX) {
            if (lumaAt(x, h / 2) >= threshold) {
                leftFrac = (x.toFloat() / w).coerceIn(0.05f, 0.30f)
                break
            }
        }
        var rightFrac = 0.92f
        for (x in (w - 1) downTo w / 2 step stepX) {
            if (lumaAt(x, h / 2) >= threshold) {
                rightFrac = (x.toFloat() / w).coerceIn(0.70f, 0.95f)
                break
            }
        }
        if (rightFrac - leftFrac < 0.35f || bottomFrac - topFrac < 0.35f) return QuadCorners.DEFAULT
        return QuadCorners(
            topLeft = Offset(leftFrac, topFrac),
            topRight = Offset(rightFrac, topFrac),
            bottomRight = Offset(rightFrac, bottomFrac),
            bottomLeft = Offset(leftFrac, bottomFrac),
        ).clamped()
    }

    /** Applies 4-point projective dewarp and [filter] into a new ARGB_8888 bitmap. */
    fun warpAndFilter(
        source: Bitmap,
        corners: QuadCorners,
        filter: DocScanFilter,
        maxOutEdge: Int = 2200,
    ): Bitmap {
        val c = corners.clamped()
        val sw = source.width.toFloat().coerceAtLeast(2f)
        val sh = source.height.toFloat().coerceAtLeast(2f)

        val tlx = c.topLeft.x * sw
        val tly = c.topLeft.y * sh
        val trx = c.topRight.x * sw
        val tryy = c.topRight.y * sh
        val brx = c.bottomRight.x * sw
        val bry = c.bottomRight.y * sh
        val blx = c.bottomLeft.x * sw
        val bly = c.bottomLeft.y * sh

        val widthTop = hypot((trx - tlx).toDouble(), (tryy - tly).toDouble())
        val widthBot = hypot((brx - blx).toDouble(), (bry - bly).toDouble())
        val heightLeft = hypot((blx - tlx).toDouble(), (bly - tly).toDouble())
        val heightRight = hypot((brx - trx).toDouble(), (bry - tryy).toDouble())

        var outW = max(widthTop, widthBot).roundToInt().coerceAtLeast(64)
        var outH = max(heightLeft, heightRight).roundToInt().coerceAtLeast(64)
        val longest = max(outW, outH)
        if (longest > maxOutEdge) {
            val scale = maxOutEdge.toFloat() / longest
            outW = (outW * scale).roundToInt().coerceAtLeast(64)
            outH = (outH * scale).roundToInt().coerceAtLeast(64)
        }

        val srcPts = floatArrayOf(tlx, tly, trx, tryy, brx, bry, blx, bly)
        val dstPts = floatArrayOf(
            0f, 0f,
            outW.toFloat(), 0f,
            outW.toFloat(), outH.toFloat(),
            0f, outH.toFloat(),
        )
        val matrix = Matrix()
        val ok = matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)

        val result = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        when (filter) {
            DocScanFilter.Original -> Unit
            DocScanFilter.Enhanced -> {
                val cm = ColorMatrix().apply {
                    setSaturation(1.12f)
                    val contrast = 1.24f
                    val shift = (-0.5f * contrast + 0.5f) * 255f + 10f
                    postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                contrast, 0f, 0f, 0f, shift,
                                0f, contrast, 0f, 0f, shift,
                                0f, 0f, contrast, 0f, shift,
                                0f, 0f, 0f, 1f, 0f,
                            )
                        )
                    )
                }
                paint.colorFilter = ColorMatrixColorFilter(cm)
            }
            DocScanFilter.BlackAndWhite -> {
                val gray = ColorMatrix().apply { setSaturation(0f) }
                val contrast = 1.65f
                val shift = (-0.5f * contrast + 0.5f) * 255f + 18f
                val boost = ColorMatrix(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, shift,
                        0f, contrast, 0f, 0f, shift,
                        0f, 0f, contrast, 0f, shift,
                        0f, 0f, 0f, 1f, 0f,
                    )
                )
                gray.postConcat(boost)
                paint.colorFilter = ColorMatrixColorFilter(gray)
            }
        }
        if (ok) {
            canvas.drawBitmap(source, matrix, paint)
        } else {
            val minX = min(min(tlx, blx), min(trx, brx)).coerceIn(0f, sw - 2f)
            val maxX = max(max(tlx, blx), max(trx, brx)).coerceIn(minX + 2f, sw)
            val minY = min(min(tly, tryy), min(bly, bry)).coerceIn(0f, sh - 2f)
            val maxY = max(max(tly, tryy), max(bly, bry)).coerceIn(minY + 2f, sh)
            val srcRect = android.graphics.Rect(minX.toInt(), minY.toInt(), maxX.toInt(), maxY.toInt())
            val dstRect = android.graphics.Rect(0, 0, outW, outH)
            canvas.drawBitmap(source, srcRect, dstRect, paint)
        }
        return result
    }

    fun decodeBounded(resolver: ContentResolver, uri: Uri, maxEdge: Int): Bitmap {
        val src = ImageDecoder.createSource(resolver, uri)
        return ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            val longest = max(info.size.width, info.size.height)
            if (longest > maxEdge) {
                val f = maxEdge.toFloat() / longest
                decoder.setTargetSize(
                    (info.size.width * f).roundToInt().coerceAtLeast(1),
                    (info.size.height * f).roundToInt().coerceAtLeast(1),
                )
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
        }
    }

    suspend fun processAndSaveScan(
        ctx: Context,
        sourceUri: Uri,
        corners: QuadCorners,
        filter: DocScanFilter,
    ): FarResult<Uri> = withContext(Dispatchers.IO) {
        farCatching {
            val src = decodeBounded(ctx.contentResolver, sourceUri, 3200)
            val warped = try {
                warpAndFilter(src, corners, filter, maxOutEdge = 2400)
            } finally {
                src.recycle()
            }
            try {
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "SCAN_CROP_$stamp.jpg")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Far Gallery")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val r = ctx.contentResolver
                val out = r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("MediaStore insert returned null")
                try {
                    val os = r.openOutputStream(out) ?: throw IOException("openOutputStream returned null")
                    os.use { stream ->
                        if (!warped.compress(Bitmap.CompressFormat.JPEG, 94, stream)) {
                            throw IOException("JPEG compress failed")
                        }
                    }
                    r.update(out, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
                    MediaScanner.notifyMediaChanged()
                    out
                } catch (e: Exception) {
                    r.delete(out, null, null)
                    throw e
                }
            } finally {
                warped.recycle()
            }
        }
    }
}
