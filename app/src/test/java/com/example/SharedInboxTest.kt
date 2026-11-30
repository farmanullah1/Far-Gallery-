package com.example

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.core.common.FarError
import com.example.core.common.FarResult
import com.example.core.common.IncomingMediaResolver
import com.example.shared.local.MediaPage
import com.example.shared.local.MediaPageRequest
import com.example.shared.local.MediaSourceReader
import com.example.shared.local.readPageWrapped
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class SharedInboxTest {

    @Test
    fun incomingMediaResolver_peekMediaType_readsMinimalHeaderForValidJpeg() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val resolver = IncomingMediaResolver(app.contentResolver)
        val file = java.io.File(app.cacheDir, "peek_valid_header.jpg").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 16))
        }
        val item = resolver.peekMediaType(Uri.fromFile(file))
        assertTrue("peek should bridge a small valid JPEG via the shared inbox model", item != null)
        assertEquals("image/jpeg", item!!.sniffedMime)
        val peekedMime: String = requireNotNull(item.sniffedMime)
        assertTrue("peeked item should look like media", peekedMime.startsWith("image/") || peekedMime.startsWith("video/"))
        assertNull("peek does not populate displayName", item.displayName)
        assertNull("peek does not populate sizeBytes", item.sizeBytes)
    }

    @Test
    fun incomingMediaResolver_canRead_filtersTheSameSharedInboxPath() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val resolver = IncomingMediaResolver(app.contentResolver)

        val ok = java.io.File(app.cacheDir, "can_read_valid.jpg").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 16))
        }
        assertTrue("canRead should accept a small valid JPEG", resolver.canRead(Uri.fromFile(ok)))

        val empty = java.io.File(app.cacheDir, "can_read_empty.jpg").apply {
            writeBytes(byteArrayOf())
        }
        assertFalse("canRead should reject a zero-byte file", resolver.canRead(Uri.fromFile(empty)))

        val notMedia = java.io.File(app.cacheDir, "can_read_not_media.txt").apply {
            writeText("hello")
        }
        assertFalse("canRead should reject a plain-text file pretending to be media", resolver.canRead(Uri.fromFile(notMedia)))

        assertFalse("canRead should reject an unknown content URI", resolver.canRead(Uri.parse("content://no/such/provider/file")))
    }

    @Test
    fun incomingMediaResolver_rejectsZeroByteAndUnsupportedSchemesSafely() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val resolver = IncomingMediaResolver(app.contentResolver)

        val empty = java.io.File(app.cacheDir, "empty_upload.jpg").apply { writeBytes(byteArrayOf()) }
        val emptyRes = resolver.resolve(Intent(Intent.ACTION_VIEW).setData(Uri.fromFile(empty)))
        assertTrue(emptyRes.accepted.isEmpty())
        assertEquals(1, emptyRes.rejected.size)

        val badSchemeRes = resolver.resolve(Intent(Intent.ACTION_VIEW).setData(Uri.parse("javascript://alert(1)")))
        assertTrue(badSchemeRes.accepted.isEmpty())
        assertTrue(badSchemeRes.rejected.first().second is FarError.InvalidInput)
    }

    @Test
    fun readPageWrapped_mapsExceptionsAndForwardsOkPages() = runBlocking {
        val okReader = object : MediaSourceReader {
            override suspend fun readPage(request: MediaPageRequest) =
                FarResult.Ok(MediaPage(emptyList(), hasMore = false))
        }
        assertTrue(okReader.readPageWrapped(MediaPageRequest()) is FarResult.Ok)

        val permReader = object : MediaSourceReader {
            override suspend fun readPage(request: MediaPageRequest): FarResult<MediaPage> =
                throw SecurityException("revoked")
        }
        val permRes = permReader.readPageWrapped(MediaPageRequest())
        assertTrue(permRes is FarResult.Err && permRes.error is FarError.PermissionRevoked)

        val ioReader = object : MediaSourceReader {
            override suspend fun readPage(request: MediaPageRequest): FarResult<MediaPage> =
                throw IOException("disk read failed")
        }
        val ioRes = ioReader.readPageWrapped(MediaPageRequest())
        assertTrue(ioRes is FarResult.Err && ioRes.error is FarError.Io)
    }
}
