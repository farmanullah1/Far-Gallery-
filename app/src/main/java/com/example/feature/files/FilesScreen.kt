package com.example.feature.files

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.ui.components.FarFilterDrawer
import com.example.ui.components.FarFilterPill
import com.example.ui.feedback.EmptyReason
import com.example.ui.feedback.EmptyState
import com.example.ui.feedback.ErrorAction
import com.example.ui.feedback.ErrorCard
import com.example.ui.feedback.UiState
import com.example.ui.feedback.skeleton
import com.example.ui.glass.GlassKind
import com.example.ui.glass.editorialBackdrop
import com.example.ui.glass.glass
import com.example.ui.glass.glassSource
import com.example.ui.glass.rememberGlass
import com.example.ui.theme.FarSpacing
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.MonoFont
import com.example.ui.glass.FarGlassState

@Immutable
data class FileEntry(
    val id: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long?,
    val modifiedLabel: String?,
    val typeLabel: String,
    val mime: String?,
    val canRename: Boolean,
    val canDelete: Boolean,
    val canMove: Boolean,
    val isStarred: Boolean = false,
    val contentUri: String? = null,
    val subtitlePath: String? = null,
)

@Immutable
data class Place(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val usedFraction: Float? = null,
    val available: Boolean = true,
    val isGrant: Boolean = false,
    val isExposedToPicker: Boolean = false,
    val subtitle: String? = null,
)

enum class SortColumn { Name, Size, Type, Modified }
enum class FilesView { Grid, List }

@Immutable
data class FilesUiState(
    val places: List<Place>,
    val selectedPlaceId: String?,
    val crumbs: List<String>,
    val entries: UiState<List<FileEntry>>,
    val view: FilesView = FilesView.List,
    val sort: SortColumn = SortColumn.Name,
    val ascending: Boolean = true,
    val showHidden: Boolean = false,
    val searchQuery: String = "",
    val selection: Set<String> = emptySet(),
    val clipboardCount: Int = 0,
    val searchSubfolders: Boolean = false,
    val searchScanning: Boolean = false,
    val isCurrentPinned: Boolean = false,
    val folderSummary: Pair<Int, Long>? = null,
    val refreshing: Boolean = false,
)

interface FilesActions {
    fun openPlace(id: String)
    fun openEntry(e: FileEntry)
    fun navigateToCrumb(index: Int)
    fun up()
    fun setView(v: FilesView)
    fun sortBy(c: SortColumn)
    fun toggleHidden()
    fun toggleSelect(e: FileEntry)
    fun setSearch(query: String)
    fun selectAll()
    fun clearSelection()
    fun batchAction(action: String)
    fun newFolder()
    fun contextAction(e: FileEntry, action: String)
    fun retry()
    fun paste()
    fun toggleSearchSubfolders() {}
    fun togglePinCurrent() {}
    fun refresh() {}
    fun toggleExposeGrant(placeId: String) {}
    fun regrantFolder(placeId: String) {}
    fun removeGrant(placeId: String) {}
}

/** Phone = Apple Files (Locations + push navigation). >= 840dp = Ubuntu Files (sidebar + path bar + columns). */
@Composable
fun FilesScreen(
    state: FilesUiState,
    actions: FilesActions,
    glass: FarGlassState,
    modifier: Modifier = Modifier,
    onLockNow: (() -> Unit)? = null,
) {
    BackHandler(enabled = state.selectedPlaceId != null) {
        actions.up()
    }
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        BoxWithConstraints(modifier.fillMaxSize().editorialBackdrop()) {
            if (maxWidth >= 840.dp) DesktopLayout(state, actions, glass, maxWidth >= 1040.dp, onLockNow)
            else PhoneLayout(state, actions, glass, onLockNow)
        }
    }
}

/* ------------------------------ Phone (Apple Files) ------------------------------ */
@Composable
private fun PhoneLayout(
    state: FilesUiState,
    a: FilesActions,
    glass: FarGlassState,
    onLockNow: (() -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val density = LocalDensity.current
    if (state.selectedPlaceId == null) {
        var locationsHeaderHeightPx by remember { mutableIntStateOf(0) }
        val locationsTopPad = with(density) {
            val measured = locationsHeaderHeightPx.toDp()
            if (measured > 0.dp) measured else statusTop + 72.dp
        }
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
                    .glassSource(glass),
                contentPadding = PaddingValues(
                    top = locationsTopPad,
                    bottom = navBottom + FarSpacing.bottomDockClearance,
                    start = FarSpacing.screenPadding,
                    end = FarSpacing.screenPadding,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "locations_header") {
                    Text(
                        stringResource(R.string.files_locations),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                items(state.places, key = { it.id }) { p ->
                    PlaceRow(
                        p = p,
                        onToggleExpose = if (p.isGrant && p.available) { { a.toggleExposeGrant(p.id) } } else null,
                        onRegrant = if (p.isGrant && !p.available) { { a.regrantFolder(p.id) } } else null,
                        onRemove = if (p.isGrant) { { a.removeGrant(p.id) } } else null,
                        onClick = { a.openPlace(p.id) },
                    )
                }
                if (state.places.none { it.id != "add" && it.id != "starred" && !it.id.startsWith("pin_") }) {
                    item(key = "locations_empty") {
                        EmptyState(
                            Icons.Filled.Folder,
                            "Grant a folder to browse",
                            "Pick Internal storage, Downloads, or an SD card with Android's folder picker. Far Files only touches folders you choose.",
                            Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            primary = ErrorAction("Add folder…", true) { a.openPlace("add") },
                            illustrationRes = R.drawable.img_empty_files,
                        )
                    }
                }
            }
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .onSizeChanged { locationsHeaderHeightPx = it.height }
                    .statusBarsPadding()
                    .padding(horizontal = FarSpacing.screenPadding, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    stringResource(R.string.nav_files),
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (onLockNow != null) {
                    IconButton(
                        onClick = onLockNow,
                        modifier = Modifier.size(48.dp).testTag("files_lock_now_button"),
                    ) {
                        Icon(
                            Icons.Filled.Lock,
                            stringResource(R.string.cd_lock_now),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    } else {
        var searching by remember(state.selectedPlaceId) { mutableStateOf(false) }
        var filterDrawerOpen by remember(state.selectedPlaceId) { mutableStateOf(false) }
        var sortOpen by remember { mutableStateOf(false) }
        val semantic = LocalSemanticColors.current
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = FarSpacing.screenPadding, vertical = 8.dp)
                        .glass(glass, RoundedCornerShape(24.dp))
                        .border(0.75.dp, semantic.cardBorder, RoundedCornerShape(24.dp))
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = a::up, modifier = Modifier.size(48.dp).testTag("files_up_button")) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                stringResource(R.string.cd_back),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Column(Modifier.weight(1f).padding(end = 4.dp)) {
                            Text(
                                if (state.selection.isNotEmpty()) stringResource(R.string.selected_count, state.selection.size)
                                else state.crumbs.lastOrNull() ?: stringResource(R.string.nav_files),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            state.folderSummary?.let { (count, bytes) ->
                                Text(
                                    stringResource(R.string.files_folder_summary, count, Formatter.formatFileSize(ctx, bytes)),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (state.clipboardCount > 0) {
                            TextButton(onClick = a::paste, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                                Text(
                                    stringResource(R.string.action_paste, state.clipboardCount),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (state.selectedPlaceId != "starred") {
                            IconButton(
                                onClick = a::togglePinCurrent,
                                modifier = Modifier.size(48.dp).testTag("files_pin_button"),
                            ) {
                                Icon(
                                    if (state.isCurrentPinned) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                    stringResource(if (state.isCurrentPinned) R.string.files_unpin_folder else R.string.files_pin_folder),
                                    tint = if (state.isCurrentPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                searching = !searching
                                if (!searching) a.setSearch("")
                            },
                            modifier = Modifier.size(48.dp).testTag("files_search_toggle_button"),
                        ) {
                            Icon(
                                if (searching) Icons.Filled.Close else Icons.Filled.Search,
                                stringResource(R.string.files_filter_hint),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Box {
                            IconButton(onClick = { sortOpen = true }, modifier = Modifier.size(48.dp).testTag("files_sort_button")) {
                                Icon(Icons.AutoMirrored.Filled.Sort, stringResource(R.string.filter_sort), tint = MaterialTheme.colorScheme.onSurface)
                            }
                            DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                                SortColumn.entries.forEach { col ->
                                    val arrow = if (state.sort == col) (if (state.ascending) " ▲" else " ▼") else ""
                                    DropdownMenuItem(
                                        text = { Text("${col.name}$arrow", color = MaterialTheme.colorScheme.onSurface) },
                                        onClick = { sortOpen = false; a.sortBy(col) },
                                    )
                                }
                            }
                        }
                        ViewToggle(state.view, a::setView)
                        if (state.selectedPlaceId != "starred") {
                            IconButton(onClick = a::newFolder, modifier = Modifier.size(48.dp).testTag("files_new_folder_button")) {
                                Icon(Icons.Filled.CreateNewFolder, stringResource(R.string.files_new_folder), tint = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        if (onLockNow != null) {
                            IconButton(
                                onClick = onLockNow,
                                modifier = Modifier.size(48.dp).testTag("files_lock_now_button"),
                            ) {
                                Icon(
                                    Icons.Filled.Lock,
                                    stringResource(R.string.cd_lock_now),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }

                if (state.crumbs.size > 1) {
                    PathBar(
                        crumbs = state.crumbs,
                        onCrumb = a::navigateToCrumb,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = FarSpacing.screenPadding, vertical = 2.dp)
                            .testTag("files_phone_pathbar"),
                    )
                }

                // 1-row quick filter & layout pills + collapsible FarFilterDrawer
                LazyRow(
                    contentPadding = PaddingValues(horizontal = FarSpacing.screenPadding),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 6.dp),
                ) {
                    item(key = "files_sort_pill") {
                        FarFilterPill(
                            label = "${state.sort.name} ${if (state.ascending) "↑" else "↓"}",
                            selected = filterDrawerOpen,
                            leadingIcon = Icons.Filled.Tune,
                            onClick = { filterDrawerOpen = !filterDrawerOpen },
                            modifier = Modifier.testTag("files_filters_toggle"),
                        )
                    }
                    item(key = "files_hidden_pill") {
                        FarFilterPill(
                            label = stringResource(R.string.filter_hidden_files),
                            selected = state.showHidden,
                            leadingIcon = Icons.Filled.VisibilityOff,
                            onClick = a::toggleHidden,
                            modifier = Modifier.testTag("files_hidden_pill"),
                        )
                    }
                    item(key = "files_view_pill") {
                        FarFilterPill(
                            label = stringResource(if (state.view == FilesView.Grid) R.string.files_grid_view else R.string.files_list_view),
                            selected = state.view == FilesView.Grid,
                            leadingIcon = if (state.view == FilesView.Grid) Icons.Filled.GridView else Icons.AutoMirrored.Filled.ViewList,
                            onClick = { a.setView(if (state.view == FilesView.Grid) FilesView.List else FilesView.Grid) },
                            modifier = Modifier.testTag("files_view_pill"),
                        )
                    }
                }

                FarFilterDrawer(
                    visible = filterDrawerOpen,
                    glass = glass,
                    modifier = Modifier.padding(horizontal = FarSpacing.screenPadding, vertical = 4.dp),
                ) {
                    Text(
                        stringResource(R.string.filter_sort),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(SortColumn.entries.size) { idx ->
                            val col = SortColumn.entries[idx]
                            val active = state.sort == col
                            FarFilterPill(
                                label = col.name + if (active) (if (state.ascending) " ▲" else " ▼") else "",
                                selected = active,
                                leadingIcon = if (active) Icons.Filled.SwapVert else null,
                                onClick = { a.sortBy(col) },
                                modifier = Modifier.testTag("files_sort_pill_${col.name.lowercase()}"),
                            )
                        }
                    }
                }

                if (searching) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = FarSpacing.screenPadding, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OutlinedTextField(
                            value = state.searchQuery,
                            onValueChange = a::setSearch,
                            placeholder = { Text(stringResource(R.string.files_filter_hint)) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("files_folder_search_input"),
                        )
                        if (state.selectedPlaceId != "starred") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FarFilterPill(
                                    label = stringResource(R.string.files_this_folder),
                                    selected = !state.searchSubfolders,
                                    onClick = { if (state.searchSubfolders) a.toggleSearchSubfolders() },
                                    modifier = Modifier.testTag("files_scope_this_folder"),
                                )
                                FarFilterPill(
                                    label = stringResource(R.string.files_all_subfolders),
                                    selected = state.searchSubfolders,
                                    onClick = { if (!state.searchSubfolders) a.toggleSearchSubfolders() },
                                    modifier = Modifier.testTag("files_scope_subfolders"),
                                )
                            }
                        }
                        if (state.searchScanning) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(
                                stringResource(R.string.files_search_scanning),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                EntriesPane(state, a, Modifier.weight(1f).glassSource(glass), showColumns = false)
            }

            if (state.selection.isNotEmpty() && state.selectedPlaceId != "starred") {
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = FarSpacing.screenPadding)
                        .padding(bottom = 84.dp)
                        .glass(glass, RoundedCornerShape(26.dp), GlassKind.Bar)
                        .border(0.75.dp, semantic.cardBorder, RoundedCornerShape(26.dp))
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = a::clearSelection, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Filled.Close, stringResource(R.string.cd_close))
                    }
                    TextButton(onClick = a::selectAll, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                        Text(stringResource(R.string.batch_all))
                    }
                    TextButton(
                        onClick = { a.batchAction("share") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("files_batch_share"),
                    ) {
                        Text(stringResource(R.string.action_share))
                    }
                    TextButton(onClick = { a.batchAction("copy") }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                        Text(stringResource(R.string.action_copy))
                    }
                    TextButton(onClick = { a.batchAction("move") }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                        Text(stringResource(R.string.action_move))
                    }
                    TextButton(
                        onClick = { a.batchAction("rename") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("files_batch_rename"),
                    ) {
                        Text(stringResource(R.string.action_rename))
                    }
                    TextButton(onClick = { a.batchAction("zip") }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                        Text("ZIP")
                    }
                    TextButton(onClick = { a.batchAction("delete") }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                        Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

/* ------------------------------ Desktop / tablet (Ubuntu Files) ------------------------------ */
@Composable
private fun DesktopLayout(
    state: FilesUiState,
    a: FilesActions,
    glass: FarGlassState,
    wideInspectorDefault: Boolean = true,
    onLockNow: (() -> Unit)? = null,
) {
    var inspectorOpen by remember(wideInspectorDefault) { mutableStateOf(wideInspectorDefault) }
    LaunchedEffect(state.selection.isNotEmpty()) {
        if (state.selection.isNotEmpty()) inspectorOpen = true
    }
    val showInspector = inspectorOpen
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .width(248.dp)
                .fillMaxHeight()
                .glass(glass, RoundedCornerShape(0.dp), GlassKind.Bar, elevated = false)
                .statusBarsPadding()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                stringResource(R.string.files_locations),
                Modifier.padding(8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            state.places.forEach { p ->
                val sel = p.id == state.selectedPlaceId
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (sel) MaterialTheme.colorScheme.primary.copy(0.16f) else Color.Transparent)
                        .clickable { a.openPlace(p.id) }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        p.icon,
                        null,
                        Modifier.size(20.dp),
                        tint = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        p.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (p.isGrant) {
                        TextButton(
                            onClick = { a.toggleExposeGrant(p.id) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("desktop_place_expose_${p.id}"),
                        ) {
                            Text(
                                text = stringResource(if (p.isExposedToPicker) R.string.files_exposed_label else R.string.files_expose_label),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
        }

        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(10.dp)
                    .glass(glass, RoundedCornerShape(22.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(onClick = a::up, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back), tint = MaterialTheme.colorScheme.onSurface)
                }
                PathBar(state.crumbs, a::navigateToCrumb, Modifier.weight(1f))
                if (state.clipboardCount > 0) {
                    TextButton(onClick = a::paste, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                        Text(stringResource(R.string.action_paste, state.clipboardCount))
                    }
                }
                if (state.selectedPlaceId != null && state.selectedPlaceId != "starred") {
                    IconButton(onClick = a::togglePinCurrent, modifier = Modifier.size(48.dp)) {
                        Icon(
                            if (state.isCurrentPinned) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                            stringResource(if (state.isCurrentPinned) R.string.files_unpin_folder else R.string.files_pin_folder),
                            tint = if (state.isCurrentPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                TextButton(onClick = a::toggleHidden, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                    Text(stringResource(R.string.filter_hidden_files))
                }
                ViewToggle(state.view, a::setView)
                if (state.selectedPlaceId != null && state.selectedPlaceId != "starred") {
                    IconButton(onClick = a::newFolder, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Filled.CreateNewFolder, stringResource(R.string.files_new_folder), tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
                IconButton(
                    onClick = { inspectorOpen = !inspectorOpen },
                    modifier = Modifier.size(48.dp).testTag("desktop_inspector_toggle"),
                ) {
                    Icon(
                        Icons.Filled.Info,
                        stringResource(R.string.files_inspector_toggle),
                        tint = if (showInspector) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (onLockNow != null) {
                    IconButton(
                        onClick = onLockNow,
                        modifier = Modifier.size(48.dp).testTag("files_lock_now_button"),
                    ) {
                        Icon(
                            Icons.Filled.Lock,
                            stringResource(R.string.cd_lock_now),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            if (state.selectedPlaceId == null) {
                EmptyState(
                    Icons.Filled.Folder,
                    "Select a folder on the left",
                    "Or add a new folder using Android's folder picker.",
                    primary = ErrorAction("Add folder…", true) { a.openPlace("add") },
                    illustrationRes = R.drawable.img_empty_files,
                )
            } else {
                val semantic = LocalSemanticColors.current
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    EntriesPane(state, a, Modifier.fillMaxSize().glassSource(glass), showColumns = true)
                    if (state.selection.isNotEmpty() && state.selectedPlaceId != "starred") {
                        Row(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(horizontal = FarSpacing.screenPadding, vertical = 12.dp)
                                .glass(glass, RoundedCornerShape(26.dp), GlassKind.Bar)
                                .border(0.75.dp, semantic.cardBorder, RoundedCornerShape(26.dp))
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(onClick = a::clearSelection, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Filled.Close, stringResource(R.string.cd_close))
                            }
                            TextButton(onClick = a::selectAll, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                                Text(stringResource(R.string.batch_all))
                            }
                            TextButton(onClick = { a.batchAction("share") }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                                Text(stringResource(R.string.action_share))
                            }
                            TextButton(onClick = { a.batchAction("copy") }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                                Text(stringResource(R.string.action_copy))
                            }
                            TextButton(onClick = { a.batchAction("move") }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                                Text(stringResource(R.string.action_move))
                            }
                            TextButton(onClick = { a.batchAction("rename") }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                                Text(stringResource(R.string.action_rename))
                            }
                            TextButton(onClick = { a.batchAction("zip") }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                                Text("ZIP")
                            }
                            TextButton(onClick = { a.batchAction("delete") }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                                Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }

        if (showInspector && state.selectedPlaceId != null) {
            DesktopInspectorPane(state = state, a = a, glass = glass)
        }
    }
}

@Composable
private fun DesktopInspectorPane(state: FilesUiState, a: FilesActions, glass: FarGlassState) {
    val ctx = LocalContext.current
    val contentEntries = (state.entries as? UiState.Content)?.data.orEmpty()
    val focused = remember(state.selection, contentEntries) {
        if (state.selection.size == 1) {
            val id = state.selection.first()
            contentEntries.firstOrNull { it.id == id }
        } else null
    }
    Column(
        Modifier
            .width(268.dp)
            .fillMaxHeight()
            .glass(glass, RoundedCornerShape(0.dp), GlassKind.Bar, elevated = false)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(14.dp)
            .testTag("desktop_inspector_pane"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            stringResource(R.string.files_inspector_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        when {
            focused != null -> {
                val isPreviewMedia = !focused.isDirectory && focused.contentUri != null &&
                    (focused.mime?.startsWith("image/") == true || focused.mime?.startsWith("video/") == true)
                if (isPreviewMedia) {
                    AsyncImage(
                        model = focused.contentUri,
                        contentDescription = focused.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                            .clip(RoundedCornerShape(14.dp)),
                    )
                } else {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(110.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        FileIcon(focused, 48.dp)
                    }
                }
                Text(
                    focused.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    focused.typeLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                focused.sizeBytes?.let {
                    Text(
                        humanSize(it),
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                focused.modifiedLabel?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = { a.openEntry(focused) },
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(Icons.Filled.OpenInNew, null, Modifier.size(18.dp))
                    Text("  " + stringResource(R.string.action_open))
                }
                if (!focused.isDirectory) {
                    OutlinedButton(
                        onClick = { a.contextAction(focused, "share") },
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(Icons.Filled.Share, null, Modifier.size(18.dp))
                        Text("  " + stringResource(R.string.action_share))
                    }
                }
                OutlinedButton(
                    onClick = { a.contextAction(focused, "properties") },
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(Icons.Filled.Info, null, Modifier.size(18.dp))
                    Text("  " + stringResource(R.string.files_properties))
                }
            }
            state.selection.size > 1 -> {
                Text(
                    stringResource(R.string.files_inspector_multi, state.selection.size),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    stringResource(R.string.files_inspector_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            else -> {
                Text(
                    state.crumbs.lastOrNull() ?: stringResource(R.string.nav_files),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                state.folderSummary?.let { (cnt, bytes) ->
                    Text(
                        stringResource(R.string.files_folder_summary, cnt, Formatter.formatFileSize(ctx, bytes)),
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    stringResource(R.string.files_inspector_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PathBar(crumbs: List<String>, onCrumb: (Int) -> Unit, modifier: Modifier) {
    Row(
        modifier
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        crumbs.forEachIndexed { i, c ->
            if (i > 0) Icon(Icons.Filled.ChevronRight, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(
                Modifier
                    .defaultMinSize(minHeight = 40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onCrumb(i) }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    c,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun ViewToggle(view: FilesView, onChange: (FilesView) -> Unit) {
    IconButton(
        onClick = { onChange(if (view == FilesView.Grid) FilesView.List else FilesView.Grid) },
        modifier = Modifier.size(48.dp),
    ) {
        Icon(
            if (view == FilesView.Grid) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.GridView,
            stringResource(if (view == FilesView.Grid) R.string.files_list_view else R.string.files_grid_view),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/* ------------------------------ Entries ------------------------------ */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EntriesPane(state: FilesUiState, a: FilesActions, modifier: Modifier, showColumns: Boolean) {
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = a::refresh,
        modifier = modifier,
    ) {
        when (val s = state.entries) {
            UiState.Loading -> Column(
                Modifier.padding(top = 12.dp).fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                repeat(10) {
                    Box(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = FarSpacing.screenPadding).clip(RoundedCornerShape(12.dp)).skeleton())
                }
            }
            is UiState.Failure -> ErrorCard(s.error, Modifier.align(Alignment.Center))
            is UiState.Empty -> if (s.reason == EmptyReason.NoResults) {
                EmptyState(
                    Icons.Filled.Search,
                    stringResource(R.string.files_no_match_title),
                    stringResource(R.string.files_no_match_body, state.searchQuery),
                    primary = ErrorAction(stringResource(R.string.files_clear_search), true) { a.setSearch("") },
                )
            } else {
                EmptyState(
                    Icons.Filled.Folder,
                    stringResource(R.string.files_empty_title),
                    stringResource(R.string.files_empty_body),
                    illustrationRes = R.drawable.img_empty_files,
                )
            }
            is UiState.Content -> {
                val list = s.data
                val bottomPad = navBottom + FarSpacing.bottomDockClearance + if (state.selection.isNotEmpty()) 56.dp else 0.dp
                if (state.view == FilesView.List) {
                    LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = bottomPad)) {
                        if (showColumns) item(key = "header") { ColumnHeader(state, a) }
                        items(list, key = { it.id }) { e -> EntryRow(e, e.id in state.selection, a) }
                    }
                } else {
                    LazyVerticalGrid(
                        GridCells.Adaptive(112.dp),
                        contentPadding = PaddingValues(start = FarSpacing.screenPadding, end = FarSpacing.screenPadding, top = 8.dp, bottom = bottomPad),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(list, key = { it.id }) { e -> EntryTile(e, e.id in state.selection, a) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnHeader(state: FilesUiState, a: FilesActions) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        listOf(SortColumn.Name to 4f, SortColumn.Size to 1.2f, SortColumn.Type to 1.5f, SortColumn.Modified to 2f).forEach { (c, w) ->
            val active = state.sort == c
            Text(
                c.name + if (active) (if (state.ascending) " ▲" else " ▼") else "",
                Modifier.weight(w).defaultMinSize(minHeight = 40.dp).clickable { a.sortBy(c) }.padding(vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryRow(e: FileEntry, selected: Boolean, a: FilesActions) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .background(if (selected) MaterialTheme.colorScheme.primary.copy(0.14f) else Color.Transparent)
                .combinedClickable(onClick = { a.openEntry(e) }, onLongClick = { menu = true })
                .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FileIcon(e, 36.dp)
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            e.name,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (e.isStarred) {
                            Icon(
                                Icons.Filled.Star,
                                stringResource(R.string.files_star),
                                Modifier.size(14.dp),
                                tint = LocalSemanticColors.current.warning,
                            )
                        }
                    }
                    val meta = buildString {
                        e.subtitlePath?.let {
                            append(it)
                            append(" · ")
                        }
                        append(e.sizeBytes?.let(::humanSize) ?: e.typeLabel)
                        e.modifiedLabel?.let {
                            append(" · ")
                            append(it)
                        }
                    }
                    Text(
                        meta,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Box {
                IconButton(
                    onClick = { menu = true },
                    modifier = Modifier.size(48.dp).testTag("file_more_${e.id}"),
                ) {
                    Icon(
                        Icons.Filled.MoreVert,
                        stringResource(R.string.files_more_options, e.name),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                EntryMenu(menu, { menu = false }, e, a)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryTile(e: FileEntry, selected: Boolean, a: FilesActions) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (selected) MaterialTheme.colorScheme.primary.copy(0.14f) else Color.Transparent)
                .combinedClickable(onClick = { a.openEntry(e) }, onLongClick = { menu = true })
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.fillMaxWidth().defaultMinSize(minHeight = 78.dp)) {
                Box(Modifier.align(Alignment.BottomCenter).padding(top = 22.dp, bottom = 4.dp)) {
                    FileIcon(e, 52.dp)
                }
                IconButton(
                    onClick = { menu = true },
                    modifier = Modifier.align(Alignment.TopEnd).size(48.dp),
                ) {
                    Icon(
                        Icons.Filled.MoreVert,
                        stringResource(R.string.files_more_options, e.name),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Text(
                e.name,
                Modifier.padding(top = 4.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        EntryMenu(menu, { menu = false }, e, a)
    }
}

@Composable
private fun EntryMenu(open: Boolean, dismiss: () -> Unit, e: FileEntry, a: FilesActions) {
    val isZip = !e.isDirectory && (e.mime == "application/zip" || e.mime == "application/x-zip-compressed" || e.name.endsWith(".zip", ignoreCase = true))
    DropdownMenu(expanded = open, onDismissRequest = dismiss) {
        val entries = buildList {
            add(Triple(stringResource(R.string.action_open), "open", true))
            add(Triple(stringResource(R.string.action_share), "share", !e.isDirectory))
            add(Triple(stringResource(R.string.action_copy), "copy", true))
            add(Triple(stringResource(R.string.action_move), "move", e.canMove))
            add(Triple(stringResource(R.string.action_rename), "rename", e.canRename))
            add(Triple(stringResource(if (e.isStarred) R.string.files_unstar else R.string.files_star), "star", true))
            if (isZip) add(Triple(stringResource(R.string.files_extract_zip), "extract", true))
            add(Triple(stringResource(R.string.files_properties), "properties", true))
            add(Triple(stringResource(R.string.action_delete), "delete", e.canDelete))
        }
        entries.forEach { (label, key, enabled) ->
            DropdownMenuItem(
                text = { Text(label, color = if (key == "delete") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) },
                enabled = enabled,
                onClick = { dismiss(); a.contextAction(e, key) },
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.files_select), color = MaterialTheme.colorScheme.onSurface) },
            onClick = { dismiss(); a.toggleSelect(e) },
        )
    }
}

@Composable
private fun FileIcon(e: FileEntry, size: androidx.compose.ui.unit.Dp = 28.dp) {
    val isThumbMedia = !e.isDirectory && e.contentUri != null &&
        (e.mime?.startsWith("image/") == true || e.mime?.startsWith("video/") == true)
    if (isThumbMedia) {
        val ctx = LocalContext.current
        val req = remember(e.contentUri) {
            ImageRequest.Builder(ctx)
                .data(e.contentUri)
                .size(160)
                .crossfade(false)
                .build()
        }
        AsyncImage(
            model = req,
            contentDescription = e.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(RoundedCornerShape(8.dp)),
        )
        return
    }
    val semantic = LocalSemanticColors.current
    val (icon, tint) = when {
        e.isDirectory -> Icons.Filled.Folder to MaterialTheme.colorScheme.primary
        e.mime?.startsWith("image/") == true -> Icons.Filled.Image to semantic.success
        e.mime?.startsWith("video/") == true -> Icons.Filled.Movie to MaterialTheme.colorScheme.tertiary
        e.mime == "application/zip" || e.mime == "application/x-zip-compressed" || e.name.endsWith(".zip", ignoreCase = true) ->
            Icons.Filled.FolderZip to semantic.warning
        else -> Icons.AutoMirrored.Filled.InsertDriveFile to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Icon(icon, null, Modifier.size(size), tint = tint)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaceRow(
    p: Place,
    onToggleExpose: (() -> Unit)? = null,
    onRegrant: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val glass = rememberGlass()
    val hasFooterActions = onRegrant != null || onToggleExpose != null || (onRemove != null && !p.available)
    Column(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 58.dp)
            .glass(glass, RoundedCornerShape(18.dp), GlassKind.Chip, elevated = false)
            .clickable(enabled = p.available, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("place_${p.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                p.icon,
                null,
                Modifier.size(28.dp),
                tint = if (p.available) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    p.label + if (!p.available) " (unavailable)" else "",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                p.subtitle?.let { sub ->
                    Text(
                        sub,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (p.isGrant && p.isExposedToPicker && p.available) {
                    Text(
                        stringResource(R.string.files_exposed_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                p.usedFraction?.let { LinearProgressIndicator(progress = { it }, Modifier.fillMaxWidth().padding(top = 6.dp)) }
            }
            if (onRemove != null && p.available) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.size(48.dp).testTag("place_remove_${p.id}"),
                ) {
                    Icon(
                        Icons.Filled.Close,
                        stringResource(R.string.files_grant_remove),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            } else if (!hasFooterActions) {
                Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (hasFooterActions) {
            FlowRow(
                Modifier.fillMaxWidth().padding(start = 38.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (onRegrant != null) {
                    TextButton(
                        onClick = onRegrant,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("place_regrant_${p.id}"),
                    ) {
                        Text(stringResource(R.string.files_grant_regrant), maxLines = 1, softWrap = false)
                    }
                }
                if (onToggleExpose != null) {
                    FarFilterPill(
                        label = stringResource(if (p.isExposedToPicker) R.string.files_exposed_label else R.string.files_expose_label),
                        selected = p.isExposedToPicker,
                        onClick = onToggleExpose,
                        modifier = Modifier.testTag("place_expose_${p.id}"),
                    )
                }
                if (onRemove != null && !p.available) {
                    TextButton(
                        onClick = onRemove,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("place_remove_${p.id}"),
                    ) {
                        Text(stringResource(R.string.files_grant_remove), color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

fun humanSize(b: Long): String = when {
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> "%.1f KB".format(b / 1024.0)
    b < 1024L * 1024 * 1024 -> "%.1f MB".format(b / 1048576.0)
    else -> "%.2f GB".format(b / 1073741824.0)
}
