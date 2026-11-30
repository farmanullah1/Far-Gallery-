package com.example.debug

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.common.FarCacheManager
import com.example.core.common.FarImageSampling
import com.example.core.database.FarDatabase
import com.example.core.media.ChunkedMediaIterator
import com.example.core.media.MediaFilter
import com.example.core.media.SelectionStore
import com.example.core.media.SortKey
import com.example.ui.components.FarFilterPill
import com.example.ui.components.FarTopBar
import com.example.ui.theme.FarSpacing
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.MonoFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.system.measureTimeMillis

@Composable
fun DebugFixturesScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalSemanticColors.current

    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Ready (seed=42, 100k photos + 5k videos + 50k tree)") }
    var selectedFault by remember { mutableStateOf(LargeLibraryFixtures.FaultMode.NONE) }
    var logLines by remember { mutableStateOf<List<String>>(emptyList()) }

    fun appendLog(msg: String) {
        logLines = (listOf(msg) + logLines).take(30)
    }

    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding(),
    ) {
        FarTopBar(
            title = "Scale & Fault Fixtures (Debug)",
            onBack = onBack,
            backTestTag = "debug_fixtures_back",
        )
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = FarSpacing.screenPadding, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(semantic.elevatedSurface, RoundedCornerShape(20.dp))
                        .border(0.75.dp, semantic.cardBorder, RoundedCornerShape(20.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(status, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    Button(
                        enabled = !busy,
                        onClick = {
                            busy = true
                            status = "Seeding 100k photos + 5k videos into Room media_asset…"
                            scope.launch {
                                val db = FarDatabase.get(ctx)
                                val fake = LargeLibraryFixtures.FakeMediaDataSource(seed = 42L, photoCount = 100_000, videoCount = 5_000)
                                var seeded = 0
                                val ms = withContext(Dispatchers.IO) {
                                    measureTimeMillis {
                                        seeded = fake.seedIntoRoom(db, batchSize = 1500)
                                    }
                                }
                                status = "Seeded $seeded Room assets in ${ms}ms"
                                appendLog("Room seed: $seeded rows in ${ms}ms")
                                busy = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("debug_seed_room_105k"),
                    ) {
                        Text("Seed 100k photos + 5k videos to Room")
                    }
                    OutlinedButton(
                        enabled = !busy,
                        onClick = {
                            busy = true
                            status = "Generating 50k file tree & hostile corpus…"
                            scope.launch {
                                val root = File(ctx.filesDir, "debug_fixtures")
                                val ms = withContext(Dispatchers.IO) {
                                    measureTimeMillis {
                                        LargeLibraryFixtures.generateFileTree(File(root, "tree_50k"), entryCount = 50_000, seed = 42L)
                                        LargeLibraryFixtures.generateHostileCorpus(File(root, "hostile"), seed = 42L)
                                    }
                                }
                                status = "Generated 50k tree + hostile corpus in ${ms}ms"
                                appendLog("Hostile + 50k tree ready in ${ms}ms")
                                busy = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("debug_generate_hostile_tree"),
                    ) {
                        Text("Generate 50k tree + hostile corpus")
                    }
                    OutlinedButton(
                        enabled = !busy,
                        onClick = {
                            busy = true
                            status = "Running guardrail micro-check…"
                            scope.launch {
                                val db = FarDatabase.get(ctx)
                                val fake = LargeLibraryFixtures.FakeMediaDataSource(seed = 42L)
                                val pageMs = withContext(Dispatchers.IO) {
                                    measureTimeMillis {
                                        fake.query(MediaFilter(), SortKey.Taken, descending = true, offset = 0, limit = 120)
                                    }
                                }
                                val selStore = SelectionStore(db.selectionSessions(), scope)
                                val selMs = withContext(Dispatchers.IO) {
                                    measureTimeMillis {
                                        selStore.setAll((1L..5_500L).toList())
                                        selStore.clear()
                                    }
                                }
                                val sample20k = FarImageSampling.calculateInSampleSize(20_000, 20_000, 256, 256)
                                FarCacheManager.onTrimMemory(ctx, android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
                                val iter = ChunkedMediaIterator(fake, db.scanCheckpoints(), "debug_probe", rawChunkSize = 1000)
                                iter.resetCheckpoint()
                                val firstChunk = withContext(Dispatchers.IO) { iter.nextChunk() }
                                status = "Page=${pageMs}ms · Sel5.5k=${selMs}ms · 20kSample=$sample20k · Chunk=${firstChunk.size}"
                                appendLog(status)
                                busy = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("debug_run_guardrail_check"),
                    ) {
                        Text("Run 100k & 5k-selection guardrail check")
                    }
                }
            }

            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(semantic.elevatedSurface, RoundedCornerShape(20.dp))
                        .border(0.75.dp, semantic.cardBorder, RoundedCornerShape(20.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Unreliable Provider Fault Injector", style = MaterialTheme.typography.titleMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(LargeLibraryFixtures.FaultMode.entries) { mode ->
                            FarFilterPill(
                                label = mode.name,
                                selected = selectedFault == mode,
                                onClick = { selectedFault = mode },
                                modifier = Modifier.testTag("debug_fault_${mode.name.lowercase()}"),
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            enabled = !busy,
                            onClick = {
                                busy = true
                                scope.launch {
                                    val unreliable = LargeLibraryFixtures.UnreliableMediaDataSource(
                                        delegate = LargeLibraryFixtures.FakeMediaDataSource(photoCount = 1200, videoCount = 0),
                                        faultMode = selectedFault,
                                        failAfterItems = 500,
                                        hangDelayMs = 250L,
                                    )
                                    val res = withContext(Dispatchers.IO) {
                                        runCatching { unreliable.query(MediaFilter(), SortKey.Taken, true, 500, 120) }
                                    }
                                    val msg = res.fold(
                                        onSuccess = { "Probe(${selectedFault.name}) returned ${it.size} rows" },
                                        onFailure = { "Probe(${selectedFault.name}) caught ${it.javaClass.simpleName}: ${it.message}" },
                                    )
                                    status = msg
                                    appendLog(msg)
                                    busy = false
                                }
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("debug_probe_fault"),
                        ) {
                            Text("Probe fault mode")
                        }
                    }
                }
            }

            items(logLines) { line ->
                Text(
                    line,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFont),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
