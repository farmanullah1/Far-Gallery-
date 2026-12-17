package com.example.app

import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoAlbum
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.R
import com.example.core.common.AppLockAuthenticator
import com.example.core.common.FarResult
import com.example.core.common.LocalDiagnostics
import com.example.core.common.safeParseMediaUri
import com.example.core.common.userTitle
import com.example.core.database.AlbumEntity
import com.example.core.database.FolderRuleEntity
import com.example.core.database.TagEntity
import com.example.ui.components.FarFilterPill
import com.example.core.media.ExifScrubber
import com.example.core.media.MediaRow
import com.example.core.media.QuickExifInfo
import com.example.core.storage.BulkRenameMode
import com.example.core.storage.Collision
import com.example.feature.files.FileEntry
import com.example.feature.files.FilePreview
import com.example.feature.files.FilesEvent
import com.example.feature.files.FilesScreen
import com.example.feature.files.FilesViewModel
import com.example.feature.files.humanSize
import com.example.feature.viewer.ViewerItem
import com.example.ui.components.FarTopBar
import com.example.ui.feedback.EmptyState
import com.example.ui.feedback.GlassToast
import com.example.ui.feedback.OperationProgressSheet
import com.example.ui.glass.EditorialGlassCard
import com.example.ui.glass.FarGlassState
import com.example.ui.glass.GlassKind
import com.example.ui.glass.editorialBackdrop
import com.example.ui.glass.glass
import com.example.ui.glass.rememberGlass
import com.example.ui.theme.FarIcons
import com.example.ui.theme.FarSpacing
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.MonoFont
import com.example.ui.theme.findActivity
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaDetailsSheetContent(
    item: ViewerItem,
    row: MediaRow?,
    tags: List<TagEntity>,
    ocrText: String?,
    ocrLoading: Boolean,
    onAddTag: (String) -> Unit,
    onRemoveTag: (Long) -> Unit,
    onScanOcr: () -> Unit,
    onShareClean: (() -> Unit)? = null,
    onSaveCleanCopy: (() -> Unit)? = null,
    onExportPdf: (() -> Unit)? = null,
    onTagClick: ((String) -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val semantic = LocalSemanticColors.current
    var newTag by remember { mutableStateOf("") }
    var exifInfo by remember(item.uri) { mutableStateOf<QuickExifInfo?>(null) }

    LaunchedEffect(item.uri, item.isVideo) {
        val parsed = safeParseMediaUri(item.uri)
        exifInfo = if (!item.isVideo && parsed != null) ExifScrubber.readQuickExif(ctx.contentResolver, parsed) else null
    }

    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(item.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        if (row != null) {
            val fmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            Text(
                buildString {
                    append(if (row.isVideo) "Video" else "Photo")
                    if (row.width > 0 && row.height > 0) append(" • ${row.width}×${row.height}")
                    append(" • ${Formatter.formatFileSize(ctx, row.sizeBytes)}")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Taken: ${fmt.format(Date(row.takenMs))}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            row.relativePath?.let {
                Text(
                    "Folder: $it",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        exifInfo?.summaryLine()?.let { line ->
            Text(
                line,
                style = MaterialTheme.typography.labelMedium,
                color = if (exifInfo?.hasGps == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val coords = exifInfo?.formattedCoordinates()
        val lat = exifInfo?.latitude
        val lon = exifInfo?.longitude
        var coordsCopied by remember(item.uri) { mutableStateOf(false) }
        val glass = rememberGlass()
        if (coords != null && lat != null && lon != null) {
            EditorialGlassCard(
                glass = glass,
                shape = RoundedCornerShape(16.dp),
                kind = GlassKind.Chip,
                elevated = false,
                contentPadding = PaddingValues(12.dp),
                verticalSpacing = 6.dp,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Filled.LocationOn, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(
                        stringResource(R.string.viewer_location_label, coords),
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("details_gps_coordinates"),
                    )
                }
                Text(
                    stringResource(R.string.viewer_location_privacy_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TextButton(
                        onClick = {
                            copyPlainTextToClipboard(ctx, "Location", "$lat,$lon")
                            coordsCopied = true
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("details_gps_copy"),
                    ) {
                        Text(
                            if (coordsCopied) stringResource(R.string.viewer_location_copied)
                            else stringResource(R.string.viewer_location_copy),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    TextButton(
                        onClick = {
                            runCatching {
                                val geoUri = Uri.parse(
                                    String.format(
                                        Locale.US,
                                        "geo:%.6f,%.6f?q=%.6f,%.6f(%s)",
                                        lat,
                                        lon,
                                        lat,
                                        lon,
                                        Uri.encode(item.title),
                                    )
                                )
                                val chooser = Intent.createChooser(Intent(Intent.ACTION_VIEW, geoUri), null).apply {
                                    if (ctx.findActivity() == null) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                (ctx.findActivity() ?: ctx).startActivity(chooser)
                            }
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("details_gps_maps"),
                    ) {
                        Text(
                            stringResource(R.string.viewer_location_open_map),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
        if (!item.isVideo && (onShareClean != null || onSaveCleanCopy != null || onExportPdf != null)) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                onShareClean?.let {
                    OutlinedButton(
                        onClick = it,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("details_share_clean"),
                    ) {
                        Icon(Icons.Filled.Share, null, Modifier.size(16.dp))
                        Text(" Share clean", maxLines = 1)
                    }
                }
                onSaveCleanCopy?.let {
                    OutlinedButton(
                        onClick = it,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("details_save_clean"),
                    ) {
                        Icon(Icons.Filled.Security, null, Modifier.size(16.dp))
                        Text(" Save clean copy", maxLines = 1)
                    }
                }
                onExportPdf?.let {
                    OutlinedButton(
                        onClick = it,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("details_export_pdf"),
                    ) {
                        Icon(Icons.Filled.PictureAsPdf, null, Modifier.size(16.dp))
                        Text(" " + stringResource(R.string.viewer_export_pdf), maxLines = 1)
                    }
                }
            }
        }

        // Local Room tags
        Text("Local tags", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        if (tags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                tags.forEach { tag ->
                    InputChip(
                        selected = false,
                        onClick = { onTagClick?.invoke(tag.name) ?: onRemoveTag(tag.id) },
                        label = { Text(tag.name) },
                        trailingIcon = {
                            Box(
                                Modifier
                                    .sizeIn(minWidth = 32.dp, minHeight = 32.dp)
                                    .clickable { onRemoveTag(tag.id) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Filled.Close,
                                    "Remove tag",
                                    Modifier.size(18.dp),
                                )
                            }
                        },
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = newTag,
                onValueChange = { newTag = it },
                placeholder = { Text("Add tag") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = {
                    if (newTag.isNotBlank()) {
                        onAddTag(newTag.trim())
                        newTag = ""
                    }
                },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(Icons.Filled.Add, "Add tag", tint = MaterialTheme.colorScheme.onSurface)
            }
        }

        // On-device OCR text
        if (!item.isVideo) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Text in photo (on-device OCR)",
                    Modifier.weight(1f).padding(end = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (ocrLoading) {
                    CircularProgressIndicator(Modifier.size(18.dp))
                } else {
                    TextButton(
                        onClick = onScanOcr,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text(
                            if (ocrText == null) "Scan text" else "Rescan",
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
            if (!ocrText.isNullOrBlank()) {
                EditorialGlassCard(
                    glass = glass,
                    shape = RoundedCornerShape(16.dp),
                    kind = GlassKind.Chip,
                    elevated = false,
                    contentPadding = PaddingValues(12.dp),
                    verticalSpacing = 6.dp,
                ) {
                    Text(ocrText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    TextButton(
                        onClick = { copyPlainTextToClipboard(ctx, "OCR Text", ocrText) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(Icons.Filled.ContentCopy, null, Modifier.size(16.dp))
                        Text(" Copy text", modifier = Modifier.padding(start = 4.dp))
                    }
                }
            } else if (ocrText != null) {
                Text("No readable text detected.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    }
}

@Composable
fun AlbumPickerDialog(
    albums: List<AlbumEntity>,
    onPickAlbum: (AlbumEntity) -> Unit,
    onCreateAlbum: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to album") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (creating) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Album name") },
                        singleLine = true,
                    )
                } else if (albums.isEmpty()) {
                    Text("No albums yet. Create one below.")
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
                        items(albums, key = { it.id }) { a ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable { onPickAlbum(a) }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(Icons.Filled.PhotoAlbum, null, tint = MaterialTheme.colorScheme.primary)
                                Text(
                                    a.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (creating) {
                TextButton(
                    onClick = {
                        if (name.isNotBlank()) {
                            onCreateAlbum(name.trim())
                            creating = false
                            name = ""
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_create)) }
            } else {
                TextButton(
                    onClick = { creating = true },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text("New album") }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
fun AlbumCoverPickerDialog(
    albumName: String,
    candidates: List<MediaRow>,
    onPickCover: (Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cover for “$albumName”") },
        text = {
            if (candidates.isEmpty()) {
                Text("Add photos to this album first to pick a custom cover.")
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    gridItems(candidates, key = { it.id }) { row ->
                        AsyncImage(
                            model = row.uri,
                            contentDescription = row.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    onPickCover(row.id)
                                    onDismiss()
                                }
                                .testTag("cover_candidate_${row.id}"),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onPickCover(null)
                    onDismiss()
                },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) { Text("Reset auto") }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
fun SubCollectionHeader(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Filled.AutoAwesome,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
) {
    FarTopBar(
        title = title,
        subtitle = subtitle,
        onBack = onBack,
        backTestTag = "collection_back_button",
        actions = {
            if (secondaryActionLabel != null && onSecondaryAction != null) {
                TextButton(onClick = onSecondaryAction, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                    Icon(Icons.Filled.Image, null, Modifier.size(18.dp))
                    Text(" $secondaryActionLabel", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
            if (actionLabel != null && onAction != null) {
                TextButton(
                    onClick = onAction,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("collection_primary_action"),
                ) {
                    Icon(actionIcon, null, Modifier.size(18.dp))
                    Text(" $actionLabel", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExcludedFoldersScreen(
    allFolders: List<String>,
    excluded: Set<String>,
    rules: List<FolderRuleEntity> = emptyList(),
    onUpdateRule: (path: String, hidden: Boolean, excludedFromTimeline: Boolean, excludedFromOcr: Boolean) -> Unit = { _, _, _, _ -> },
    onToggleExclude: (String, Boolean) -> Unit,
    onBack: () -> Unit,
    requireLockAuth: Boolean = false,
) {
    BackHandler(onBack = onBack)
    val glass = rememberGlass()
    val ctx = LocalContext.current
    var unlocked by rememberSaveable(requireLockAuth) { mutableStateOf(!requireLockAuth) }
    var gateError by remember { mutableStateOf<String?>(null) }
    val promptUnlock = {
        val host = ctx.findActivity() as? FragmentActivity
        if (host == null) {
            gateError = ctx.getString(R.string.app_lock_unavailable)
        } else {
            AppLockAuthenticator.authenticate(
                activity = host,
                title = ctx.getString(R.string.excluded_lock_title),
                subtitle = ctx.getString(R.string.excluded_lock_body),
                onSuccess = {
                    gateError = null
                    unlocked = true
                },
                onError = { _, msg, _ -> gateError = msg },
            )
        }
    }
    LaunchedEffect(requireLockAuth) {
        if (requireLockAuth && !unlocked) {
            promptUnlock()
        }
    }
    val ruleByPath = remember(rules) { rules.associateBy { it.relativePath } }
    Column(
        Modifier
            .fillMaxSize()
            .editorialBackdrop()
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SubCollectionHeader(
            title = stringResource(R.string.collection_excluded),
            onBack = onBack,
        )
        if (!unlocked) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = FarSpacing.screenPadding)
                    .testTag("excluded_folders_lock_gate"),
                contentAlignment = Alignment.Center,
            ) {
                EditorialGlassCard(
                    glass = glass,
                    shape = RoundedCornerShape(24.dp),
                    kind = GlassKind.Sheet,
                    modifier = Modifier.widthIn(max = 380.dp),
                    contentPadding = PaddingValues(24.dp),
                    verticalSpacing = 12.dp,
                ) {
                    Icon(
                        Icons.Filled.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp).align(Alignment.CenterHorizontally),
                    )
                    Text(
                        stringResource(R.string.excluded_lock_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        stringResource(R.string.excluded_lock_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!gateError.isNullOrBlank()) {
                        Text(
                            gateError.orEmpty(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Button(
                        onClick = promptUnlock,
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("excluded_folders_unlock_button"),
                    ) {
                        Icon(FarIcons.Biometric, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  " + stringResource(R.string.app_lock_unlock_action))
                    }
                }
            }
            return@Column
        }
        Text(
            stringResource(R.string.exclude_not_security_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .padding(horizontal = FarSpacing.screenPadding, vertical = 8.dp)
                .glass(glass, RoundedCornerShape(18.dp), GlassKind.Chip, elevated = false)
                .padding(14.dp),
        )
        val combined = (allFolders + excluded + rules.map { it.relativePath }).distinct().sorted()
        if (combined.isEmpty()) {
            EmptyState(
                Icons.Filled.Folder,
                "No media folders found",
                "Allow photo access first to choose folders to exclude from the main timeline.",
            )
        } else {
            LazyColumn(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = FarSpacing.screenPadding, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(combined, key = { it }) { path ->
                    val rule = ruleByPath[path]
                    val exTimeline = rule?.excludedFromTimeline ?: (path in excluded)
                    val exOcr = rule?.excludedFromOcr ?: false
                    val isHidden = rule?.hidden ?: false
                    EditorialGlassCard(
                        glass = glass,
                        shape = RoundedCornerShape(18.dp),
                        kind = GlassKind.Chip,
                        elevated = false,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        verticalSpacing = 8.dp,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Folder, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 10.dp))
                            Text(path, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                            Switch(
                                checked = exTimeline || isHidden,
                                onCheckedChange = { checked ->
                                    onToggleExclude(path, checked)
                                    onUpdateRule(path, if (!checked) false else isHidden, checked, if (!checked) exOcr else true)
                                },
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FarFilterPill(
                                label = stringResource(R.string.folder_rule_timeline),
                                selected = exTimeline,
                                onClick = {
                                    val next = !exTimeline
                                    onToggleExclude(path, next || isHidden)
                                    onUpdateRule(path, isHidden, next, exOcr)
                                },
                                modifier = Modifier.testTag("folder_rule_timeline_${path.hashCode()}"),
                            )
                            FarFilterPill(
                                label = stringResource(R.string.folder_rule_ocr),
                                selected = exOcr,
                                onClick = {
                                    onUpdateRule(path, isHidden, exTimeline, !exOcr)
                                },
                                modifier = Modifier.testTag("folder_rule_ocr_${path.hashCode()}"),
                            )
                            FarFilterPill(
                                label = stringResource(R.string.folder_rule_hidden),
                                selected = isHidden,
                                onClick = {
                                    val next = !isHidden
                                    onToggleExclude(path, exTimeline || next)
                                    onUpdateRule(path, next, exTimeline, exOcr)
                                },
                                modifier = Modifier.testTag("folder_rule_hidden_${path.hashCode()}"),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FilesTab(
    glass: FarGlassState,
    onOpenMedia: (uri: Uri, name: String, isVideo: Boolean) -> Unit = { _, _, _ -> },
    onLockNow: (() -> Unit)? = null,
) {
    val fvm: FilesViewModel = viewModel()
    val ui by fvm.ui.collectAsState()
    val op by fvm.operation.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var renaming by remember { mutableStateOf<FileEntry?>(null) }
    var bulkRenaming by remember { mutableStateOf<List<FileEntry>?>(null) }
    var deleting by remember { mutableStateOf<List<FileEntry>?>(null) }
    var zipping by remember { mutableStateOf<List<FileEntry>?>(null) }
    var conflicting by remember { mutableStateOf<FilesEvent.AskConflict?>(null) }
    var props by remember { mutableStateOf<FilesEvent.Properties?>(null) }
    var previewing by remember { mutableStateOf<Triple<Uri, String, String>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(fvm::addGrant) }

    LaunchedEffect(Unit) {
        fvm.events.collect { e ->
            when (e) {
                FilesEvent.PickFolder -> {
                    com.example.core.common.AppLockStateHolder.suppressNextBackgroundLock()
                    folderPicker.launch(null)
                }
                is FilesEvent.PreviewFile -> previewing = Triple(e.uri, e.mime, e.name)
                is FilesEvent.OpenGalleryMedia -> onOpenMedia(e.uri, e.name, e.isVideo)
                is FilesEvent.OpenFile -> runCatching {
                    val host = ctx.findActivity()
                    val chooser = Intent.createChooser(
                        Intent(Intent.ACTION_VIEW)
                            .setDataAndType(e.uri, e.mime)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                        null,
                    ).apply {
                        if (host == null) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    (host ?: ctx).startActivity(chooser)
                }.onFailure { message = "No app found to open this file." }
                is FilesEvent.Share -> runCatching {
                    val host = ctx.findActivity()
                    val chooser = Intent.createChooser(
                        Intent(Intent.ACTION_SEND_MULTIPLE)
                            .setType("*/*")
                            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(e.uris))
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                        null,
                    ).apply {
                        if (host == null) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    (host ?: ctx).startActivity(chooser)
                }.onFailure { message = "Couldn't open share chooser." }
                is FilesEvent.AskRename -> renaming = e.entry
                is FilesEvent.AskBulkRename -> bulkRenaming = e.entries
                is FilesEvent.AskDelete -> deleting = e.entries
                is FilesEvent.AskZip -> zipping = e.entries
                is FilesEvent.AskConflict -> conflicting = e
                is FilesEvent.Message -> message = e.text
                is FilesEvent.Properties -> props = e
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        FilesScreen(ui, fvm, glass, onLockNow = onLockNow)
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 84.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            op?.let {
                OperationProgressSheet(
                    glass = glass,
                    op = it,
                    onCancel = fvm::cancelOperation,
                    onTogglePause = fvm::togglePauseOperation,
                )
            }
            message?.let { m ->
                GlassToast(glass, m, stringResource(R.string.action_ok), onAction = { message = null })
            }
        }
    }

    conflicting?.let { c ->
        AlertDialog(
            onDismissRequest = { conflicting = null },
            title = { Text(stringResource(R.string.files_conflict_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.files_conflict_body,
                        c.conflictingNames.size,
                        c.conflictingNames.firstOrNull().orEmpty(),
                    )
                )
            },
            confirmButton = {
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TextButton(
                        onClick = {
                            fvm.confirmPasteWithPolicy(Collision.Skip)
                            conflicting = null
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("conflict_skip"),
                    ) { Text(stringResource(R.string.files_conflict_skip), maxLines = 1, softWrap = false) }
                    TextButton(
                        onClick = {
                            fvm.confirmPasteWithPolicy(Collision.Rename)
                            conflicting = null
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("conflict_keep_both"),
                    ) { Text(stringResource(R.string.files_conflict_keep_both), maxLines = 1, softWrap = false) }
                    TextButton(
                        onClick = {
                            fvm.confirmPasteWithPolicy(Collision.Replace)
                            conflicting = null
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("conflict_replace"),
                    ) { Text(stringResource(R.string.files_conflict_replace), maxLines = 1, softWrap = false) }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { conflicting = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    bulkRenaming?.let { list ->
        var mode by remember(list) { mutableStateOf(BulkRenameMode.NumberedPrefix) }
        var prefixOrFind by remember(list) { mutableStateOf("") }
        var replaceWith by remember(list) { mutableStateOf("") }
        val previews = remember(list, mode, prefixOrFind, replaceWith) {
            fvm.previewBulkRename(list, mode, prefixOrFind, replaceWith)
        }
        val hasConflicts = previews.any { it.conflict }
        val canApply = previews.any { it.canRename && !it.conflict && it.newName != it.oldName }
        AlertDialog(
            onDismissRequest = { bulkRenaming = null },
            title = { Text(stringResource(R.string.files_bulk_rename_title, list.size)) },
            text = {
                @OptIn(ExperimentalLayoutApi::class)
                Column(
                    Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                        .imePadding(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FarFilterPill(
                            selected = mode == BulkRenameMode.NumberedPrefix,
                            label = stringResource(R.string.files_bulk_rename_prefix_mode),
                            onClick = { mode = BulkRenameMode.NumberedPrefix },
                            modifier = Modifier.testTag("bulk_rename_mode_prefix"),
                        )
                        FarFilterPill(
                            selected = mode == BulkRenameMode.FindReplace,
                            label = stringResource(R.string.files_bulk_rename_replace_mode),
                            onClick = { mode = BulkRenameMode.FindReplace },
                            modifier = Modifier.testTag("bulk_rename_mode_replace"),
                        )
                    }
                    OutlinedTextField(
                        value = prefixOrFind,
                        onValueChange = { prefixOrFind = it },
                        label = {
                            Text(
                                stringResource(
                                    if (mode == BulkRenameMode.NumberedPrefix) R.string.files_bulk_rename_prefix_label
                                    else R.string.files_bulk_rename_find_label
                                )
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("bulk_rename_prefix_or_find_input"),
                    )
                    if (mode == BulkRenameMode.FindReplace) {
                        OutlinedTextField(
                            value = replaceWith,
                            onValueChange = { replaceWith = it },
                            label = { Text(stringResource(R.string.files_bulk_rename_replace_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("bulk_rename_replace_input"),
                        )
                    }
                    Text(
                        stringResource(R.string.files_bulk_rename_preview),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        previews.take(4).forEach { p ->
                            Text(
                                text = "${p.oldName} → ${p.newName}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                                color = if (p.conflict) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (hasConflicts) {
                        Text(
                            stringResource(R.string.files_bulk_rename_conflict),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("bulk_rename_conflict_warning"),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        fvm.confirmBulkRename(list, mode, prefixOrFind, replaceWith)
                        bulkRenaming = null
                    },
                    enabled = canApply,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("bulk_rename_confirm"),
                ) {
                    Text(stringResource(R.string.action_rename))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { bulkRenaming = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    renaming?.let { e ->
        var name by remember(e) { mutableStateOf(e.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.action_rename)) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(
                    onClick = { fvm.confirmRename(e, name.trim()); renaming = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.action_rename))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { renaming = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    zipping?.let { list ->
        val defaultName = remember(list, ui.crumbs) {
            if (list.size == 1) {
                "${list.first().name.substringBeforeLast('.')}.zip"
            } else {
                val folder = ui.crumbs.lastOrNull()?.replace(Regex("[^A-Za-z0-9_-]"), "_")?.take(18)?.ifBlank { null } ?: "FarFiles"
                val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                "${folder}_${stamp}.zip"
            }
        }
        var zipName by remember(list) { mutableStateOf(defaultName) }
        AlertDialog(
            onDismissRequest = { zipping = null },
            title = { Text("Create ZIP (${list.size} item(s))") },
            text = {
                OutlinedTextField(
                    value = zipName,
                    onValueChange = { zipName = it },
                    label = { Text("Archive name") },
                    singleLine = true,
                    modifier = Modifier.testTag("zip_name_input"),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        fvm.confirmCreateZip(list, zipName)
                        zipping = null
                    },
                    enabled = zipName.isNotBlank(),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_create)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { zipping = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    deleting?.let { list ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${list.size} item(s)?") },
            text = { Text("This permanently deletes them from this location. This can't be undone.") },
            confirmButton = {
                TextButton(
                    onClick = { fvm.confirmDelete(list); deleting = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { deleting = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    props?.let { propEvent ->
        val e = propEvent.entry
        val path = propEvent.path
        val fileUri = propEvent.uri
        var sha256 by remember(propEvent) { mutableStateOf<String?>(null) }
        var hashing by remember(propEvent) { mutableStateOf(false) }
        var expectedSha by remember(propEvent) { mutableStateOf("") }
        var folderStats by remember(propEvent) { mutableStateOf<Pair<Int, Long>?>(null) }
        var computingFolder by remember(propEvent) { mutableStateOf(e.isDirectory) }
        LaunchedEffect(propEvent) {
            if (e.isDirectory) {
                computingFolder = true
                folderStats = when (val res = fvm.computeFolderSize(e)) {
                    is FarResult.Ok -> res.value
                    is FarResult.Err -> null
                }
                computingFolder = false
            }
        }
        AlertDialog(
            onDismissRequest = { props = null },
            title = { Text(e.name) },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                        .imePadding(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Type: ${e.typeLabel}")
                    Text("Path: $path")
                    e.sizeBytes?.let { Text("Size: ${humanSize(it)}") }
                    if (e.isDirectory) {
                        when {
                            computingFolder -> {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                Text(
                                    stringResource(R.string.files_folder_size_computing),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            folderStats != null -> {
                                val (cnt, totalBytes) = folderStats!!
                                Text(
                                    stringResource(R.string.files_folder_size_result, cnt, humanSize(totalBytes)),
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFont),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.testTag("files_folder_calc_summary"),
                                )
                            }
                        }
                    }
                    e.modifiedLabel?.let { Text("Modified: $it") }
                    Text("Permissions: rename=${e.canRename}, move=${e.canMove}, delete=${e.canDelete}")
                    if (!e.isDirectory && fileUri != null) {
                        val digest = sha256
                        when {
                            hashing -> {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                Text(
                                    stringResource(R.string.files_computing_sha256),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            digest != null -> {
                                val semantic = LocalSemanticColors.current
                                Text(
                                    "SHA-256: $digest",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.testTag("files_sha256_value"),
                                )
                                TextButton(
                                    onClick = {
                                        copyPlainTextToClipboard(ctx, "SHA-256", digest)
                                        message = ctx.getString(R.string.files_sha256_copied)
                                    },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("files_copy_sha256"),
                                ) {
                                    Icon(Icons.Filled.ContentCopy, null, Modifier.size(16.dp))
                                    Text(" " + stringResource(R.string.files_copy_sha256))
                                }
                                OutlinedTextField(
                                    value = expectedSha,
                                    onValueChange = { expectedSha = it },
                                    label = { Text(stringResource(R.string.files_verify_sha256_hint)) },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                                    modifier = Modifier.fillMaxWidth().testTag("files_verify_sha256_input"),
                                )
                                val matched = com.example.core.storage.Checksums.matchesSha256(digest, expectedSha)
                                if (matched != null) {
                                    Text(
                                        text = stringResource(
                                            if (matched) R.string.files_verify_sha256_match
                                            else R.string.files_verify_sha256_mismatch
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (matched) semantic.success else MaterialTheme.colorScheme.error,
                                        modifier = Modifier.testTag("files_verify_sha256_result"),
                                    )
                                }
                            }
                            else -> {
                                OutlinedButton(
                                    onClick = {
                                        hashing = true
                                        scope.launch {
                                            when (val res = fvm.computeSha256(fileUri)) {
                                                is FarResult.Ok -> sha256 = res.value
                                                is FarResult.Err -> message = "Couldn't compute checksum: ${res.error.userTitle()}."
                                            }
                                            hashing = false
                                        }
                                    },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("files_compute_sha256"),
                                ) {
                                    Text(stringResource(R.string.files_compute_sha256))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { props = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_ok)) }
            },
        )
    }

    previewing?.let { (uri, mime, name) ->
        Dialog(
            onDismissRequest = { previewing = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(Modifier.fillMaxSize().navigationBarsPadding()) {
                    FarTopBar(
                        title = name,
                        onBack = { previewing = null },
                        actions = {
                            TextButton(
                                onClick = {
                                    runCatching {
                                        val host = ctx.findActivity()
                                        val chooser = Intent.createChooser(
                                            Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                            null,
                                        ).apply {
                                            if (host == null) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        (host ?: ctx).startActivity(chooser)
                                    }.onFailure { err ->
                                        LocalDiagnostics.recordEvent(ctx, "FG-FILES-OPEN", "files_preview", err.javaClass.simpleName)
                                        message = "No app found to open this file."
                                    }
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            ) { Text(stringResource(R.string.viewer_open_with)) }
                        },
                    )
                    FilePreview(
                        uri = uri,
                        mime = mime,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        name = name,
                        onExtract = if (ui.selectedPlaceId != "starred") {
                            {
                                previewing = null
                                fvm.extractZipByUri(uri, name)
                            }
                        } else null,
                    )
                }
            }
        }
    }
}
