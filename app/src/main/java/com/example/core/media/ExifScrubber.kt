package com.example.core.media

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.ExifInterface
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.core.common.FarResult
import com.example.core.common.farCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

data class QuickExifInfo(
    val camera: String?,
    val aperture: String?,
    val exposure: String?,
    val iso: String?,
    val focalLength: String?,
    val hasGps: Boolean,
    val latitude: Double? = null,
    val longitude: Double? = null,
) {
    fun formattedCoordinates(): String? {
        val lat = latitude ?: return null
        val lon = longitude ?: return null
        if (!lat.isFinite() || !lon.isFinite()) return null
        val latHem = if (lat >= 0.0) "N" else "S"
        val lonHem = if (lon >= 0.0) "E" else "W"
        return String.format(
            java.util.Locale.US,
            "%.4f° %s, %.4f° %s",
            kotlin.math.abs(lat),
            latHem,
            kotlin.math.abs(lon),
            lonHem,
        )
    }

    fun summaryLine(): String? {
        val parts = buildList {
            aperture?.let { add(it) }
            exposure?.let { add(it) }
            iso?.let { add(it) }
            focalLength?.let { add(it) }
            if (hasGps) add("GPS")
        }
        return if (parts.isEmpty()) camera else parts.joinToString(" · ")
    }
}

data class ShareMetadataDiff(
    val imageCount: Int,
    val gpsCount: Int,
    val cameraCount: Int,
    val dateCount: Int,
) {
    val hasAnySensitiveTags: Boolean
        get() = gpsCount > 0 || cameraCount > 0 || dateCount > 0
}

object ExifScrubber {
    private val exifCache = android.util.LruCache<String, QuickExifInfo>(64)

    suspend fun inspectShareDiff(resolver: ContentResolver, uris: List<Uri>): ShareMetadataDiff = withContext(Dispatchers.IO) {
        var imageCount = 0
        var gpsCount = 0
        var cameraCount = 0
        var dateCount = 0
        for (uri in uris.take(24)) {
            val mime = resolver.getType(uri).orEmpty()
            if (mime.isNotEmpty() && !mime.startsWith("image/")) continue
            runCatching {
                resolver.openInputStream(uri)?.use { stream ->
                    imageCount++
                    val exif = ExifInterface(stream)
                    val latLon = FloatArray(2)
                    @Suppress("DEPRECATION")
                    val hasGps = exif.getLatLong(latLon) ||
                        (exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE) != null &&
                            exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE) != null)
                    if (hasGps) gpsCount++
                    val make = exif.getAttribute(ExifInterface.TAG_MAKE)
                    val model = exif.getAttribute(ExifInterface.TAG_MODEL)
                    if (!make.isNullOrBlank() || !model.isNullOrBlank()) cameraCount++
                    val dateOrig = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    val dateMod = exif.getAttribute(ExifInterface.TAG_DATETIME)
                    if (!dateOrig.isNullOrBlank() || !dateMod.isNullOrBlank()) dateCount++
                }
            }
        }
        ShareMetadataDiff(
            imageCount = imageCount,
            gpsCount = gpsCount,
            cameraCount = cameraCount,
            dateCount = dateCount,
        )
    }

    fun clearCache() {
        synchronized(exifCache) { exifCache.evictAll() }
    }

    fun cacheSize(): Int = synchronized(exifCache) { exifCache.size() }

    suspend fun readQuickExif(resolver: ContentResolver, uri: Uri): QuickExifInfo? = withContext(Dispatchers.IO) {
        val cacheKey = uri.toString()
        synchronized(exifCache) { exifCache.get(cacheKey) }?.let { return@withContext it }
        runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim().orEmpty()
                val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim().orEmpty()
                val camera = when {
                    model.isEmpty() -> make.ifEmpty { null }
                    model.startsWith(make, ignoreCase = true) -> model
                    make.isNotEmpty() -> "$make $model"
                    else -> model
                }
                val aperture = exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0)
                    .takeIf { it > 0.0 }
                    ?.let { "f/${String.format(java.util.Locale.US, "%.1f", it)}" }
                val expRaw = exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0)
                val exposure = when {
                    expRaw <= 0.0 -> null
                    expRaw >= 1.0 -> "${String.format(java.util.Locale.US, "%.1f", expRaw)}s"
                    else -> "1/${(1.0 / expRaw).toInt().coerceAtLeast(1)}s"
                }
                val isoVal = exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS)
                    ?: exif.getAttribute("PhotographicSensitivity")
                val iso = isoVal?.takeIf { it.isNotBlank() }?.let { "ISO $it" }
                val focal = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM)
                    ?.toIntOrNull()
                    ?.takeIf { it > 0 }
                    ?.let { "${it}mm" }
                    ?: exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0)
                        .takeIf { it > 0.0 }
                        ?.let { "${it.toInt()}mm" }
                val latLon = FloatArray(2)
                @Suppress("DEPRECATION")
                val hasValidLatLon = exif.getLatLong(latLon)
                val hasGps = hasValidLatLon ||
                    (exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE) != null &&
                        exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE) != null)
                QuickExifInfo(
                    camera = camera,
                    aperture = aperture,
                    exposure = exposure,
                    iso = iso,
                    focalLength = focal,
                    hasGps = hasGps,
                    latitude = if (hasValidLatLon) latLon[0].toDouble() else null,
                    longitude = if (hasValidLatLon) latLon[1].toDouble() else null,
                ).also { info ->
                    synchronized(exifCache) { exifCache.put(cacheKey, info) }
                }
            }
        }.getOrNull()
    }

    private const val SHARE_CACHE_MAX_AGE_MS = 10L * 60L * 1000L

    internal fun pruneStaleShareFiles(
        dir: File,
        nowMs: Long = System.currentTimeMillis(),
        maxAgeMs: Long = SHARE_CACHE_MAX_AGE_MS,
    ) {
        val cutoff = nowMs - maxAgeMs.coerceAtLeast(0L)
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
    }

    /**
     * Re-encodes image(s) without GPS, camera, timestamp, or embedded EXIF thumbnails for clean sharing.
     * Videos or unreadable items fall back to their original URI.
     */
    suspend fun createStrippedShareCopies(ctx: Context, uris: List<Uri>): List<Uri> = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "stripped_shares").apply {
            if (exists()) pruneStaleShareFiles(this) else mkdirs()
        }
        val authority = "${ctx.packageName}.fileprovider"
        uris.mapIndexed { idx, uri ->
            val mime = ctx.contentResolver.getType(uri).orEmpty()
            if (!mime.startsWith("image/")) {
                uri
            } else {
                runCatching {
                    val bmp = decodeForCleanExport(ctx.contentResolver, uri, 4096)
                    val outFile = File(dir, "clean_${System.currentTimeMillis()}_$idx.jpg")
                    try {
                        FileOutputStream(outFile).use { fos ->
                            if (!bmp.compress(Bitmap.CompressFormat.JPEG, 95, fos)) {
                                throw java.io.IOException("compress failed")
                            }
                        }
                    } finally {
                        bmp.recycle()
                    }
                    FileProvider.getUriForFile(ctx, authority, outFile)
                }.getOrElse { uri }
            }
        }
    }

    /** Saves an EXIF/GPS-free JPEG copy of [sourceUri] into Pictures/Far Gallery. */
    suspend fun saveCleanCopyToGallery(ctx: Context, sourceUri: Uri, baseName: String? = null): FarResult<Uri> =
        withContext(Dispatchers.IO) {
            farCatching {
                val bmp = decodeForCleanExport(ctx.contentResolver, sourceUri, 4096)
                try {
                    val cleanName = (baseName?.substringBeforeLast('.')?.take(36)?.ifBlank { null } ?: "CLEAN_${System.currentTimeMillis()}") + "_clean.jpg"
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, cleanName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Far Gallery")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val r = ctx.contentResolver
                    val out = r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: throw java.io.IOException("insert failed")
                    try {
                        val os = r.openOutputStream(out) ?: throw java.io.IOException("openOutputStream returned null")
                        os.use { stream ->
                            if (!bmp.compress(Bitmap.CompressFormat.JPEG, 95, stream)) {
                                throw java.io.IOException("encode failed")
                            }
                        }
                        r.update(out, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
                    } catch (e: Exception) {
                        r.delete(out, null, null)
                        throw e
                    }
                    out
                } finally {
                    bmp.recycle()
                }
            }
        }

    private fun decodeForCleanExport(resolver: ContentResolver, uri: Uri, maxEdge: Int): Bitmap {
        val src = ImageDecoder.createSource(resolver, uri)
        return ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            val longEdge = max(info.size.width, info.size.height)
            if (longEdge > maxEdge) {
                val f = maxEdge.toFloat() / longEdge
                decoder.setTargetSize(
                    (info.size.width * f).toInt().coerceAtLeast(1),
                    (info.size.height * f).toInt().coerceAtLeast(1),
                )
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
        }
    }
}
