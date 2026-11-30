package com.example.core.common

import android.content.ComponentCallbacks2
import android.content.Context
import coil.Coil
import coil.ImageLoader
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.core.media.ExifScrubber
import com.example.core.media.HistogramEngine
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicInteger

object FarImageSampling {
    const val DEFAULT_MAX_BITMAP_BYTES = 16 * 1024 * 1024

    /**
     * Calculates a power-of-two `inSampleSize` so decoded bitmaps respect both target edge dimensions
     * and [maxBitmapBytes], preventing OOM on hostile headers such as 20000x20000 PNGs.
     */
    fun calculateInSampleSize(
        srcWidth: Int,
        srcHeight: Int,
        reqWidth: Int,
        reqHeight: Int,
        maxBitmapBytes: Int = DEFAULT_MAX_BITMAP_BYTES,
    ): Int {
        if (srcWidth <= 0 || srcHeight <= 0) return 1
        val targetW = reqWidth.coerceAtLeast(1)
        val targetH = reqHeight.coerceAtLeast(1)
        var inSampleSize = 1
        while (true) {
            val outW = (srcWidth / inSampleSize).coerceAtLeast(1)
            val outH = (srcHeight / inSampleSize).coerceAtLeast(1)
            val estimatedBytes = outW.toLong() * outH.toLong() * 4L
            if (outW <= targetW && outH <= targetH && estimatedBytes <= maxBitmapBytes.toLong()) {
                break
            }
            if (inSampleSize >= 1024) break
            inSampleSize *= 2
        }
        return inSampleSize
    }

    /**
     * Reads image dimensions safely from PNG IHDR header (24 bytes, zero pixel allocation) or
     * [BitmapFactory.Options.inJustDecodeBounds] for non-PNG images. Returns `null` on corrupt/empty inputs.
     */
    fun decodeBoundsSafe(file: File): Pair<Int, Int>? {
        if (!file.exists() || file.length() < 8L) return null
        val pngHeader = ByteArray(24)
        val read = runCatching {
            file.inputStream().use { input ->
                var total = 0
                while (total < pngHeader.size) {
                    val n = input.read(pngHeader, total, pngHeader.size - total)
                    if (n <= 0) break
                    total += n
                }
                total
            }
        }.getOrDefault(0)
        if (read == 24 &&
            pngHeader[0] == 0x89.toByte() &&
            pngHeader[1] == 0x50.toByte() &&
            pngHeader[2] == 0x4E.toByte() &&
            pngHeader[3] == 0x47.toByte() &&
            pngHeader[12] == 'I'.code.toByte() &&
            pngHeader[13] == 'H'.code.toByte() &&
            pngHeader[14] == 'D'.code.toByte() &&
            pngHeader[15] == 'R'.code.toByte()
        ) {
            val w = ((pngHeader[16].toInt() and 0xFF) shl 24) or
                ((pngHeader[17].toInt() and 0xFF) shl 16) or
                ((pngHeader[18].toInt() and 0xFF) shl 8) or
                (pngHeader[19].toInt() and 0xFF)
            val h = ((pngHeader[20].toInt() and 0xFF) shl 24) or
                ((pngHeader[21].toInt() and 0xFF) shl 16) or
                ((pngHeader[22].toInt() and 0xFF) shl 8) or
                (pngHeader[23].toInt() and 0xFF)
            if (w > 0 && h > 0) return w to h
        }
        val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { android.graphics.BitmapFactory.decodeFile(file.absolutePath, opts) }
        return if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
    }
}

object FarCacheManager {
    const val MEMORY_CACHE_HEAP_PERCENT = 0.15
    const val DEFAULT_DISK_CACHE_MB = 512
    val DISK_CACHE_OPTIONS_MB = listOf(256, 512, 1024)
    const val THUMB_CACHE_DIR = "thumb_cache"

    @Volatile
    var activeDiskCacheMb: Int = DEFAULT_DISK_CACHE_MB
        private set

    @Volatile
    private var imageLoaderRef: WeakReference<ImageLoader>? = null

    private val trimEvents = AtomicInteger(0)

    @Volatile
    var lastTrimLevel: Int = 0
        private set

    fun sanitizeDiskCacheMb(value: Int): Int =
        if (value in DISK_CACHE_OPTIONS_MB) value else DEFAULT_DISK_CACHE_MB

    fun buildImageLoader(ctx: Context, diskCacheMb: Int = activeDiskCacheMb): ImageLoader {
        val clampedMb = sanitizeDiskCacheMb(diskCacheMb)
        activeDiskCacheMb = clampedMb
        val appCtx = ctx.applicationContext
        val loader = ImageLoader.Builder(appCtx)
            .components { add(VideoFrameDecoder.Factory()) }
            .memoryCache { MemoryCache.Builder(appCtx).maxSizePercent(MEMORY_CACHE_HEAP_PERCENT).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(appCtx.cacheDir, THUMB_CACHE_DIR))
                    .maxSizeBytes(clampedMb.toLong() * 1024L * 1024L)
                    .build()
            }
            .crossfade(160)
            .build()
        imageLoaderRef = WeakReference(loader)
        return loader
    }

    fun applyDiskCacheSize(ctx: Context, diskCacheMb: Int) {
        val clampedMb = sanitizeDiskCacheMb(diskCacheMb)
        if (activeDiskCacheMb == clampedMb && imageLoaderRef?.get() != null) return
        val loader = buildImageLoader(ctx, clampedMb)
        runCatching { Coil.setImageLoader(loader) }
    }

    fun onTrimMemory(ctx: Context, level: Int) {
        lastTrimLevel = level
        trimEvents.incrementAndGet()
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            HistogramEngine.clearCache()
            ExifScrubber.clearCache()
            val loader = imageLoaderRef?.get() ?: runCatching { Coil.imageLoader(ctx) }.getOrNull()
            val memCache = loader?.memoryCache
            if (memCache != null) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
                    level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
                ) {
                    memCache.clear()
                } else {
                    memCache.trimMemory(level)
                }
            }
            LocalDiagnostics.recordBreadcrumb(ctx, "memory", "trim_memory", "level=$level")
        }
    }

    fun onLowMemory(ctx: Context) {
        onTrimMemory(ctx, ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun clearAll(ctx: Context) {
        HistogramEngine.clearCache()
        ExifScrubber.clearCache()
        val loader = imageLoaderRef?.get() ?: runCatching { Coil.imageLoader(ctx) }.getOrNull()
        runCatching { loader?.memoryCache?.clear() }
        runCatching { loader?.diskCache?.clear() }
        runCatching { File(ctx.cacheDir, THUMB_CACHE_DIR).deleteRecursively() }
    }

    fun trimEventCount(): Int = trimEvents.get()
}
