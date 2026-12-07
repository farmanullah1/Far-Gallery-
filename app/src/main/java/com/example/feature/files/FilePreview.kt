package com.example.feature.files

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.text.format.Formatter
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.common.FarResult
import com.example.core.common.farCatching
import com.example.core.common.openOutputStreamResilient
import com.example.core.storage.DocumentOps
import com.example.core.storage.ZipInspection
import com.example.ui.components.FarFilterPill
import com.example.ui.feedback.ErrorCard
import com.example.ui.feedback.ErrorInfo
import com.example.ui.theme.FarSpacing
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.MonoFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.util.Locale

data class IndexedTextLine(
    val number: Int,
    val content: String,
    val matched: Boolean,
)

data class HexDumpRow(
    val offsetHex: String,
    val hexBytes: String,
    val ascii: String,
)

internal fun detectBinarySignature(header: ByteArray): String {
    if (header.isEmpty()) return "Empty file"
    fun startsWithBytes(vararg vals: Int): Boolean {
        if (header.size < vals.size) return false
        for (i in vals.indices) {
            if ((header[i].toInt() and 0xFF) != vals[i]) return false
        }
        return true
    }
    return when {
        startsWithBytes(0x89, 0x50, 0x4E, 0x47) -> "PNG image"
        startsWithBytes(0xFF, 0xD8, 0xFF) -> "JPEG image"
        startsWithBytes(0x47, 0x49, 0x46, 0x38) -> "GIF image"
        startsWithBytes(0x25, 0x50, 0x44, 0x46) -> "PDF document"
        startsWithBytes(0x50, 0x4B, 0x03, 0x04) || startsWithBytes(0x50, 0x4B, 0x05, 0x06) -> "ZIP archive / APK"
        startsWithBytes(0x7F, 0x45, 0x4C, 0x46) -> "ELF binary"
        startsWithBytes(0x53, 0x51, 0x4C, 0x69, 0x74, 0x65) -> "SQLite database"
        startsWithBytes(0x4F, 0x67, 0x67, 0x53) -> "Ogg media"
        header.size >= 12 &&
            startsWithBytes(0x52, 0x49, 0x46, 0x46) &&
            header[8].toInt().toChar() == 'W' &&
            header[9].toInt().toChar() == 'E' -> "WebP image"
        header.size >= 8 &&
            header[4].toInt().toChar() == 'f' &&
            header[5].toInt().toChar() == 't' &&
            header[6].toInt().toChar() == 'y' &&
            header[7].toInt().toChar() == 'p' -> "MP4 / ISO media"
        else -> "Binary data"
    }
}

internal data class TextLoadResult(
    val text: String,
    val truncated: Boolean,
)

internal class HexPageResult(
    val bytes: ByteArray,
    val hasMore: Boolean,
)

private fun readAtMostBytes(stream: InputStream, limit: Int): ByteArray {
    if (limit <= 0) return ByteArray(0)
    val out = java.io.ByteArrayOutputStream(minOf(limit, 8192))
    val buf = ByteArray(8192)
    var remaining = limit
    while (remaining > 0) {
        val n = stream.read(buf, 0, minOf(buf.size, remaining))
        if (n < 0) break
        out.write(buf, 0, n)
        remaining -= n
    }
    return out.toByteArray()
}

internal fun readTextPreviewBounded(stream: InputStream, maxBytes: Int = 256 * 1024): TextLoadResult {
    val raw = readAtMostBytes(stream, maxBytes + 1)
    val truncated = raw.size > maxBytes
    val len = if (truncated) maxBytes else raw.size
    return TextLoadResult(
        text = String(raw, 0, len, Charsets.UTF_8),
        truncated = truncated,
    )
}

internal fun readBytePage(stream: InputStream, offsetBytes: Int, pageSize: Int = 4096): HexPageResult {
    var remainingToSkip = offsetBytes.coerceAtLeast(0).toLong()
    val scratch = ByteArray(4096)
    while (remainingToSkip > 0L) {
        val skipped = stream.skip(remainingToSkip)
        if (skipped > 0L) {
            remainingToSkip -= skipped
        } else {
            val read = stream.read(scratch, 0, minOf(scratch.size.toLong(), remainingToSkip).toInt())
            if (read <= 0) break
            remainingToSkip -= read
        }
    }
    val raw = readAtMostBytes(stream, pageSize + 1)
    val hasMore = raw.size > pageSize
    val slice = if (hasMore) raw.copyOf(pageSize) else raw
    return HexPageResult(bytes = slice, hasMore = hasMore)
}

internal fun formatHexDump(bytes: ByteArray, bytesPerRow: Int = 8, startOffset: Int = 0): List<HexDumpRow> {
    if (bytes.isEmpty() || bytesPerRow <= 0) return emptyList()
    val rows = ArrayList<HexDumpRow>((bytes.size + bytesPerRow - 1) / bytesPerRow)
    var offset = 0
    while (offset < bytes.size) {
        val end = minOf(offset + bytesPerRow, bytes.size)
        val hexBuilder = StringBuilder(bytesPerRow * 3)
        val asciiBuilder = StringBuilder(bytesPerRow)
        for (i in offset until offset + bytesPerRow) {
            if (i < end) {
                val b = bytes[i].toInt() and 0xFF
                hexBuilder.append(String.format(Locale.US, "%02X ", b))
                asciiBuilder.append(if (b in 0x20..0x7E) b.toChar() else '.')
            } else {
                hexBuilder.append("   ")
            }
        }
        rows.add(
            HexDumpRow(
                offsetHex = String.format(Locale.US, "%06X", startOffset + offset),
                hexBytes = hexBuilder.toString().trimEnd(),
                ascii = asciiBuilder.toString(),
            )
        )
        offset += bytesPerRow
    }
    return rows
}

internal fun filterTextLines(lines: List<String>, query: String): List<IndexedTextLine> {
    val q = query.trim()
    if (q.isEmpty()) {
        return lines.mapIndexed { idx, line -> IndexedTextLine(idx + 1, line, matched = false) }
    }
    return lines.mapIndexedNotNull { idx, line ->
        if (line.contains(q, ignoreCase = true)) {
            IndexedTextLine(idx + 1, line, matched = true)
        } else null
    }
}

private val TEXT_EXTENSIONS = setOf(
    "txt", "md", "markdown", "json", "xml", "csv", "tsv", "log",
    "kt", "kts", "java", "py", "js", "ts", "html", "css", "yaml", "yml", "ini", "toml", "sh", "sql",
    "gradle", "properties", "cpp", "c", "h", "hpp", "rs", "go", "swift", "rb", "php", "bat", "ps1",
    "env", "conf", "cfg", "diff", "patch", "svg",
)

private val TEXT_MIMES = setOf(
    "application/json",
    "application/xml",
    "application/javascript",
    "application/x-sh",
    "application/yaml",
    "application/toml",
)

internal fun isTextLikeFile(mime: String, name: String): Boolean {
    val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
    return mime.startsWith("text/") || mime in TEXT_MIMES || ext in TEXT_EXTENSIONS
}

/** In-app previews for files opened from the Files tab. Anything else uses a safe read-only hex inspector + "Open with". */
@Composable
fun FilePreview(
    uri: Uri,
    mime: String,
    modifier: Modifier = Modifier,
    name: String = "",
    onExtract: (() -> Unit)? = null,
) {
    val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
    val isZip = mime == "application/zip" ||
        mime == "application/x-zip-compressed" ||
        ext == "zip"
    val isText = isTextLikeFile(mime, name)
    when {
        mime == "application/pdf" || ext == "pdf" -> PdfPreview(uri, modifier)
        isZip -> ZipPreview(uri, onExtract, modifier)
        isText -> TextPreview(uri, modifier)
        else -> HexPreview(uri, modifier)
    }
}

@Composable
private fun ZipPreview(
    uri: Uri,
    onExtract: (() -> Unit)?,
    modifier: Modifier,
) {
    val ctx = LocalContext.current
    val semantic = LocalSemanticColors.current
    var inspection by remember(uri) { mutableStateOf<FarResult<ZipInspection>?>(null) }

    LaunchedEffect(uri) {
        inspection = withContext(Dispatchers.IO) {
            DocumentOps(ctx.contentResolver).inspectZip(uri)
        }
    }

    when (val res = inspection) {
        null -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        is FarResult.Err -> ErrorCard(
            ErrorInfo("Can't inspect archive", "This ZIP file may be damaged or unreadable.", true, res.error.code),
            modifier,
        )
        is FarResult.Ok -> {
            val z = res.value
            Column(modifier.fillMaxSize()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = FarSpacing.screenPadding, vertical = 10.dp)
                        .background(semantic.elevatedSurface, RoundedCornerShape(18.dp))
                        .border(0.75.dp, semantic.cardBorder, RoundedCornerShape(18.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Filled.FolderZip, null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.files_zip_preview_entries, z.entries.size),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                Formatter.formatFileSize(ctx, z.totalUncompressedBytes),
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (z.truncated) {
                        Text(
                            stringResource(R.string.files_zip_preview_truncated),
                            style = MaterialTheme.typography.labelMedium,
                            color = semantic.warning,
                            modifier = Modifier.testTag("zip_preview_truncated_notice"),
                        )
                    }
                    if (z.hasUnsafeEntries) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Filled.WarningAmber, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                            Text(
                                stringResource(R.string.files_zip_preview_unsafe),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    if (onExtract != null && !z.hasUnsafeEntries) {
                        Button(
                            onClick = onExtract,
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("zip_preview_extract_button"),
                        ) {
                            Text(stringResource(R.string.files_extract_zip))
                        }
                    }
                }
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = FarSpacing.screenPadding, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(z.entries) { entry ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                if (entry.isDir) Icons.Filled.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                                null,
                                Modifier.size(18.dp),
                                tint = if (!entry.safe) MaterialTheme.colorScheme.error
                                else if (entry.isDir) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                entry.path,
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (!entry.safe) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!entry.isDir) {
                                Text(
                                    Formatter.formatFileSize(ctx, entry.sizeBytes),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TextPreview(uri: Uri, modifier: Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalSemanticColors.current
    var loaded by remember(uri) { mutableStateOf<FarResult<TextLoadResult>?>(null) }
    var showFind by remember(uri) { mutableStateOf(false) }
    var findQuery by remember(uri) { mutableStateOf("") }
    var editing by remember(uri) { mutableStateOf(false) }
    var draftText by remember(uri) { mutableStateOf("") }
    var saveFeedback by remember(uri) { mutableStateOf<Pair<Boolean, String>?>(null) }

    LaunchedEffect(uri) {
        loaded = withContext(Dispatchers.IO) {
            farCatching {
                val stream = ctx.contentResolver.openInputStream(uri)
                    ?: throw FileNotFoundException("Preview stream unavailable")
                stream.use { readTextPreviewBounded(it) }
            }
        }
    }

    when (val t = loaded) {
        null -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        is FarResult.Err -> ErrorCard(ErrorInfo("Can't read this file", "The file couldn't be opened for preview.", true, t.error.code), modifier)
        is FarResult.Ok -> {
            val result = t.value
            val allLines = remember(result.text) { result.text.lines() }
            val visibleLines = remember(allLines, findQuery, showFind) {
                if (showFind) filterTextLines(allLines, findQuery) else filterTextLines(allLines, "")
            }
            Column(modifier.fillMaxSize()) {
                FlowRow(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = FarSpacing.screenPadding, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        if (showFind && findQuery.isNotBlank()) stringResource(R.string.files_preview_matches, visibleLines.size)
                        else stringResource(R.string.files_preview_matches, allLines.size),
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                    Row(
                        modifier = Modifier.align(Alignment.CenterVertically),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!editing) {
                            TextButton(
                                onClick = {
                                    showFind = !showFind
                                    if (!showFind) findQuery = ""
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("file_preview_find_button"),
                            ) {
                                Icon(Icons.Filled.Search, null, Modifier.size(16.dp))
                                Text(" " + stringResource(R.string.files_preview_find), maxLines = 1, softWrap = false)
                            }
                            TextButton(
                                onClick = {
                                    draftText = result.text
                                    saveFeedback = null
                                    editing = true
                                },
                                enabled = !result.truncated,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("file_preview_edit_button"),
                            ) {
                                Icon(Icons.Filled.Edit, null, Modifier.size(16.dp))
                                Text(" " + stringResource(R.string.files_preview_edit), maxLines = 1, softWrap = false)
                            }
                        } else {
                            TextButton(
                                onClick = { editing = false },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            ) {
                                Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
                            }
                            Button(
                                onClick = {
                                    scope.launch {
                                        val saved = withContext(Dispatchers.IO) {
                                            farCatching {
                                                val os = ctx.contentResolver.openOutputStreamResilient(uri)
                                                    ?: throw IOException("Write stream unavailable")
                                                os.use { it.write(draftText.toByteArray(Charsets.UTF_8)) }
                                            }
                                        }
                                        when (saved) {
                                            is FarResult.Ok -> {
                                                loaded = FarResult.Ok(TextLoadResult(draftText, truncated = false))
                                                editing = false
                                                saveFeedback = true to ctx.getString(R.string.files_preview_saved)
                                            }
                                            is FarResult.Err -> {
                                                saveFeedback = false to ctx.getString(R.string.files_preview_save_failed)
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("file_preview_save_button"),
                            ) {
                                Icon(Icons.Filled.Save, null, Modifier.size(16.dp))
                                Text(" " + stringResource(R.string.files_preview_save), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
                if (result.truncated) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = FarSpacing.screenPadding, vertical = 4.dp)
                            .background(semantic.warning.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("file_preview_truncated_banner"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Filled.WarningAmber, null, Modifier.size(16.dp), tint = semantic.warning)
                        Text(
                            stringResource(R.string.files_preview_truncated),
                            style = MaterialTheme.typography.labelMedium,
                            color = semantic.warning,
                        )
                    }
                }
                saveFeedback?.let { (ok, msg) ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (ok) semantic.success else MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = FarSpacing.screenPadding, vertical = 2.dp),
                    )
                }
                if (showFind && !editing) {
                    OutlinedTextField(
                        value = findQuery,
                        onValueChange = { findQuery = it },
                        placeholder = { Text(stringResource(R.string.files_preview_find_hint)) },
                        singleLine = true,
                        trailingIcon = if (findQuery.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = { findQuery = "" },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(Icons.Filled.Close, stringResource(R.string.files_clear_search))
                                }
                            }
                        } else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = FarSpacing.screenPadding, vertical = 4.dp)
                            .testTag("file_preview_find_input"),
                    )
                }
                if (editing) {
                    OutlinedTextField(
                        value = draftText,
                        onValueChange = { draftText = it },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFont),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = FarSpacing.screenPadding, vertical = 8.dp)
                            .testTag("file_preview_editor_input"),
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = FarSpacing.screenPadding, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) {
                        items(visibleLines, key = { it.number }) { line ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (line.matched) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                        else androidx.compose.ui.graphics.Color.Transparent,
                                        RoundedCornerShape(6.dp),
                                    )
                                    .padding(vertical = 2.dp, horizontal = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    line.number.toString(),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(38.dp),
                                )
                                Text(
                                    line.content,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFont),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HexPreview(uri: Uri, modifier: Modifier) {
    val ctx = LocalContext.current
    val semantic = LocalSemanticColors.current
    var offsetBytes by remember(uri) { mutableIntStateOf(0) }
    var pageState by remember(uri) { mutableStateOf<FarResult<HexPageResult>?>(null) }

    LaunchedEffect(uri, offsetBytes) {
        pageState = withContext(Dispatchers.IO) {
            farCatching {
                val stream = ctx.contentResolver.openInputStream(uri)
                    ?: throw FileNotFoundException("Binary preview stream unavailable")
                stream.use { readBytePage(it, offsetBytes, 4096) }
            }
        }
    }

    when (val res = pageState) {
        null -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        is FarResult.Err -> ErrorCard(
            ErrorInfo("No preview for this file", "Far Files can't open this file here. Use Open with to view it in another app.", true, res.error.code),
            modifier,
        )
        is FarResult.Ok -> {
            val page = res.value
            val bytes = page.bytes
            val sig = remember(bytes, offsetBytes) {
                if (offsetBytes == 0) detectBinarySignature(bytes) else null
            }
            val rows = remember(bytes, offsetBytes) { formatHexDump(bytes, 8, offsetBytes) }
            Column(modifier.fillMaxSize()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = FarSpacing.screenPadding, vertical = 10.dp)
                        .background(semantic.elevatedSurface, RoundedCornerShape(16.dp))
                        .border(0.75.dp, semantic.cardBorder, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        stringResource(R.string.files_preview_hex_header),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (sig != null) {
                        Text(
                            stringResource(R.string.files_preview_hex_signature, sig, bytes.size),
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("files_preview_hex_signature"),
                        )
                    }
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            stringResource(R.string.files_hex_offset_range, offsetBytes, bytes.size),
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.CenterVertically).testTag("files_hex_offset_label"),
                        )
                        Row(
                            modifier = Modifier.align(Alignment.CenterVertically),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            TextButton(
                                onClick = { offsetBytes = (offsetBytes - 4096).coerceAtLeast(0) },
                                enabled = offsetBytes > 0,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("files_hex_prev"),
                            ) {
                                Text(stringResource(R.string.files_hex_prev), maxLines = 1, softWrap = false)
                            }
                            TextButton(
                                onClick = { offsetBytes += 4096 },
                                enabled = page.hasMore,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("files_hex_next"),
                            ) {
                                Text(stringResource(R.string.files_hex_next), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = FarSpacing.screenPadding, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    items(rows, key = { it.offsetHex }) { row ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                row.offsetHex,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFont),
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                row.hexBytes,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFont),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                row.ascii,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFont),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun computeBoundedPdfBitmapSize(
    pageWidth: Int,
    pageHeight: Int,
    targetWidthPx: Int,
    maxEdgePx: Int = 4096,
): Pair<Int, Int> {
    val safePageW = pageWidth.coerceAtLeast(1)
    val safePageH = pageHeight.coerceAtLeast(1)
    val safeLimit = maxEdgePx.coerceAtLeast(1)
    var w = targetWidthPx.coerceIn(1, safeLimit)
    var h = ((w.toDouble() / safePageW.toDouble()) * safePageH.toDouble())
        .toInt()
        .coerceAtLeast(1)
    if (h > safeLimit) {
        val scale = safeLimit.toDouble() / h.toDouble()
        h = safeLimit
        w = (w.toDouble() * scale).toInt().coerceAtLeast(1)
    }
    return w to h
}

internal interface PdfBackend : AutoCloseable {
    val pageCount: Int
    fun renderPage(index: Int, widthPx: Int): Bitmap?
}

internal class PlatformPdfBackend(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
) : PdfBackend {
    override val pageCount: Int = renderer.pageCount

    override fun renderPage(index: Int, widthPx: Int): Bitmap? {
        renderer.openPage(index).use { p ->
            val (w, h) = computeBoundedPdfBitmapSize(p.width, p.height, widthPx)
            return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                bmp.eraseColor(Color.WHITE)
                p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
        }
    }

    override fun close() {
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }
}

internal class PdfDocumentSession(
    private val backend: PdfBackend,
) : AutoCloseable {
    constructor(pfd: ParcelFileDescriptor, renderer: PdfRenderer) : this(PlatformPdfBackend(pfd, renderer))

    val pageCount: Int = backend.pageCount
    private val lock = Any()

    @Volatile
    private var closed = false

    val isClosed: Boolean get() = closed

    fun renderPage(index: Int, widthPx: Int): Bitmap? {
        if (closed || index < 0 || index >= pageCount) return null
        return synchronized(lock) {
            if (closed) return@synchronized null
            runCatching { backend.renderPage(index, widthPx) }.getOrNull()
        }
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            runCatching { backend.close() }
        }
    }
}

@Composable
private fun PdfPreview(uri: Uri, modifier: Modifier) {
    val ctx = LocalContext.current
    var session by remember(uri) { mutableStateOf<PdfDocumentSession?>(null) }
    var loading by remember(uri) { mutableStateOf(true) }
    var failed by remember(uri) { mutableStateOf(false) }
    var zoomed2x by remember(uri) { mutableStateOf(false) }
    val pageCache = remember(uri) { LruCache<Int, Bitmap>(4) }

    LaunchedEffect(uri) {
        loading = true
        failed = false
        var opened: PdfDocumentSession? = null
        try {
            opened = withContext(Dispatchers.IO) {
                runCatching {
                    val pfd = ctx.contentResolver.openFileDescriptor(uri, "r") ?: return@runCatching null
                    runCatching {
                        PdfDocumentSession(pfd, PdfRenderer(pfd))
                    }.onFailure {
                        runCatching { pfd.close() }
                    }.getOrNull()
                }.getOrNull()
            }
            if (!isActive) {
                opened?.close()
                opened = null
            } else if (opened == null) {
                failed = true
            } else {
                session = opened
            }
        } finally {
            loading = false
        }
    }

    DisposableEffect(session) {
        onDispose {
            pageCache.evictAll()
            session?.close()
        }
    }

    when {
        failed -> ErrorCard(
            ErrorInfo("Can't preview this PDF", "It may be damaged or password-protected. Use Open with.", true, "FG-PDF"),
            modifier,
        )
        loading || session == null -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        else -> {
            val activeSession = session ?: return
            Column(modifier.fillMaxSize()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = FarSpacing.screenPadding, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        stringResource(R.string.files_pdf_page_count, activeSession.pageCount),
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FarFilterPill(
                        selected = zoomed2x,
                        label = stringResource(if (zoomed2x) R.string.files_pdf_zoom_fit else R.string.files_pdf_zoom_2x),
                        onClick = { zoomed2x = !zoomed2x },
                        modifier = Modifier.testTag("files_pdf_zoom_toggle"),
                    )
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val pageWidth = if (zoomed2x) maxWidth * 2f else maxWidth
                    val hScroll = rememberScrollState()
                    val listModifier = if (zoomed2x) {
                        Modifier.fillMaxSize().horizontalScroll(hScroll)
                    } else {
                        Modifier.fillMaxSize()
                    }
                    LazyColumn(
                        modifier = listModifier.padding(horizontal = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(List(activeSession.pageCount) { it }) { _, index ->
                            val bmp by produceBitmap(activeSession, index, pageCache, zoomed2x)
                            bmp?.let {
                                Image(
                                    bitmap = it.asImageBitmap(),
                                    contentDescription = "Page ${index + 1}",
                                    modifier = Modifier.width(pageWidth),
                                    contentScale = ContentScale.FillWidth,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun produceBitmap(
    session: PdfDocumentSession,
    index: Int,
    cache: LruCache<Int, Bitmap>,
    zoomed2x: Boolean,
) = produceState<Bitmap?>(cache.get(index * 2 + if (zoomed2x) 1 else 0), session, index, zoomed2x) {
    val cacheKey = index * 2 + if (zoomed2x) 1 else 0
    val cached = cache.get(cacheKey)
    if (cached != null && !cached.isRecycled) {
        value = cached
        return@produceState
    }
    value = withContext(Dispatchers.Default) {
        if (session.isClosed) return@withContext null
        val rendered = session.renderPage(index, if (zoomed2x) 1800 else 1080)
        if (rendered != null && !session.isClosed) {
            cache.put(cacheKey, rendered)
        }
        rendered
    }
}
