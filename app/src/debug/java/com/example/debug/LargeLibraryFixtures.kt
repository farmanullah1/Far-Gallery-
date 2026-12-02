package com.example.debug

import android.net.Uri
import android.provider.MediaStore
import com.example.core.database.AssetAvailability
import com.example.core.database.FarDatabase
import com.example.core.database.MediaAssetEntity
import com.example.core.media.MediaDataSource
import com.example.core.media.MediaFilter
import com.example.core.media.MediaKind
import com.example.core.media.MediaLibraryStats
import com.example.core.media.MediaOrientation
import com.example.core.media.MediaRow
import com.example.core.media.SortKey
import kotlinx.coroutines.delay
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.min
import kotlin.random.Random

/**
 * Deterministic synthetic scale & hostile-input fixture generator (available in debug builds and tests only).
 * Supports 100,000 photos + 5,000 videos, 50,000-entry file trees, corrupt media/EXIF, 20000x20000 PNG headers,
 * 100k-entry ZIPs, zip-slip archives, 1 GB sparse files, and emoji/RTL/very long filenames.
 */
object LargeLibraryFixtures {

    data class HostileCorpusResult(
        val rootDir: File,
        val zeroByteFile: File,
        val truncatedJpeg: File,
        val giantPng20k: File,
        val malformedExifJpeg: File,
        val zip100kEntries: File,
        val zipSlipArchive: File,
        val sparse1GbFile: File,
        val extremeNamedFiles: List<File>,
        val sampleJpeg: File,
        val samplePng: File,
        val sampleMp4: File,
    )

    data class FileTreeSummary(
        val rootDir: File,
        val directoriesCreated: Int,
        val filesCreated: Int,
    )

    private val FOLDERS = arrayOf(
        "DCIM/Camera/",
        "Pictures/Screenshots/",
        "Pictures/Travel/",
        "Download/",
        "Movies/Far Gallery/",
    )

    private val PREFIXES = arrayOf("IMG", "TRIP", "DOC", "SNAP", "NOTE")

    class FakeMediaDataSource(
        val seed: Long = 42L,
        val photoCount: Int = 100_000,
        val videoCount: Int = 5_000,
        val baseTimeMs: Long = 1_700_000_000_000L,
    ) : MediaDataSource {
        val totalCount: Int = photoCount + videoCount

        // Compact primitive backing arrays keep 105,000 items under ~3 MB RAM.
        private val sizeBytes = LongArray(totalCount)
        private val takenMs = LongArray(totalCount)
        private val durationMs = LongArray(totalCount)
        private val width = IntArray(totalCount)
        private val height = IntArray(totalCount)
        private val folderIdx = ByteArray(totalCount)
        private val prefixIdx = ByteArray(totalCount)
        private val isVideoFlag = BooleanArray(totalCount)

        init {
            val rng = Random(seed)
            for (i in 0 until totalCount) {
                val isVid = i >= photoCount
                isVideoFlag[i] = isVid
                // Monotonically descending base + tiny deterministic jitter bounded to preserve strict order
                takenMs[i] = baseTimeMs - (i.toLong() * 1_000L)
                sizeBytes[i] = if (isVid) {
                    (2_000_000L + rng.nextInt(48_000_000))
                } else {
                    (120_000L + rng.nextInt(8_000_000))
                }
                durationMs[i] = if (isVid) (3_000L + rng.nextInt(180_000)) else 0L
                val dimChoice = rng.nextInt(3)
                width[i] = when (dimChoice) {
                    0 -> 4032
                    1 -> 1920
                    else -> 1280
                }
                height[i] = when (dimChoice) {
                    0 -> 3024
                    1 -> 1080
                    else -> 720
                }
                folderIdx[i] = if (isVid && i % 2 == 0) 4 else rng.nextInt(4).toByte()
                prefixIdx[i] = rng.nextInt(PREFIXES.size).toByte()
            }
        }

        private fun itemName(index: Int): String {
            val id = index + 1L
            return if (isVideoFlag[index]) {
                "VID_${seed}_${id}.mp4"
            } else {
                "${PREFIXES[prefixIdx[index].toInt()]}_${seed}_${id}.jpg"
            }
        }

        private fun materialize(index: Int): MediaRow {
            val id = index + 1L
            val isVid = isVideoFlag[index]
            val collection = if (isVid) {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            return MediaRow(
                id = id,
                uri = Uri.withAppendedPath(collection, id.toString()),
                name = itemName(index),
                mime = if (isVid) "video/mp4" else "image/jpeg",
                isVideo = isVid,
                sizeBytes = sizeBytes[index],
                takenMs = takenMs[index],
                durationMs = durationMs[index],
                width = width[index],
                height = height[index],
                relativePath = FOLDERS[folderIdx[index].toInt()],
            )
        }

        private fun matches(index: Int, filter: MediaFilter): Boolean {
            if (filter.forceEmpty) return false
            val isVid = isVideoFlag[index]
            when (filter.kind) {
                MediaKind.Photos -> if (isVid) return false
                MediaKind.Videos -> if (!isVid) return false
                MediaKind.All -> Unit
            }
            val path = FOLDERS[folderIdx[index].toInt()]
            filter.onlyIds?.let { ids ->
                if ((index + 1L) !in ids) return false
            }
            filter.minSizeBytes?.let { minB ->
                if (sizeBytes[index] < minB) return false
            }
            filter.minDateMs?.let { minD ->
                if (takenMs[index] < minD) return false
            }
            filter.maxDateMs?.let { maxD ->
                if (takenMs[index] > maxD) return false
            }
            filter.pathContains?.let { needle ->
                val extra = filter.pathOrIds.orEmpty()
                val pathMatch = path.contains(needle, ignoreCase = true)
                val idMatch = (index + 1L) in extra
                if (!pathMatch && !idMatch) return false
            }
            if (filter.excludedPaths.isNotEmpty()) {
                for (ex in filter.excludedPaths) {
                    if (path.startsWith(ex)) return false
                }
            }
            filter.nameQuery?.takeIf { it.isNotBlank() }?.let { q ->
                if (!itemName(index).contains(q.trim(), ignoreCase = true)) return false
            }
            filter.orientation?.let { ori ->
                val w = width[index]
                val h = height[index]
                if (w <= 0 || h <= 0) return false
                when (ori) {
                    MediaOrientation.Portrait -> if (h <= w) return false
                    MediaOrientation.Landscape -> if (w <= h) return false
                    MediaOrientation.Square -> if (w != h) return false
                }
            }
            return true
        }

        private fun isSimpleFilter(filter: MediaFilter): Boolean =
            !filter.forceEmpty &&
                filter.kind == MediaKind.All &&
                filter.nameQuery.isNullOrBlank() &&
                filter.pathContains == null &&
                filter.excludedPaths.isEmpty() &&
                filter.minSizeBytes == null &&
                filter.minDateMs == null &&
                filter.maxDateMs == null &&
                filter.onlyIds == null &&
                filter.orientation == null

        override suspend fun query(
            filter: MediaFilter,
            sort: SortKey,
            descending: Boolean,
            offset: Int,
            limit: Int,
        ): List<MediaRow> {
            if (filter.forceEmpty || limit <= 0 || offset < 0) return emptyList()

            // O(1) slice fast-path for default timeline sort (100k+ grid cold open & Paging 3 scroll)
            if (isSimpleFilter(filter) && (sort == SortKey.Taken || sort == SortKey.Added || sort == SortKey.Modified)) {
                if (offset >= totalCount) return emptyList()
                val count = min(limit, totalCount - offset)
                val out = ArrayList<MediaRow>(count)
                for (pos in 0 until count) {
                    val idx = if (descending) offset + pos else (totalCount - 1 - (offset + pos))
                    out += materialize(idx)
                }
                return out
            }

            val matching = ArrayList<Int>(min(totalCount, 4096))
            for (i in 0 until totalCount) {
                if (matches(i, filter)) matching += i
            }
            if (matching.isEmpty() || offset >= matching.size) return emptyList()

            val ordered: List<Int> = when (sort) {
                SortKey.Taken, SortKey.Added, SortKey.Modified -> if (descending) matching else matching.asReversed()
                SortKey.Size -> matching.sortedWith(
                    if (descending) compareByDescending<Int> { sizeBytes[it] }.thenBy { it }
                    else compareBy<Int> { sizeBytes[it] }.thenBy { it }
                )
                SortKey.Name -> matching.sortedWith(
                    if (descending) compareByDescending<Int> { itemName(it) }
                    else compareBy<Int> { itemName(it) }
                )
            }
            val end = min(offset + limit, ordered.size)
            val out = ArrayList<MediaRow>(end - offset)
            for (pos in offset until end) {
                out += materialize(ordered[pos])
            }
            return out
        }

        override suspend fun computeStats(filter: MediaFilter, chunkSize: Int): MediaLibraryStats {
            if (filter.forceEmpty) return MediaLibraryStats(0, 0, 0L)
            var photos = 0
            var videos = 0
            var totalBytes = 0L
            for (i in 0 until totalCount) {
                if (!matches(i, filter)) continue
                if (isVideoFlag[i]) videos++ else photos++
                totalBytes += sizeBytes[i]
            }
            return MediaLibraryStats(photos, videos, totalBytes)
        }

        override suspend fun exists(uri: Uri): Boolean {
            val id = uri.lastPathSegment?.toLongOrNull() ?: return false
            return id in 1L..totalCount.toLong()
        }

        override fun mediaStoreVersion(): Long = seed xor totalCount.toLong()

        suspend fun seedIntoRoom(
            db: FarDatabase,
            batchSize: Int = 1000,
            maxItems: Int = totalCount,
            onProgress: ((done: Int, total: Int) -> Unit)? = null,
        ): Int {
            val target = maxItems.coerceIn(0, totalCount)
            val dao = db.mediaAssets()
            val now = System.currentTimeMillis()
            val step = batchSize.coerceIn(500, 2000)
            var inserted = 0
            for (start in 0 until target step step) {
                val end = min(start + step, target)
                val chunk = ArrayList<MediaAssetEntity>(end - start)
                for (i in start until end) {
                    val row = materialize(i)
                    chunk += MediaAssetEntity(
                        mediaStoreId = row.id,
                        contentUri = row.uri.toString(),
                        displayName = row.name,
                        relativePath = row.relativePath.orEmpty(),
                        mimeType = row.mime,
                        sizeBytes = row.sizeBytes,
                        width = row.width,
                        height = row.height,
                        durationMs = row.durationMs,
                        capturedByFar = false,
                        isTrashed = false,
                        dateTakenMs = row.takenMs,
                        dateModifiedSec = row.takenMs / 1000L,
                        lastSeenAt = now,
                        availability = AssetAvailability.PRESENT,
                    )
                }
                dao.upsertAll(chunk)
                inserted += chunk.size
                onProgress?.invoke(inserted, target)
            }
            return inserted
        }
    }

    enum class FaultMode {
        NONE,
        NULL_CURSOR,
        SECURITY_EXCEPTION,
        HANG,
        VANISH_MID_READ,
    }

    /**
     * Unreliable provider fake for testing null cursors, permission revocation, hangs, and mid-read deletions.
     */
    class UnreliableMediaDataSource(
        private val delegate: MediaDataSource,
        @Volatile var faultMode: FaultMode = FaultMode.NONE,
        @Volatile var failAfterItems: Int = 500,
        @Volatile var hangDelayMs: Long = 25_000L,
    ) : MediaDataSource {
        override suspend fun query(
            filter: MediaFilter,
            sort: SortKey,
            descending: Boolean,
            offset: Int,
            limit: Int,
        ): List<MediaRow> {
            return when (faultMode) {
                FaultMode.NONE -> delegate.query(filter, sort, descending, offset, limit)
                FaultMode.NULL_CURSOR -> throw IllegalStateException("ContentResolver returned null cursor")
                FaultMode.SECURITY_EXCEPTION -> throw SecurityException("MediaStore permission revoked")
                FaultMode.HANG -> {
                    delay(hangDelayMs)
                    emptyList()
                }
                FaultMode.VANISH_MID_READ -> {
                    if (offset >= failAfterItems) {
                        throw FileNotFoundException("Provider item vanished mid-read at offset=$offset")
                    }
                    val allowed = (failAfterItems - offset).coerceAtMost(limit)
                    delegate.query(filter, sort, descending, offset, allowed)
                }
            }
        }

        override suspend fun computeStats(filter: MediaFilter, chunkSize: Int): MediaLibraryStats {
            return when (faultMode) {
                FaultMode.NONE -> delegate.computeStats(filter, chunkSize)
                FaultMode.NULL_CURSOR -> throw IllegalStateException("ContentResolver returned null cursor")
                FaultMode.SECURITY_EXCEPTION -> throw SecurityException("MediaStore permission revoked")
                FaultMode.HANG -> {
                    delay(hangDelayMs)
                    MediaLibraryStats(0, 0, 0L)
                }
                FaultMode.VANISH_MID_READ -> throw FileNotFoundException("Provider vanished during stats computation")
            }
        }

        override suspend fun exists(uri: Uri): Boolean =
            when (faultMode) {
                FaultMode.NONE -> delegate.exists(uri)
                FaultMode.NULL_CURSOR -> false
                FaultMode.SECURITY_EXCEPTION -> throw SecurityException("MediaStore permission revoked")
                FaultMode.HANG -> {
                    delay(hangDelayMs)
                    false
                }
                FaultMode.VANISH_MID_READ -> false
            }
    }

    /**
     * Deterministically generates a multi-level directory tree with [entryCount] files (default 50,000).
     */
    fun generateFileTree(rootDir: File, entryCount: Int = 50_000, seed: Long = 42L): FileTreeSummary {
        rootDir.mkdirs()
        val buckets = 100
        val dirs = Array(buckets) { idx ->
            File(rootDir, "dir_${seed}_${idx.toString().padStart(3, '0')}").apply { mkdirs() }
        }
        val payload = ByteArray(16) { (seed + it).toByte() }
        for (i in 0 until entryCount) {
            val folder = dirs[i % buckets]
            val f = File(folder, "entry_${i.toString().padStart(6, '0')}.dat")
            if (!f.exists()) {
                FileOutputStream(f).use { it.write(payload) }
            }
        }
        return FileTreeSummary(rootDir = rootDir, directoriesCreated = buckets, filesCreated = entryCount)
    }

    /**
     * Generates all hostile, corrupt, and extreme media/archive/filename fixtures deterministically.
     */
    fun generateHostileCorpus(dir: File, seed: Long = 42L): HostileCorpusResult {
        dir.mkdirs()

        // 1. Small real JPEG, PNG, MP4 samples
        val sampleJpeg = File(dir, "sample_${seed}.jpg").apply { writeBytes(minimalValidJpegBytes()) }
        val samplePng = File(dir, "sample_${seed}.png").apply { writeBytes(minimalPngBytes(4, 4)) }
        val sampleMp4 = File(dir, "sample_${seed}.mp4").apply { writeBytes(minimalMp4Bytes()) }

        // 2. Zero-byte file
        val zeroByte = File(dir, "zero_byte.jpg").apply { writeBytes(ByteArray(0)) }

        // 3. Truncated JPEG (valid SOI + partial APP0 header, cut mid-stream)
        val truncatedJpeg = File(dir, "truncated.jpg").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10, 0x4A, 0x46, 0x49, 0x46))
        }

        // 4. 20000x20000 PNG header (valid IHDR bounds, minimal payload)
        val giantPng20k = File(dir, "giant_20000x20000.png").apply {
            writeBytes(minimalPngBytes(20_000, 20_000))
        }

        // 5. Malformed EXIF JPEG (SOI + truncated/invalid APP1 EXIF + EOI)
        val malformedExifJpeg = File(dir, "malformed_exif.jpg").apply {
            val out = ByteArrayOutputStream()
            out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte())) // SOI
            out.write(byteArrayOf(0xFF.toByte(), 0xE1.toByte(), 0x00, 0x16)) // APP1 length=22
            out.write("Exif\u0000\u0000BAD_TIFF_HDR_9999".toByteArray(Charsets.US_ASCII))
            out.write(byteArrayOf(0xFF.toByte(), 0xD9.toByte())) // EOI
            writeBytes(out.toByteArray())
        }

        // 6. ZIP with 100,000 entries (STORED empty entries -> deterministic & fast)
        val zip100k = File(dir, "entries_100k.zip")
        ZipOutputStream(FileOutputStream(zip100k).buffered(64 * 1024)).use { zos ->
            zos.setLevel(0)
            for (i in 0 until 100_000) {
                val entry = ZipEntry("d${i / 1000}/f_$i.txt").apply {
                    method = ZipEntry.STORED
                    size = 0L
                    compressedSize = 0L
                    crc = 0L
                }
                zos.putNextEntry(entry)
                zos.closeEntry()
            }
        }

        // 7. Zip-slip archive containing traversal paths
        val zipSlip = File(dir, "zip_slip.zip")
        ZipOutputStream(FileOutputStream(zipSlip)).use { zos ->
            zos.putNextEntry(ZipEntry("../../evil_escape.txt"))
            zos.write("malicious".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("..\\win_escape.txt"))
            zos.write("malicious".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("safe/ok.txt"))
            zos.write("safe".toByteArray())
            zos.closeEntry()
        }

        // 8. 1 GB sparse file (apparent size = 1 GiB)
        val sparse1Gb = File(dir, "sparse_1gb.bin").apply {
            if (exists()) delete()
            RandomAccessFile(this, "rw").use { raf ->
                raf.setLength(1024L * 1024L * 1024L)
            }
        }

        // 9. Emoji, RTL, and very long filenames
        val longName = "far_long_".repeat(23) + "item.jpg" // 215 chars (< 255 byte Linux limit)
        val extremeNames = listOf(
            "📸🌅_vacation_🎉.jpg",
            "صورة_مستند_\u200F١٢٣.jpg",
            longName,
        ).map { name ->
            File(dir, name).apply { writeBytes(sampleJpeg.readBytes()) }
        }

        return HostileCorpusResult(
            rootDir = dir,
            zeroByteFile = zeroByte,
            truncatedJpeg = truncatedJpeg,
            giantPng20k = giantPng20k,
            malformedExifJpeg = malformedExifJpeg,
            zip100kEntries = zip100k,
            zipSlipArchive = zipSlip,
            sparse1GbFile = sparse1Gb,
            extremeNamedFiles = extremeNames,
            sampleJpeg = sampleJpeg,
            samplePng = samplePng,
            sampleMp4 = sampleMp4,
        )
    }

    private fun minimalPngBytes(width: Int, height: Int): ByteArray {
        val out = ByteArrayOutputStream()
        // PNG magic signature
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        fun writeChunk(type: String, data: ByteArray) {
            val typeBytes = type.toByteArray(Charsets.US_ASCII)
            out.write(ByteBuffer.allocate(4).putInt(data.size).array())
            out.write(typeBytes)
            out.write(data)
            val crc = CRC32().apply {
                update(typeBytes)
                update(data)
            }.value.toInt()
            out.write(ByteBuffer.allocate(4).putInt(crc).array())
        }
        val ihdr = ByteBuffer.allocate(13)
            .putInt(width)
            .putInt(height)
            .put(8.toByte()) // bit depth
            .put(2.toByte()) // RGB color type
            .put(0.toByte()) // compression
            .put(0.toByte()) // filter
            .put(0.toByte()) // interlace
            .array()
        writeChunk("IHDR", ihdr)
        writeChunk("IDAT", byteArrayOf(0x78, 0x9C.toByte(), 0x63, 0x00, 0x00, 0x00, 0x02, 0x00, 0x01))
        writeChunk("IEND", ByteArray(0))
        return out.toByteArray()
    }

    private fun minimalValidJpegBytes(): ByteArray = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), // SOI
        0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01, 0x01, 0x01, 0x00, 0x48, 0x00, 0x48, 0x00, 0x00, // APP0
        0xFF.toByte(), 0xDB.toByte(), 0x00, 0x43, 0x00, // DQT
        16, 11, 10, 16, 24, 40, 51, 61, 12, 12, 14, 19, 26, 58, 60, 55,
        14, 13, 16, 24, 40, 57, 69, 56, 14, 17, 22, 29, 51, 87, 80, 62,
        18, 22, 37, 56, 68, 109, 103, 77, 24, 35, 55, 64, 81, 104, 113, 92,
        49, 64, 78, 87, 103, 121, 120, 101, 72, 92, 95, 98, 112, 100, 103, 99,
        0xFF.toByte(), 0xC0.toByte(), 0x00, 0x0B, 0x08, 0x00, 0x01, 0x00, 0x01, 0x01, 0x01, 0x11, 0x00, // SOF0 1x1
        0xFF.toByte(), 0xC4.toByte(), 0x00, 0x1F, 0x00, 0, 1, 5, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11,
        0xFF.toByte(), 0xDA.toByte(), 0x00, 0x08, 0x01, 0x01, 0x00, 0x00, 0x3F, 0x00, 0xD2.toByte(), 0xCF.toByte(), 0x20,
        0xFF.toByte(), 0xD9.toByte(), // EOI
    )

    private fun minimalMp4Bytes(): ByteArray {
        val out = ByteArrayOutputStream()
        val ftyp = byteArrayOf(
            0x00, 0x00, 0x00, 0x14,
            0x66, 0x74, 0x79, 0x70, // ftyp
            0x69, 0x73, 0x6F, 0x6D, // isom
            0x00, 0x00, 0x02, 0x00,
            0x69, 0x73, 0x6F, 0x6D,
        )
        out.write(ftyp)
        out.write(byteArrayOf(0x00, 0x00, 0x00, 0x08, 0x6D, 0x64, 0x61, 0x74)) // empty mdat
        return out.toByteArray()
    }
}
