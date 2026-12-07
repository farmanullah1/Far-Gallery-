package com.example.feature.settings

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.fragment.app.FragmentActivity
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import com.example.R
import com.example.app.DefaultApps
import com.example.app.DefaultRole
import com.example.app.DefaultStatus
import com.example.app.copyPlainTextToClipboard
import com.example.core.common.AppLockAuthenticator
import com.example.core.common.AppLockStateHolder
import com.example.core.common.AppLockTimeout
import com.example.core.common.FarResult
import com.example.core.common.LocalDiagnostics
import com.example.core.common.userTitle
import com.example.core.database.DbRecoveryEngine
import com.example.core.database.DbRecoveryPhase
import com.example.core.database.DbRecoveryStateBus
import com.example.core.database.RecoveryReport
import com.example.core.database.OperationRecord
import com.example.core.database.QuarantineItemEntity
import com.example.core.integration.simservice.SimServiceStatusSnapshot
import com.example.core.integration.simservice.UnavailableSimServiceGateway
import com.example.feature.connections.ConnectionsSummaryCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.feature.albums.AlbumSort
import com.example.ui.components.FarFilterPill
import com.example.ui.components.FarTopBar
import com.example.ui.feedback.EmptyState
import com.example.ui.feedback.ErrorAction
import com.example.ui.glass.EditorialGlassCard
import com.example.ui.glass.GlassKind
import com.example.ui.glass.editorialBackdrop
import com.example.ui.glass.rememberGlass
import com.example.ui.theme.FarPalette
import com.example.ui.theme.FarSpacing
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.MonoFont
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.text.DateFormat
import java.util.Date

import kotlinx.coroutines.flow.first

private val Context.store by preferencesDataStore(
    name = "far_settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

private val Context.videoPosStore by preferencesDataStore(
    name = "far_video_positions",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class VideoPositionStore(private val ctx: Context) {
    private val key = stringPreferencesKey("positions_json")

    suspend fun get(uri: String): Long? {
        val res = com.example.core.common.farCatching {
            val raw = ctx.videoPosStore.data.catch { emit(emptyPreferences()) }.first()[key] ?: return null
            val obj = org.json.JSONObject(raw)
            if (obj.has(uri)) obj.optLong(uri).takeIf { it > 1000L } else null
        }
        return (res as? FarResult.Ok)?.value
    }

    suspend fun save(uri: String, positionMs: Long) {
        if (positionMs < 1000L) return
        com.example.core.common.farCatching {
            ctx.videoPosStore.edit { p ->
                val obj = p[key]?.let { runCatching { org.json.JSONObject(it) }.getOrNull() } ?: org.json.JSONObject()
                obj.put(uri, positionMs)
                if (obj.length() > 100) {
                    val keys = obj.keys()
                    if (keys.hasNext()) obj.remove(keys.next())
                }
                p[key] = obj.toString()
            }
        }
    }

    suspend fun clear() {
        com.example.core.common.farCatching { ctx.videoPosStore.edit { it.clear() } }
    }
}

enum class AppLanguage(val tag: String, val labelRes: Int) {
    System("", R.string.language_system),
    English("en", R.string.language_en),
    Urdu("ur", R.string.language_ur),
}

@androidx.compose.runtime.Immutable
data class PinnedFolderShortcut(
    val id: String,
    val treeUri: String,
    val docId: String,
    val label: String,
)

data class FarSettings(
    val theme: ThemeMode = ThemeMode.System,
    val accentIndex: Int = 0,
    val dynamicColor: Boolean = false,
    val reduceMotion: Boolean = false,
    val reduceTransparency: Boolean = false,
    val haptics: Boolean = true,
    val gridColumns: Int = 3,
    val onboardingDone: Boolean = false,
    val trashDays: Int = 30,
    val resumeVideo: Boolean = true,
    val stripLocationOnShare: Boolean = true,
    val volumeKeyShutter: Boolean = true,
    val mirrorSelfie: Boolean = true,
    val cameraGrid: Boolean = false,
    val ocrEnabled: Boolean = true,
    val memoriesEnabled: Boolean = true,
    val languageTag: String = "",
    val albumSort: AlbumSort = AlbumSort.Pinned,
    val pinnedFolders: List<PinnedFolderShortcut> = emptyList(),
    val diskCacheMb: Int = com.example.core.common.FarCacheManager.DEFAULT_DISK_CACHE_MB,
    val appLockEnabled: Boolean = false,
    val appLockTimeoutSec: Int = AppLockTimeout.Immediate.seconds,
    val lockHideRecents: Boolean = true,
)

class SettingsStore(private val ctx: Context) {
    private object K {
        val theme = stringPreferencesKey("theme")
        val accent = intPreferencesKey("accent")
        val dyn = booleanPreferencesKey("dyn")
        val rm = booleanPreferencesKey("rm")
        val rt = booleanPreferencesKey("rt")
        val hap = booleanPreferencesKey("hap")
        val cols = intPreferencesKey("cols")
        val onb = booleanPreferencesKey("onb")
        val trash = intPreferencesKey("trash")
        val resume = booleanPreferencesKey("resume")
        val strip = booleanPreferencesKey("strip")
        val vol = booleanPreferencesKey("vol")
        val mirror = booleanPreferencesKey("mirror")
        val grid = booleanPreferencesKey("grid")
        val ocr = booleanPreferencesKey("ocr")
        val mem = booleanPreferencesKey("mem")
        val lang = stringPreferencesKey("lang")
        val albumSort = stringPreferencesKey("albumSort")
        val pinnedFolders = stringPreferencesKey("pinnedFolders")
        val diskCacheMb = intPreferencesKey("diskCacheMb")
        val appLockEnabled = booleanPreferencesKey("appLockEnabled")
        val appLockTimeoutSec = intPreferencesKey("appLockTimeoutSec")
        val lockHideRecents = booleanPreferencesKey("lockHideRecents")
    }

    val flow: Flow<FarSettings> = ctx.store.data
        .catch { err ->
            LocalDiagnostics.recordEvent(ctx, "FG-PREFS", "settings_read", err.javaClass.simpleName)
            emit(emptyPreferences())
        }
        .map { p -> runCatching { read(p) }.getOrDefault(FarSettings()) }

    suspend fun update(t: (FarSettings) -> FarSettings) {
        when (
            val res = com.example.core.common.farCatching {
                ctx.store.edit { p: MutablePreferences ->
                    val s = t(read(p))
                    p[K.theme] = s.theme.name
                    p[K.accent] = s.accentIndex
                    p[K.dyn] = s.dynamicColor
                    p[K.rm] = s.reduceMotion
                    p[K.rt] = s.reduceTransparency
                    p[K.hap] = s.haptics
                    p[K.cols] = s.gridColumns
                    p[K.onb] = s.onboardingDone
                    p[K.trash] = s.trashDays
                    p[K.resume] = s.resumeVideo
                    p[K.strip] = s.stripLocationOnShare
                    p[K.vol] = s.volumeKeyShutter
                    p[K.mirror] = s.mirrorSelfie
                    p[K.grid] = s.cameraGrid
                    p[K.ocr] = s.ocrEnabled
                    p[K.mem] = s.memoriesEnabled
                    p[K.lang] = s.languageTag
                    p[K.albumSort] = s.albumSort.name
                    p[K.pinnedFolders] = encodePinned(s.pinnedFolders)
                    p[K.diskCacheMb] = com.example.core.common.FarCacheManager.sanitizeDiskCacheMb(s.diskCacheMb)
                    p[K.appLockEnabled] = s.appLockEnabled
                    p[K.appLockTimeoutSec] = s.appLockTimeoutSec
                    p[K.lockHideRecents] = s.lockHideRecents
                }
            }
        ) {
            is FarResult.Ok -> Unit
            is FarResult.Err -> LocalDiagnostics.recordEvent(ctx, res.error.code, "settings_save", res.error.userTitle())
        }
    }

    private fun read(p: Preferences) = FarSettings(
        theme = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.System,
        accentIndex = p[K.accent] ?: 0,
        dynamicColor = p[K.dyn] ?: false,
        reduceMotion = p[K.rm] ?: false,
        reduceTransparency = p[K.rt] ?: false,
        haptics = p[K.hap] ?: true,
        gridColumns = p[K.cols] ?: 3,
        onboardingDone = p[K.onb] ?: false,
        trashDays = p[K.trash] ?: 30,
        resumeVideo = p[K.resume] ?: true,
        stripLocationOnShare = p[K.strip] ?: true,
        volumeKeyShutter = p[K.vol] ?: true,
        mirrorSelfie = p[K.mirror] ?: true,
        cameraGrid = p[K.grid] ?: false,
        ocrEnabled = p[K.ocr] ?: true,
        memoriesEnabled = p[K.mem] ?: true,
        languageTag = p[K.lang] ?: "",
        albumSort = p[K.albumSort]?.let { runCatching { AlbumSort.valueOf(it) }.getOrNull() } ?: AlbumSort.Pinned,
        pinnedFolders = decodePinned(p[K.pinnedFolders]),
        diskCacheMb = com.example.core.common.FarCacheManager.sanitizeDiskCacheMb(
            p[K.diskCacheMb] ?: com.example.core.common.FarCacheManager.DEFAULT_DISK_CACHE_MB
        ),
        appLockEnabled = p[K.appLockEnabled] ?: false,
        appLockTimeoutSec = p[K.appLockTimeoutSec] ?: AppLockTimeout.Immediate.seconds,
        lockHideRecents = p[K.lockHideRecents] ?: true,
    )

    private fun encodePinned(list: List<PinnedFolderShortcut>): String {
        val arr = org.json.JSONArray()
        list.forEach { item ->
            arr.put(
                org.json.JSONObject().apply {
                    put("id", item.id)
                    put("tree", item.treeUri)
                    put("doc", item.docId)
                    put("label", item.label)
                }
            )
        }
        return arr.toString()
    }

    private fun decodePinned(raw: String?): List<PinnedFolderShortcut> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    val tree = o.optString("tree")
                    val doc = o.optString("doc")
                    val label = o.optString("label")
                    if (id.isNotBlank() && tree.isNotBlank() && doc.isNotBlank() && label.isNotBlank()) {
                        add(PinnedFolderShortcut(id, tree, doc, label))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    s: FarSettings,
    ocrCount: Int,
    safeMode: Boolean,
    onLeaveSafeMode: () -> Unit,
    onChange: ((FarSettings) -> FarSettings) -> Unit,
    onOpenSystemDefaults: () -> Unit,
    onOpenAppDefaults: () -> Unit = {},
    onFixDefault: (DefaultRole, DefaultStatus) -> Unit,
    onClearCache: () -> Unit,
    onDeleteOcrIndex: () -> Unit,
    onManageAccess: () -> Unit,
    onOpenStorage: () -> Unit = {},
    onExportMetadataBackup: () -> Unit = {},
    onImportMetadataBackup: () -> Unit = {},
    quarantineItems: List<QuarantineItemEntity> = emptyList(),
    onDismissQuarantine: (String) -> Unit = {},
    onClearQuarantine: () -> Unit = {},
    recentOperations: List<OperationRecord> = emptyList(),
    onDismissOperation: (String) -> Unit = {},
    onClearOperations: () -> Unit = {},
    onOpenOperations: () -> Unit = {},
    simSnapshot: SimServiceStatusSnapshot = UnavailableSimServiceGateway.inspectStatus(),
    onOpenConnections: () -> Unit = {},
    errorLogOpenCount: Int = 0,
    errorLogCrashCount: Int = 0,
    onOpenErrorLog: () -> Unit = {},
    onBackupMediaToFolder: () -> Unit = {},
    onOpenDebugTools: (() -> Unit)? = null,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val semantic = LocalSemanticColors.current
    var diagRefresh by remember { mutableIntStateOf(0) }
    var defaultsRefreshTick by remember { mutableIntStateOf(0) }
    var diagStatus by remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    var diagPreviewText by remember { mutableStateOf<String?>(null) }
    var settingsQuery by remember { mutableStateOf("") }
    var appLockStatus by remember { mutableStateOf<String?>(null) }
    var appLockNoCredential by remember { mutableStateOf(false) }
    var lastCrash by remember { mutableStateOf<String?>(null) }
    var lastDbRecovery by remember { mutableStateOf<RecoveryReport?>(null) }
    var diagEvents by remember { mutableStateOf<List<String>>(emptyList()) }
    var defaultStatuses by remember {
        mutableStateOf<Map<DefaultRole, DefaultStatus>>(emptyMap())
    }
    LaunchedEffect(ctx, diagRefresh) {
        val (crash, dbReport, events) = withContext(Dispatchers.IO) {
            Triple(
                LocalDiagnostics.readLastCrash(ctx),
                DbRecoveryEngine.loadLastReport(ctx),
                LocalDiagnostics.readEvents(ctx),
            )
        }
        lastCrash = crash
        lastDbRecovery = dbReport
        diagEvents = events
    }
    LaunchedEffect(ctx, defaultsRefreshTick) {
        defaultStatuses = withContext(Dispatchers.IO) {
            DefaultRole.entries.associateWith { role -> DefaultApps.status(ctx, role) }
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                defaultsRefreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    BackHandler(onBack = onBack)

    val q = settingsQuery.trim().lowercase()
    fun matchesSetting(vararg keywords: String): Boolean {
        if (q.isEmpty()) return true
        return keywords.any { it.contains(q, ignoreCase = true) }
    }

    val showRecovery = (safeMode || lastCrash != null) && matchesSetting("recovery", "safe mode", "crash")
    val showDefaults = matchesSetting("default", "gallery", "photos", "videos", "camera", "viewer")
    val showAppearance = matchesSetting("appearance", "theme", "dark", "light", "amoled", "contrast", "accent", "color", "colour", "material you", "motion", "transparency", "haptic")
    val showLanguage = matchesSetting("language", "english", "urdu", "rtl", "locale")
    val showPhotos = matchesSetting("photos", "memories", "resume", "video", "exif", "gps", "strip", "access")
    val showCamera = matchesSetting("camera", "grid", "level", "mirror", "selfie", "volume", "shutter")
    val showPrivacy = matchesSetting("privacy", "data", "ocr", "text", "app lock", "lock", "biometric", "fingerprint", "security", "hidden", "storage", "backup", "export", "import", "cache", "export library data")
    val showConnections = matchesSetting("connections", "sim", "sim service", "vault-secure-app", "companion", "handoff")
    val showActivity = matchesSetting("activity", "history", "operations", "batch", "resize", "rename", "collage", "pdf", "transfer")
    val showDiagnostics = matchesSetting("diagnostics", "error", "error log", "bug", "stack", "recovery", "logs", "crash", "report", "database")
    val showQuarantine = quarantineItems.isNotEmpty() && matchesSetting("quarantine", "unreadable", "corrupt", "skip")
    val showAbout = matchesSetting("about", "offline", "privacy", "app lock", "internet", "version")
    val anyVisible = showRecovery || showDefaults || showAppearance || showLanguage || showPhotos ||
        showCamera || showPrivacy || showConnections || showActivity || showDiagnostics || showQuarantine || showAbout

    Column(
        modifier
            .fillMaxSize()
            .editorialBackdrop()
            .navigationBarsPadding()
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FarTopBar(
            title = stringResource(R.string.settings_title),
            onBack = onBack,
            backTestTag = "settings_back_button",
        )
        OutlinedTextField(
            value = settingsQuery,
            onValueChange = { settingsQuery = it },
            placeholder = { Text(stringResource(R.string.settings_search_hint)) },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                if (settingsQuery.isNotEmpty()) {
                    IconButton(onClick = { settingsQuery = "" }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Filled.Close, stringResource(R.string.files_clear_search))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .padding(horizontal = FarSpacing.screenPadding, vertical = 6.dp)
                .testTag("settings_search_input"),
        )
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .testTag("settings_list"),
            contentPadding = PaddingValues(horizontal = FarSpacing.screenPadding, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        if (!anyVisible) {
            item {
                EmptyState(
                    icon = Icons.Filled.Search,
                    title = stringResource(R.string.settings_search_empty_title),
                    body = stringResource(R.string.settings_search_empty_body, settingsQuery.trim()),
                    primary = ErrorAction(stringResource(R.string.files_clear_search), true) { settingsQuery = "" },
                )
            }
        }

        if (showRecovery) {
            item {
                Section("Recovery note") {
                    if (safeMode) {
                        Text(
                            "Far Gallery started in safe mode after repeated startup crashes. Background indexing is paused.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        TextButton(onClick = onLeaveSafeMode, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("Exit safe mode") }
                    }
                    lastCrash?.let {
                        Text(
                            "Last crash log (local only): $it",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(
                            onClick = {
                                LocalDiagnostics.dismissLastCrash(ctx)
                                diagRefresh++
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) { Text("Dismiss note") }
                    }
                }
            }
        }

        if (showDefaults) {
        item {
            Section(stringResource(R.string.settings_defaults)) {
                Text(
                    stringResource(R.string.settings_defaults_guide),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                DefaultRole.entries.forEach { role ->
                    val st = defaultStatuses[role] ?: DefaultStatus.AskEveryTime
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("settings_default_role_${role.name.lowercase()}")
                            .clickable { onFixDefault(role, st) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(role.label, color = MaterialTheme.colorScheme.onSurface)
                            Text(role.hint, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            when (st) {
                                DefaultStatus.Mine -> stringResource(R.string.settings_default_status_mine)
                                DefaultStatus.AskEveryTime -> stringResource(R.string.settings_default_status_ask)
                                is DefaultStatus.Other -> st.label
                                DefaultStatus.NoHandler -> stringResource(R.string.settings_default_status_unavailable)
                            },
                            color = if (st == DefaultStatus.Mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                SettingsActionRow(
                    label = stringResource(R.string.settings_open_app_defaults),
                    icon = Icons.Filled.Tune,
                    onClick = onOpenAppDefaults,
                    modifier = Modifier.testTag("settings_open_app_defaults"),
                )
                SettingsActionRow(
                    label = stringResource(R.string.settings_open_system_defaults),
                    icon = Icons.Filled.Tune,
                    onClick = onOpenSystemDefaults,
                    modifier = Modifier.testTag("settings_open_system_defaults"),
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .padding(12.dp)
                        .testTag("settings_oem_limits_card"),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        stringResource(R.string.settings_oem_limits_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        stringResource(R.string.settings_oem_limits_body),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        }

        if (showAppearance) {
        item {
            Section(stringResource(R.string.settings_appearance)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(ThemeMode.entries, key = { _, m -> m.name }) { _, m ->
                        FarFilterPill(
                            label = stringResource(m.labelRes()),
                            selected = s.theme == m,
                            onClick = { onChange { it.copy(theme = m) } },
                            modifier = Modifier.testTag("theme_${m.name.lowercase()}"),
                        )
                    }
                }
                Text("Accent", color = MaterialTheme.colorScheme.onSurface)
                androidx.compose.foundation.layout.FlowRow(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FarPalette.curated.forEachIndexed { idx, col ->
                        val active = s.accentIndex == idx && !s.dynamicColor
                        Box(
                            Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { onChange { it.copy(accentIndex = idx, dynamicColor = false) } }
                                .testTag("accent_$idx"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(col)
                                    .then(if (active) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (active) Icon(Icons.Filled.Check, "Selected accent", Modifier.size(16.dp), tint = Color.White)
                            }
                        }
                    }
                }
                Toggle("Use system colours (Material You)", s.dynamicColor) { v -> onChange { it.copy(dynamicColor = v) } }
                Toggle("Reduce motion", s.reduceMotion) { v -> onChange { it.copy(reduceMotion = v) } }
                Toggle("Reduce transparency (opaque bars)", s.reduceTransparency) { v -> onChange { it.copy(reduceTransparency = v) } }
                Toggle("Haptic feedback", s.haptics) { v -> onChange { it.copy(haptics = v) } }
            }
        }
        }

        if (showLanguage) {
        item {
            Section(stringResource(R.string.settings_language)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(AppLanguage.entries, key = { _, lang -> lang.name }) { _, lang ->
                        FarFilterPill(
                            label = stringResource(lang.labelRes),
                            selected = s.languageTag == lang.tag,
                            onClick = {
                                onChange { it.copy(languageTag = lang.tag) }
                                val list = if (lang.tag.isEmpty()) LocaleListCompat.getEmptyLocaleList()
                                else LocaleListCompat.forLanguageTags(lang.tag)
                                AppCompatDelegate.setApplicationLocales(list)
                            },
                            modifier = Modifier.testTag("lang_${lang.name.lowercase()}"),
                        )
                    }
                }
            }
        }
        }

        if (showPhotos) {
        item {
            Section(stringResource(R.string.settings_photos)) {
                Toggle("Memories (On this day)", s.memoriesEnabled) { v -> onChange { it.copy(memoriesEnabled = v) } }
                Toggle("Resume videos where you left off", s.resumeVideo) { v -> onChange { it.copy(resumeVideo = v) } }
                Toggle("Strip GPS & EXIF on shares and edits", s.stripLocationOnShare) { v -> onChange { it.copy(stripLocationOnShare = v) } }
                SettingsActionRow(
                    label = "Review photo access",
                    icon = Icons.Filled.PhotoLibrary,
                    onClick = onManageAccess,
                )
            }
        }
        }

        if (showCamera) {
        item {
            Section(stringResource(R.string.settings_camera)) {
                Toggle("Grid and level", s.cameraGrid) { v -> onChange { it.copy(cameraGrid = v) } }
                Toggle("Mirror front camera", s.mirrorSelfie) { v -> onChange { it.copy(mirrorSelfie = v) } }
                Toggle("Volume keys take a photo", s.volumeKeyShutter) { v -> onChange { it.copy(volumeKeyShutter = v) } }
            }
        }
        }

        if (showPrivacy) {
        item {
            Section(stringResource(R.string.settings_privacy_data)) {
                Toggle(
                    label = stringResource(R.string.settings_app_lock_toggle),
                    value = s.appLockEnabled,
                    switchModifier = Modifier.testTag("settings_app_lock_toggle"),
                ) { targetEnabled ->
                    val hostActivity = ctx as? FragmentActivity
                    if (hostActivity == null) {
                        appLockStatus = ctx.getString(R.string.app_lock_unavailable)
                    } else {
                        val title = ctx.getString(
                            if (targetEnabled) R.string.app_lock_enable_title else R.string.app_lock_disable_title
                        )
                        val subtitle = ctx.getString(
                            if (targetEnabled) R.string.app_lock_enable_subtitle else R.string.app_lock_disable_subtitle
                        )
                        AppLockAuthenticator.authenticate(
                            activity = hostActivity,
                            title = title,
                            subtitle = subtitle,
                            onSuccess = {
                                appLockNoCredential = false
                                if (targetEnabled) {
                                    AppLockStateHolder.onSettingEnabled()
                                    onChange { it.copy(appLockEnabled = true) }
                                    appLockStatus = ctx.getString(R.string.settings_app_lock_enabled_msg)
                                } else {
                                    AppLockStateHolder.onSettingDisabled()
                                    onChange { it.copy(appLockEnabled = false) }
                                    appLockStatus = ctx.getString(R.string.settings_app_lock_disabled_msg)
                                }
                            },
                            onError = { _, message, noCred ->
                                appLockNoCredential = noCred
                                appLockStatus = message
                            },
                        )
                    }
                }
                Text(
                    stringResource(R.string.settings_app_lock_subtitle),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                appLockStatus?.let { statusMsg ->
                    Text(
                        statusMsg,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (appLockNoCredential) MaterialTheme.colorScheme.error else semantic.info,
                    )
                }
                if (appLockNoCredential) {
                    OutlinedButton(
                        onClick = { AppLockAuthenticator.openDeviceSecuritySettings(ctx) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text(stringResource(R.string.app_lock_open_security_settings))
                    }
                }
                if (s.appLockEnabled) {
                    Text(
                        stringResource(R.string.settings_app_lock_timeout_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(AppLockTimeout.entries, key = { _, option -> option.seconds }) { _, option ->
                            FarFilterPill(
                                label = stringResource(option.labelRes),
                                selected = s.appLockTimeoutSec == option.seconds,
                                onClick = { onChange { it.copy(appLockTimeoutSec = option.seconds) } },
                                modifier = Modifier.testTag("settings_app_lock_timeout_${option.seconds}"),
                            )
                        }
                    }
                    Toggle(
                        label = stringResource(R.string.settings_app_lock_hide_recents),
                        value = s.lockHideRecents,
                        switchModifier = Modifier.testTag("settings_app_lock_hide_recents"),
                    ) { v -> onChange { it.copy(lockHideRecents = v) } }
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .padding(12.dp)
                        .testTag("settings_privacy_dashboard"),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        stringResource(R.string.privacy_dashboard_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        if (s.appLockEnabled) stringResource(R.string.privacy_dashboard_app_lock_on)
                        else stringResource(R.string.privacy_dashboard_app_lock_off),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (s.appLockEnabled) semantic.success else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        if (s.stripLocationOnShare) stringResource(R.string.privacy_dashboard_exif_on)
                        else stringResource(R.string.privacy_dashboard_exif_off),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (s.stripLocationOnShare) semantic.success else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(R.string.privacy_dashboard_ocr_indexed, ocrCount) +
                            " · " +
                            stringResource(R.string.privacy_dashboard_quarantine_count, quarantineItems.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    stringResource(R.string.settings_hidden_folders_note),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Toggle("Find text in photos (on-device OCR)", s.ocrEnabled) { v -> onChange { it.copy(ocrEnabled = v) } }
                Text(
                    "$ocrCount photos currently indexed offline in Room.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SettingsActionRow(
                    label = "Storage breakdown & large files",
                    icon = Icons.Filled.CleaningServices,
                    onClick = onOpenStorage,
                )
                SettingsActionRow(
                    label = stringResource(R.string.settings_media_backup_button),
                    icon = Icons.Filled.Folder,
                    onClick = onBackupMediaToFolder,
                    modifier = Modifier.testTag("settings_media_backup_button"),
                )
                SettingsActionRow(
                    label = stringResource(R.string.settings_backup_export),
                    icon = Icons.Filled.Download,
                    onClick = onExportMetadataBackup,
                    modifier = Modifier.testTag("settings_export_backup"),
                )
                SettingsActionRow(
                    label = stringResource(R.string.settings_backup_import),
                    icon = Icons.Filled.Upload,
                    onClick = onImportMetadataBackup,
                    modifier = Modifier.testTag("settings_import_backup"),
                )
                SettingsActionRow(
                    label = "Delete text index",
                    icon = Icons.Filled.DeleteOutline,
                    onClick = onDeleteOcrIndex,
                    destructive = true,
                )
                Text(
                    stringResource(R.string.settings_disk_cache_limit),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(com.example.core.common.FarCacheManager.DISK_CACHE_OPTIONS_MB, key = { _, sizeMb -> sizeMb }) { _, sizeMb ->
                        FarFilterPill(
                            label = stringResource(R.string.settings_disk_cache_value, sizeMb),
                            selected = s.diskCacheMb == sizeMb,
                            onClick = { onChange { it.copy(diskCacheMb = sizeMb) } },
                            modifier = Modifier.testTag("settings_disk_cache_$sizeMb"),
                        )
                    }
                }
                SettingsActionRow(
                    label = "Clear thumbnail cache (your photos are not deleted)",
                    icon = Icons.Filled.DeleteOutline,
                    onClick = onClearCache,
                )
            }
        }
        }

        if (showConnections) {
            item {
                Section(stringResource(R.string.connections_title)) {
                    ConnectionsSummaryCard(
                        snapshot = simSnapshot,
                        onOpenDetails = onOpenConnections,
                    )
                }
            }
        }

        if (showActivity) {
            item {
                Section(stringResource(R.string.settings_activity_title)) {
                    if (recentOperations.isEmpty()) {
                        Text(
                            stringResource(R.string.settings_activity_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
                        recentOperations.take(5).forEach { op ->
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "${op.type} · ${op.status}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = when (op.status) {
                                            "Completed" -> semantic.success
                                            "Failed", "Interrupted" -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${op.done}/${op.total} · ${fmt.format(Date(op.updatedAt))}" +
                                            (op.errorCode?.let { " · $it" } ?: ""),
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                TextButton(
                                    onClick = { onDismissOperation(op.id) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                ) { Text(stringResource(R.string.action_dismiss)) }
                            }
                        }
                        androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            TextButton(
                                onClick = onOpenOperations,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("settings_view_all_operations"),
                            ) { Text(stringResource(R.string.operations_view_all, recentOperations.size), maxLines = 1, softWrap = false) }
                            TextButton(
                                onClick = onClearOperations,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("settings_clear_activity"),
                            ) { Text(stringResource(R.string.settings_activity_clear), maxLines = 1, softWrap = false) }
                        }
                    }
                }
            }
        }

        if (showDiagnostics) {
        item {
            Section(stringResource(R.string.settings_diagnostics)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .clickable(onClick = onOpenErrorLog)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("settings_open_error_log"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            stringResource(R.string.error_log_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            stringResource(R.string.error_log_summary_badge, errorLogOpenCount, errorLogCrashCount),
                            style = MaterialTheme.typography.labelMedium,
                            color = when {
                                errorLogCrashCount > 0 -> MaterialTheme.colorScheme.error
                                errorLogOpenCount > 0 -> semantic.warning
                                else -> semantic.success
                            },
                        )
                    }
                    Text(
                        stringResource(R.string.error_log_open_button),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (diagEvents.isEmpty() && lastCrash == null) {
                    Text(
                        stringResource(R.string.diagnostics_no_events),
                        style = MaterialTheme.typography.bodyMedium,
                        color = semantic.success,
                    )
                } else {
                    diagEvents.take(8).forEach { entry ->
                        Text(
                            entry,
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                diagStatus?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = semantic.info)
                }
                val copiedLabel = stringResource(R.string.diagnostics_copied)
                val clearedLabel = stringResource(R.string.diagnostics_cleared)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            scope.launch {
                                diagPreviewText = withContext(Dispatchers.IO) { LocalDiagnostics.buildReport(ctx) }
                            }
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("settings_preview_diagnostics"),
                    ) { Text(stringResource(R.string.diagnostics_preview)) }
                    TextButton(
                        onClick = {
                            scope.launch {
                                val report = withContext(Dispatchers.IO) { LocalDiagnostics.buildReport(ctx) }
                                copyPlainTextToClipboard(ctx, "Far Diagnostics", report)
                                diagStatus = copiedLabel
                            }
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("settings_copy_diagnostics"),
                    ) { Text(stringResource(R.string.diagnostics_copy_report)) }
                    TextButton(
                        onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) { LocalDiagnostics.clearAll(ctx) }
                                diagRefresh++
                                diagStatus = clearedLabel
                            }
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("settings_clear_diagnostics"),
                    ) { Text(stringResource(R.string.diagnostics_clear_logs)) }
                }
                lastDbRecovery?.let { report ->
                    TextButton(
                        onClick = { DbRecoveryStateBus.publish(DbRecoveryPhase.Completed(report)) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("settings_view_db_recovery_report"),
                    ) { Text(stringResource(R.string.settings_recovery_report_button)) }
                }
                if (onOpenDebugTools != null) {
                    TextButton(
                        onClick = onOpenDebugTools,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("settings_open_debug_fixtures"),
                    ) { Text(stringResource(R.string.settings_debug_fixtures_button)) }
                }
            }
        }
        }

        if (showQuarantine) {
            item {
                Section(stringResource(R.string.settings_quarantine_title, quarantineItems.size)) {
                    Text(
                        stringResource(R.string.settings_quarantine_body),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    quarantineItems.take(8).forEach { qItem ->
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    qItem.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${qItem.errorCode}: ${qItem.reason}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            TextButton(
                                onClick = { onDismissQuarantine(qItem.sourceUri) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            ) { Text(stringResource(R.string.action_dismiss)) }
                        }
                    }
                    TextButton(
                        onClick = onClearQuarantine,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("settings_clear_quarantine"),
                    ) { Text(stringResource(R.string.settings_quarantine_clear)) }
                }
            }
        }

        if (showAbout) {
        item {
            Section(stringResource(R.string.settings_about)) {
                Text(
                    stringResource(R.string.about_offline_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        }
        }
    }

    diagPreviewText?.let { previewBody ->
        val savedMsg = stringResource(R.string.diagnostics_saved_local)
        val saveFailedMsg = stringResource(R.string.diagnostics_save_failed)
        AlertDialog(
            onDismissRequest = { diagPreviewText = null },
            modifier = Modifier.testTag("diagnostics_preview_dialog"),
            title = { Text(stringResource(R.string.diagnostics_preview_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.diagnostics_preview_note),
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.success,
                    )
                    Text(
                        previewBody,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 80.dp, max = 340.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            val res = withContext(Dispatchers.IO) { LocalDiagnostics.exportToDownloads(ctx) }
                            diagStatus = if (res is FarResult.Ok) savedMsg else saveFailedMsg
                            diagPreviewText = null
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("diagnostics_save_local_button"),
                ) { Text(stringResource(R.string.diagnostics_save_local)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { diagPreviewText = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_close)) }
            },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    val glass = rememberGlass()
    EditorialGlassCard(
        glass = glass,
        kind = GlassKind.Chip,
        elevated = false,
        verticalSpacing = 8.dp,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        content()
    }
}

@Composable
private fun Toggle(
    label: String,
    value: Boolean,
    switchModifier: Modifier = Modifier,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onChange(!value) }
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f).padding(end = 12.dp), color = MaterialTheme.colorScheme.onSurface)
        Switch(value, onChange, modifier = switchModifier)
    }
}

@Composable
private fun SettingsActionRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    destructive: Boolean = false,
) {
    val iconTint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, modifier = Modifier.size(20.dp), tint = iconTint)
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            Icons.Filled.ChevronRight,
            null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
