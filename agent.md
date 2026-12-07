# Far Gallery — Codebase Architecture & Engineering Reference (`agent.md`)

---

## 1. Project Overview

- **App Name:** Far Gallery (`app_name` in `app/src/main/res/values/strings.xml`, `name` in `metadata.json`; package namespace `com.example`; `applicationId = "com.aistudio.fargallery.mnpxqv"`).
  - Exposes three Android launcher entry points inside one APK: **Far Gallery** (`MainActivity`), **Far Camera** (`CameraActivity`), and **Far Files** (`FilesLauncher` `<activity-alias>` targeting `MainActivity` with `far.start_tab = "files"`).
- **One-Line Description:** Strict-offline, local-first Android media gallery, hardware-probed camera, non-destructive photo/video editor, and Storage Access Framework (SAF) file manager built with Kotlin and Jetpack Compose.
- **Long Description:** Far Gallery unifies three everyday local media workflows without accounts, cloud sync, analytics, ads, or `android.permission.INTERNET`:
  1. **Photos Library & Search (`MediaStore` + Room `far.db` v6):** Paged timeline (`Paging 3`), date zoom levels (`All`/`Years`/`Months`), user albums, smart collections, generated Memories, natural-language offline search (`SearchQueryParser`), bundled ML Kit on-device OCR (`OcrIndexWorker` + SQLite FTS4), side-by-side comparison (`CompareScreen`), live luminance/RGB histograms (`HistogramEngine`), duplicate/burst/blur triage (`Duplicates.kt`), and a Storage Analyzer + Trash manager.
  2. **Camera & Scanning (`CameraX` + `Camera2` + ML Kit Barcode):** Hardware-probed Photo, Video (`4K`/`1080p`/`720p`/`480p`), Square (`1:1`), and Multi-page Document Scan-to-PDF modes with live QR/barcode parsing, spirit level, AE/AF lock, EV slider, timed shots, burst capture, and capture-intent fulfillment.
  3. **Files & Local Storage (`SAF` + `WorkManager`):** Multi-root SAF folder browser (`DocumentOps`), read-only `DocumentsProvider` (`FarDocumentsProvider`), crash-safe queued copy/move (`FileTransferWorker`), user-directed SHA-256-verified SAF backup (`MediaBackup`), ZIP inspector/safe extractor (`SafeZip`), PDF/text/JSON/code/hex/binary previewers (`FilePreview`), non-destructive image editor (`EditorScreen`), Media3 video player/trimmer (`VideoPlayer`), whole-app biometric lock (`AppLockManager`), Room snapshot/salvage recovery (`DbRecoveryEngine`), and a local privacy-scrubbed Error Log (`ErrorLogEngine` + `ErrorLogScreen`).
- **Problem It Solves & Target Users:** Designed for Android 11+ (`minSdk = 30`) users who want a fast, privacy-respecting, airplane-mode-capable alternative to cloud-backed galleries and ad-supported file managers—where `MediaStore` and `SAF` remain sources of truth for user files, edits default to non-destructive copies, and all metadata/OCR/diagnostics stay strictly on device.
- **Current Stage:** Active late-MVP / pre-production stabilization. Core UI flows, Room v6 schema + migrations, build-time offline enforcement (`verifyNoInternetPermission`), and 21 unit/Robolectric test suites pass on the host JVM; physical-device / emulator UI and hardware soak verification remains pending (`⚠️ UNCLEAR — verify` on hardware due to headless cloud container constraints; see Section 7).

### Repo Layout at a Glance

```text
/
├── agent.md                         # This architectural reference for zero-context LLMs
├── metadata.json                    # Google AI Studio project identity ("Far Gallery")
├── build.gradle.kts                 # Root Gradle plugins (AGP, Kotlin Compose, KSP)
├── settings.gradle.kts              # Single-module project setup (include(":app"))
├── gradle.properties                # JVM heap (-Xmx4g), parallel/caching, nonTransitiveRClass
├── gradlew                          # Shell wrapper (prefers pre-installed `gradle`, falls back to JAR)
├── .env.example                     # Env note confirming strict-offline / no API keys needed
├── FAR_RULES.md                     # Hard engineering invariants (G1–G24: offline, safety, a11y)
├── FAR_DECISIONS.md                 # Owner decision log (e.g., Vault UI = OFF, App Lock = ON)
├── FAR_PROGRESS.md                  # Historical campaign milestone log
├── CAMPAIGN_AUTHORITY.md            # Authority hierarchy for specs vs codebase decisions
├── IMPLEMENTATION_STATUS.md         # Older phase tracker (partially superseded by source code)
├── README.md / README_DEV.md        # User overview & developer setup/verification commands
├── gradle/
│   └── libs.versions.toml           # Centralized dependency catalog (versions + library aliases)
├── scripts/
│   ├── build_debug.sh               # Runs `verifyNoInternetPermission` + `assembleDebug`
│   ├── test_all.sh                  # Runs `verifyNoInternetPermission` + `testDebugUnitTest`
│   └── lint.sh                      # Runs `lintDebug` + `compileReleaseKotlin`
├── docs/
│   ├── ARCHITECTURE_PROPOSAL.md     # P01 modularization & resilience proposal
│   ├── ARCHITECTURE_DECISION_SHARED_MEDIA_LIBRARY.md # Shared media contract ADR
│   ├── INCREMENT_1_3b_GUARD_LAYER.md # Notes on MediaStore read & intent guard helpers
│   ├── LICENSES.md                  # Open-source dependency & OFL font attribution table
│   └── PERF_BUDGETS.md              # 100k+5k performance targets & hostile-corpus guardrails
└── app/
    ├── build.gradle.kts             # Android app module config, dependencies & `verifyNoInternetPermission`
    ├── proguard-rules.pro           # R8/ProGuard keep rules for Room, CameraX, Media3, ML Kit
    ├── schemas/com.example.core.database.FarDatabase/ # Exported Room JSON schemas (`1.json`–`6.json`)
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml  # Strict-offline manifest, 3 launcher entries, providers, QS tile, widget
        │   ├── baseline-prof.txt    # Startup ART baseline profile rules
        │   ├── res/                 # Bundled OFL `.ttf` fonts, strings (EN + UR), adaptive icons, widget XML
        │   └── java/com/example/
        │       ├── MainActivity.kt          # `FarApplication`, `AppViewModel`, `MainActivity`, permissions
        │       ├── CameraActivity.kt        # Standalone camera activity & capture-intent host
        │       ├── app/                     # `AppNav.kt` (`NavHost`), `IntentRouter.kt`, `BatchDialogs.kt`, `LibraryDetailScreens.kt`, `LibraryStatsBridge.kt`
        │       ├── core/
        │       │   ├── common/              # `AppErrors.kt`, `SafeCalls.kt`, `ErrorLogEngine.kt`, `AppLockManager.kt`, `CacheGuardrails.kt`
        │       │   ├── database/            # `Db.kt` (`FarDatabase` v6), `DbSnapshotManager.kt`, `DbRecoveryEngine.kt`, `MetadataBackup.kt`, `ErrorLogRepository.kt`
        │       │   ├── integration/simservice/ # `SimServiceGateway.kt` + `UnavailableSimServiceGateway`
        │       │   ├── media/               # `MediaRepository.kt`, `MediaScanner.kt`, `MediaDataSource.kt`, `ChunkedMediaCursor.kt`, `SelectionStore.kt`, `BatchMediaOps.kt`, `ExifScrubber.kt`, `HistogramEngine.kt`, `OcrIndexer.kt`, `OcrWorkManager.kt`
        │       │   ├── storage/             # `DocumentOps.kt`, `FileTransferWorker.kt`, `MediaBackup.kt`, `FarDocumentsProvider.kt`
        │       │   └── vault/               # Dormant `VaultCrypto.kt` + `VaultRepository.kt` (no active UI route)
        │       ├── debug/                   # `DebugToolsBridge.kt` (interface used across debug/release)
        │       ├── feature/                 # UI & feature logic (`gallery`, `albums`, `viewer`, `video`, `editor`, `camera`, `files`, `duplicates`, `storage`, `operations`, `diagnostics`, `connections`, `settings`, `onboarding`, `recovery`)
        │       ├── shared/local/            # `MediaSources.kt`, `MediaStoreReadWrapper.kt`, `RoughlySameIntentGuard.kt`, `SourceInitialization.kt`
        │       └── ui/                      # `Theme.kt`, `FarIcons.kt`, `Glass.kt`, `GlassBottomBar.kt`, `MinimalComponents.kt`, `Feedback.kt`, `FarLogo.kt`
        ├── debug/java/com/example/debug/    # Debug fixture screen (`DebugFixturesScreen.kt`, `LargeLibraryFixtures.kt`)
        ├── release/java/com/example/debug/  # Release no-op `DebugToolsProvider`
        ├── test/java/com/example/           # 21 JUnit4 + Robolectric unit/UI/migration test classes
        └── androidTest/java/com/example/    # 2 instrumentation tests (`ExampleInstrumentedTest`, `LargeLibraryInstrumentedTest`)
```

*(Note: The root directory also contains historical planning/spec markdown files—`Far_Gallery_Complete_*.md`, `P01_ARCHITECTURE_*.md`, `WinOptimize_*.ps1`, `deps_snapshot*`, and a `web/` placeholder folder—that are not compiled into the Android APK.)*

---

## 2. Tech Stack

All versions below are verified directly from `gradle/libs.versions.toml` and `app/build.gradle.kts`.

| Category | Technology | Version | Notes / Usage |
|---|---|---|---|
| **Language** | Kotlin | `2.2.10` | Pure Kotlin; Compose Compiler plugin (`kotlin-compose`); Java 11 bytecode target |
| **Build System** | Android Gradle Plugin (AGP) + KSP | AGP `9.1.1`, KSP `2.3.5` | Kotlin DSL (`.gradle.kts`), version catalog, `compileSdk = 36.1`, `minSdk = 30`, `targetSdk = 36` |
| **UI Framework** | Jetpack Compose + Material 3 | Compose BOM `2024.09.00` | Declarative UI, Material Icons (core + extended), `Glass` translucent modifier, 5 theme modes |
| **Navigation** | Navigation Compose | `2.8.9` | Single `NavHost` in `AppNav.kt` with 16 string-based routes |
| **State & Concurrency** | Kotlin Coroutines + Lifecycle ViewModel/Runtime | Coroutines `1.10.2`, Lifecycle `2.8.7`, Activity `1.10.1` | `StateFlow` / `SharedFlow`, `collectAsState` / `viewModelScope` |
| **Paging** | AndroidX Paging 3 | `3.3.6` | `Pager` + `MediaPagingSource` (`pageSize = 90`, `prefetchDistance = 45`) |
| **Local Database** | Room + SQLite FTS4 | `2.7.0` | `far.db` v6, 26 `@Entity` classes (3 FTS4 virtual tables), 18 DAOs, schema JSON exported |
| **Preferences** | Jetpack DataStore (Preferences) | `1.1.7` | 4 separate stores (`far_settings`, `far_video_positions`, `far_transfer_jobs`, `far_vault_security`) + `SharedPreferences` |
| **Background Work** | WorkManager | `2.10.0` | `OcrIndexWorker` & `FileTransferWorker` (battery/thermal/pause/cancel-aware) |
| **Image Loading** | Coil (`coil-compose`, `coil-video`) | `2.7.0` | Custom `ImageLoader` (`15%` heap memory LRU, `512 MB` default thumbnail disk cache, video frames) |
| **Camera** | CameraX (`core`, `camera2`, `lifecycle`, `view`, `video`) | `1.5.0` | Hardware capability probing via `Camera2` characteristics, Photo/Video/Scan capture |
| **Video Playback & Trim** | AndroidX Media3 (`exoplayer`, `ui`, `transformer`) | `1.5.1` | Video playback, PiP, audio/subtitle track selection, offline trim & speed re-encode |
| **On-Device ML** | Google ML Kit (`text-recognition`, `barcode-scanning`) | `16.0.1` / `17.3.0` | Offline OCR & QR/barcode parsing; Google `DataTransport` telemetry services stripped in Manifest |
| **Security & Auth** | AndroidX Biometric + Android KeyStore | `1.1.0` | `BiometricPrompt` whole-app lock (`AppLockManager`); AES-256-GCM crypto module (`VaultCrypto`, UI dormant) |
| **Storage / Docs** | AndroidX DocumentFile + Core Splashscreen + AppCompat | `1.1.0` / `1.2.0` / `1.7.0` | SAF tree access, Android 12+ splash synchronization, per-app EN/UR localization (`LocaleListCompat`) |
| **Testing & Debug** | JUnit4, Robolectric, Compose UI Test, LeakCanary | JUnit `4.13.2`, Robolectric `4.16.1`, LeakCanary `2.14` | Host JVM + Robolectric test suite (`debugImplementation` only for LeakCanary) |
| **Backend / Cloud** | **None (Strict Offline)** | N/A | Zero network permissions (`INTERNET` removed via `tools:node="remove"` + verified by Gradle task) |

---

## 3. Architecture

### High-Level Architecture Diagram

```text
+---------------------------------------------------------------------------------------------------+
|                                   SYSTEM ENTRY POINTS & LAUNCHERS                                 |
|  MainActivity (Far Gallery + FilesLauncher alias + Deep Links + VIEW/SEND/PICK/EDIT)              |
|  CameraActivity (Far Camera + IMAGE_CAPTURE/VIDEO_CAPTURE)  | Widget & ThemeTileService           |
+------------------------------------+-------------------------------------+------------------------+
                                     |                                     |
                                     v                                     v
+--------------------------------------------------------+   +--------------------------------------+
|                UI & NAVIGATION SHELL                   |   |        STAND-ALONE CAMERA HOST       |
|  AppViewModel (settings, incoming intent, safe mode)   |   |  CameraViewModel + FarCameraManager  |
|  AppNav.kt (16 routes + BackHandler + AppLockOverlay)  |   |  CameraScreen (Photo/Video/Square/   |
|  Feature Screens (Gallery, Viewer, Editor, Files,      |   |                Scan-to-PDF + QR)     |
|   Albums/Search, Duplicates, Storage, Operations,      |   +------------------+-------------------+
|   ErrorLog, Connections, Settings, Onboarding)         |                      |
+--------------------+-----------------------------------+                      |
                     |                                                          |
                     v                                                          v
+---------------------------------------------------------------------------------------------------+
|                               REPOSITORIES, BOUNDARIES & WORKERS                                  |
|  Media: MediaRepository, GalleryViewModel, MediaScanner, BatchMediaOps, HistogramEngine,          |
|         ExifScrubber, OcrIndexer, OcrIndexWorker (WorkManager)                                    |
|  Storage: DocumentOps, FileTransferWorker (WorkManager), MediaBackup, FarDocumentsProvider        |
|  Safety/Ops: SafeCalls (safeMediaStore, safeSaf, safeRoom, safeDecode, safeMl, safeMedia3),       |
|              ErrorLogEngine + StrictModeGuard, DbRecoveryEngine, DbSnapshotManager                |
+--------------------+-----------------------------------+------------------------------------------+
                     |                                   |
                     v                                   v
+----------------------------------------+   +------------------------------------------------------+
|      OS SOURCES OF TRUTH               |   |        APP-OWNED PERSISTENCE LAYER                   |
|  * MediaStore (Photos & Videos)        |   |  * Room `far.db` v6 (26 entities, 18 DAOs, 3 FTS4)   |
|  * SAF Document Trees (Arbitrary Files)|   |  * DataStore (`far_settings`, `far_video_positions`, |
|  * System Sensors / Camera2 / Biometric|   |    `far_transfer_jobs`, `far_vault_security`)          |
|                                        |   |  * Internal files (`snapshots/`, `error_log_spool.json`,
|                                        |   |    `db_recovery_report.json`)                      |
+----------------------------------------+   +------------------------------------------------------+
```

### Architectural Patterns & Layer Separation
- **Source-of-Truth Split (`FAR_RULES.md` G3):**
  - `MediaStore` is authoritative for shared photos and videos.
  - `SAF` (`DocumentsContract` / `DocumentFile`) is authoritative for user-granted folders and arbitrary files.
  - `Room` (`far.db`) stores **app-owned metadata only** (albums, favorites, tags, edit recipes, OCR index, selection spillovers, folder rules, checkpoints, operation journal, error logs). Physical media presence is reconciled by `MediaScanner.syncIncremental` (`MediaAssetEntity.availability = PRESENT | MISSING`).
- **Error-Typed Boundaries (`FarResult<T>` / `FarError`):** External OS calls (`ContentResolver`, `SAF`, `MediaStore`, `Room`, `CameraX`, `Media3`, `ML Kit`, bitmap decoders) are wrapped via `SafeCalls.kt` (`safeMediaStore`, `safeSaf`, `safeRoom`, `safeCamera`, `safeMedia3`, `safeMl`, `safeDecode`), converting exceptions into typed `FarError` values and automatically recording non-fatal entries in `ErrorLogEngine`. Coroutine `CancellationException` is always rethrown.
- **Process-Death & Crash Resilience:**
  - Long SAF copy/move jobs persist parameters (`TransferJobStore`) and per-item state (`OperationItemDao`) before running inside `FileTransferWorker`; interrupted operations are marked `'Interrupted'` on cold start by `FarApplication.onCreate()`.
  - `RecoveringOpenHelper` wraps SQLite opening to snapshot databases before Room migrations (`DbSnapshotManager`), block unauthorized downgrades, and salvage corrupt DBs non-destructively (`DbRecoveryEngine`).
  - `CrashLoopTracker` detects 3+ rapid crashes within 60s and switches `MainActivity` into Safe Mode recovery UI.
- **MVVM + Pragmatic Screen Orchestration:**
  - Shared `GalleryViewModel` (`MediaRepository.kt`), `AppViewModel` (`MainActivity.kt`), `FilesViewModel` (`FilesViewModel.kt`), `CameraViewModel` (`CameraManager.kt`), and `ErrorLogViewModel` (`ErrorLogState.kt`) manage flows and repositories.
  - **`AppNav.kt` Coupling Note:** `AppNav.kt` (4,844 lines) currently acts as a central orchestrator holding both navigation routing and inline feature/dialog glue (batch photo actions, album detail flows, storage cleanup triggers, viewer/editor plumbing).

### Entry Points
1. **`FarApplication` (`app/src/main/java/com/example/MainActivity.kt`):** Initializes `StrictModeGuard` (debug only, non-fatal `penaltyListener`), `CrashLoopTracker`, `ErrorLogEngine` (`onRecordHook` -> Room `ErrorLogRepository` + `flushSpool()`), foreground/background `ActivityLifecycleCallbacks` for `AppLockStateHolder`, Coil `ImageLoaderFactory`, and startup trim-temp cleanup.
2. **`MainActivity` (`app/src/main/java/com/example/MainActivity.kt`):** Single-task host with `installSplashScreen()` (1.5s max wait on `AppViewModel.splashReady`), `IntentRouter.classify()`, `IncomingMediaResolver`, hardware volume-key shutter hook (`CameraHardwareKeys`), and `FarApp(...)` (`AppNav.kt`).
3. **`CameraActivity` (`app/src/main/java/com/example/CameraActivity.kt`):** Dedicated camera launcher and external `IMAGE_CAPTURE`/`VIDEO_CAPTURE` handler guarded by `AppLockGateOverlay` + `SyncWindowSecureFlag`.
4. **`FilesLauncher` (`AndroidManifest.xml` `<activity-alias>`):** Launches `MainActivity` directly onto the `Files` tab via `far.start_tab = "files"`.
5. **`LibraryStatsWidgetProvider` & `ThemeTileService` (`app/src/main/java/com/example/app/LibraryStatsBridge.kt`):** Home-screen library counter widget + Quick Settings theme-cycling tile.
6. **`FarDocumentsProvider` (`app/src/main/java/com/example/core/storage/FarDocumentsProvider.kt`):** Opt-in read-only `DocumentsProvider` (`${applicationId}.documents`).

---

## 4. Features (Current)

| Feature | Files | Status |
|---|---|---|
| Onboarding & Access Modes | `feature/onboarding/Onboarding.kt`, `MainActivity.kt` | ✅ Working |
| Paged Gallery Timeline & Grid | `feature/gallery/GalleryScreen.kt`, `core/media/MediaRepository.kt` | ✅ Working |
| Albums, Memories, Collections & Tags | `feature/albums/LibraryScreens.kt`, `app/LibraryDetailScreens.kt`, `app/AppNav.kt` | ✅ Working |
| Offline Natural-Language Search & OCR | `feature/albums/SearchQueryParser.kt`, `core/media/OcrIndexer.kt`, `OcrWorkManager.kt` | ✅ Working |
| Photo Viewer, Histograms, EXIF & Compare | `feature/viewer/ViewerScreen.kt`, `CompareScreen.kt`, `HistogramEngine.kt`, `ExifScrubber.kt` | ✅ Working |
| Video Player, Resume, PiP & Trimmer | `feature/video/VideoPlayer.kt`, `feature/settings/SettingsScreen.kt` | ✅ Working |
| Non-Destructive Image Editor & Creation Studio | `feature/editor/EditorScreen.kt`, `CollageEngine.kt`, `PdfExporter.kt`, `CreationStudioDialog.kt` | ✅ Working |
| Hardware-Probed Camera & QR/Document Scan | `CameraActivity.kt`, `feature/camera/{CameraManager.kt,CameraScreen.kt,QrParser.kt}` | ✅ Working *(⚠️ UNCLEAR on physical hardware)* |
| Duplicates, Burst Best-Shot & Blur Triage | `feature/duplicates/Duplicates.kt` | ✅ Working |
| SAF File Manager, Previewers, Provider & Backup | `feature/files/*`, `core/storage/{DocumentOps,FileTransferWorker,MediaBackup,FarDocumentsProvider}.kt` | ✅ Working *(ZIP/delete remain in-VM)* |
| Background Operations Queue & Recovery | `feature/operations/OperationsScreen.kt`, `core/storage/FileTransferWorker.kt` | ✅ Working |
| Structured Error Log & StrictModeGuard | `core/common/ErrorLogEngine.kt`, `core/database/ErrorLogRepository.kt`, `feature/diagnostics/*` | ✅ Working |
| Storage Analyzer, Folder Rules & Trash Manager | `feature/storage/{StorageAnalyzerScreen.kt,TrashManagerScreen.kt}`, `app/AppNav.kt` | ✅ Working |
| Biometric App Lock & Privacy Guardrails | `core/common/AppLockManager.kt`, `feature/settings/SettingsScreen.kt` | ✅ Working |
| System Intents, Default Apps, Shortcuts, Widget, Tile | `app/IntentRouter.kt`, `app/LibraryStatsBridge.kt`, `AndroidManifest.xml`, `SettingsScreen.kt` | ✅ Working |
| DB Snapshot, Crash Recovery & Safe Mode | `core/database/{Db,DbSnapshotManager,DbRecoveryEngine}.kt`, `feature/recovery/DbRecoveryScreen.kt` | ✅ Working |
| External SIM Service Gateway | `core/integration/simservice/SimServiceGateway.kt`, `feature/connections/ConnectionsScreen.kt` | ⚠️ Partial (Stubbed Boundary) |
| Encrypted Private Vault (Crypto & DB Only) | `core/vault/{VaultCrypto,VaultRepository}.kt`, `Db.kt` | ⚠️ Intentionally Disabled in UI |

---

### 4.1 Onboarding & Permission Access
- **Summary:** Three-page welcome flow guiding storage access choice before any system permission dialog triggers.
- **User-facing behavior:** Users swipe through three pages (Far Logo intro, Offline & Privacy highlights, Access selection) and pick **Full Access**, **Selected Photos Only** (Android 14+ `READ_MEDIA_VISUAL_USER_SELECTED`), or **Skip** (`Access.None` browse-without-library mode).
- **Files / components:** `feature/onboarding/Onboarding.kt` (`OnboardingScreen`), `MainActivity.kt` (`Permissions`, `Access`), `AppNav.kt` (`"onboarding"` route).
- **Data / APIs:** `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED` (API 34+), `READ_EXTERNAL_STORAGE` (API 30–32), `SettingsStore.onboardingDone`.
- **Edge cases & limitations:** App recomputes `Permissions.access()` on every lifecycle `ON_RESUME` so mid-session permission revocations in Android Settings downgrade cleanly to `Access.Selected` or `Access.None`.
- **Status:** ✅ Working

### 4.2 Gallery Timeline, Grid & Multi-Select
- **Summary:** Paged photo/video timeline with configurable density, sorting, filtering, and large-scale batch actions.
- **User-facing behavior:** Scroll timeline grouped by day/month/year (`LibraryZoom`), filter by All/Photos/Videos/Favorites/Screenshots/Recordings/RAW/GIFs/Motion/Far Camera, reverse sort (`Taken`, `Modified`, `Name`, `Size`), pinch or toggle grid columns (`2`–`5`), pull-to-refresh, or long-press into multi-select (batch share with optional EXIF scrub, add to album, tag, copy/move/resize/rename/backup to SAF, collage/PDF creation, or trash).
- **Files / components:** `feature/gallery/GalleryScreen.kt`, `core/media/MediaRepository.kt` (`MediaPagingSource`, `GalleryViewModel`), `core/media/SelectionStore.kt`, `core/media/BatchMediaOps.kt`, `app/BatchDialogs.kt`, `app/AppNav.kt`.
- **Data / APIs:** `MediaStore` content resolver (`MediaDataSource` / `ContentResolverMediaDataSource`), Room `selection_session` (automatic spillover once > 5,000 items are selected), `MediaStore.createTrashRequest`.
- **Edge cases & limitations:** Excluded/hidden folders in `excluded_folder` and `folder_rule` are stripped from both the paged grid and `libraryRows`. While `MediaScanner.mutations` triggers refreshes on in-app actions, external MediaStore additions by third-party apps require pull-to-refresh or app restart because no live `ContentObserver` watches MediaStore.
- **Status:** ✅ Working

### 4.3 Albums, Smart Collections, Memories & Tags
- **Summary:** Organize photos into custom albums, explore auto-grouped collections and date memories, and attach colored tags.
- **User-facing behavior:** Create/rename/delete/pin user albums, set custom covers, browse Smart Collections (`Favorites`, `Videos`, `Screenshots`, `Screen Recordings`, `RAW / Pro`, `Edited by Far`, `Camera by Far`, `Recently Viewed`), inspect generated Memories cards ("On this day", recent trips/weeks), and manage colored tags (`TagEntity`).
- **Files / components:** `feature/albums/LibraryScreens.kt` (`AlbumsAndCollectionsPane`, `AlbumListLogic`, `MemoriesBuilder`), `app/LibraryDetailScreens.kt` (`AlbumDetailScreen`, `CollectionDetailScreen`), `app/AppNav.kt` (`"album/{albumId}"`, `"collection/{kind}"`).
- **Data / APIs:** `AlbumDao`, `TagDao`, `HistoryDao` (`recent_view`), `SettingsStore.memoriesEnabled`, `SettingsStore.albumSort`.
- **Edge cases & limitations:** Albums store references (`AlbumMediaRef`) rather than duplicating physical files. Collections/Memories read from `GalleryViewModel.libraryRows` (`repo.queryAll`), which loads rows in memory (see Section 9).
- **Status:** ✅ Working

### 4.4 Offline Natural-Language Search & Bundled ML Kit OCR
- **Summary:** Fully local query parser combining SQLite FTS4 filename/folder search, tag FTS4, EXIF/size/date filters, and on-device OCR text.
- **User-facing behavior:** Type natural-language queries like `"receipts last month >5mb portrait #tax"` or `"videos edited"`, tap removable parsed filter chips, save reusable searches (`SavedSearch`), review recent queries, and trigger manual or background OCR indexing (respecting per-folder `excludedFromOcr` and `hidden` rules).
- **Files / components:** `feature/albums/SearchQueryParser.kt`, `feature/albums/LibraryScreens.kt`, `core/media/OcrIndexer.kt`, `core/media/OcrWorkManager.kt` (`OcrIndexWorker`), `core/database/Db.kt` (`OcrDao`, `ocr_fts`, `media_asset_fts`, `tag_fts`, `SavedSearchDao`, `ScanCheckpointEntity`).
- **Data / APIs:** Google ML Kit Text Recognition (`com.google.mlkit:text-recognition` offline model), Room FTS4 triggers, WorkManager battery-not-low constraints, `PowerManager` thermal throttling check (`>= THERMAL_STATUS_SEVERE` defers via `Result.retry()`).
- **Edge cases & limitations:** OCR model only covers Latin script (`TextRecognizerOptions.DEFAULT_OPTIONS`); Urdu text recognition inside images is unsupported. Corrupted images during batch OCR are isolated into `quarantine_item`.
- **Status:** ✅ Working

### 4.5 Photo Viewer, Live Histograms, EXIF Scrubber & Side-by-Side Compare
- **Summary:** Full-screen pinch-to-zoom pager with real-time EXIF inspection, per-item privacy scrub, RGB histograms, Live Text OCR, and dual-photo comparison.
- **User-facing behavior:** Swipe across items in `HorizontalPager`, double-tap/pinch to zoom, toggle Luma + RGB histogram overlay (`HistogramOverlay`), run single-photo OCR copyable text extraction (`Live Text`), inspect EXIF metadata (camera, lens, ISO, shutter, GPS), save a copy with GPS/camera EXIF stripped (`ExifScrubber`), jump directly to Editor/Album/Share/Trash, or compare 2 photos in side-by-side / top-bottom / synchronized pan-zoom mode (`CompareScreen`).
- **Files / components:** `feature/viewer/ViewerScreen.kt`, `feature/viewer/CompareScreen.kt`, `core/media/HistogramEngine.kt`, `core/media/ExifScrubber.kt`, `app/AppNav.kt` (`"viewer"`, `"compare/{leftId}/{rightId}"`).
- **Data / APIs:** Coil image loader (`FarImageSampling`), `android.media.ExifInterface`, `OcrIndexer`, `MediaStore.createTrashRequest`.
- **Edge cases & limitations:** `ViewerScreen` passes `isActive = (page == pagerState.currentPage && !pagerState.isScrollInProgress)` to `VideoPlayer` to tear down off-screen ExoPlayer instances and prevent multi-video audio overlap in a row. When navigating from Editor or Camera results, item URIs are verified via `safeParseMediaUri`.
- **Status:** ✅ Working

### 4.6 Video Player, Position Resume, PiP & Non-Destructive Trimmer
- **Summary:** Local Media3 ExoPlayer with audio focus, speed control, track selection, Picture-in-Picture, frame grab, and Media3 Transformer trimming.
- **User-facing behavior:** Play local videos (`0.5x`–`2.0x` speed), auto-resume from last saved position (`VideoPositionStore`, threshold `> 1000 ms`), scrub seek bar, switch audio/subtitle tracks, enter Picture-in-Picture (`MainActivity.supportsPictureInPicture`), extract still JPEG frame (`MediaMetadataRetriever`), or trim start–end + change speed into a **new** MediaStore video (`IS_PENDING`) via Media3 `Transformer` (`TrimStudio`).
- **Files / components:** `feature/video/VideoPlayer.kt`, `feature/settings/SettingsScreen.kt` (`VideoPositionStore`), `MainActivity.kt` (`onUserLeaveHint` / PiP hooks).
- **Data / APIs:** `androidx.media3:exoplayer`, `androidx.media3:ui`, `androidx.media3:transformer`, `far_video_positions` DataStore (capped at 100 URIs).
- **Edge cases & limitations:** Temp trim outputs are written to `cacheDir/trim_*.mp4` and cleaned up on next cold start if interrupted; hardware codec failure falls back to an `ErrorCard` with **Retry** / **Open with**. Audio attributes enforce `USAGE_MEDIA` + `AUDIO_CONTENT_TYPE_MOVIE` with automatic audio-focus handling.
- **Status:** ✅ Working *(PiP & codec edge cases ⚠️ UNCLEAR — verify on physical device)*

### 4.7 Non-Destructive Photo Editor & Creation Studio
- **Summary:** Recipe-backed photo editor (color, presets, crop/straighten, rotate/flip, vignette) plus multi-photo collage and PDF export.
- **User-facing behavior:** Edit photos with 8 presets (`Original`, `Vivid`, `WarmFilm`, `Matte`, `CoolCrisp`, `Noir`, `DocumentScan`, `GoldenHour`), sliders (`brightness`, `contrast`, `saturation`, `warmth`, `vignette`), free/aspect crop (`CropRatio`), straighten (`±45°`), rotate/flip, full undo/redo stack (`EditHistory`), live before/after histogram comparison, and save either as a new copy (default, `G4`), overwrite (with explicit confirmation), or persistent non-destructive recipe (`EditRecipe`). Select 2–9 photos (or up to 24 for PDFs) to open `CreationStudioDialog` for wireframed grid collages (`CollageEngine`) or `PhotoBook`/`ContactSheet` multi-page PDFs (`PdfExporter`).
- **Files / components:** `feature/editor/{EditorScreen.kt,CollageEngine.kt,PdfExporter.kt,CreationStudioDialog.kt}`, `app/AppNav.kt` (`"editor/{uri}?mediaId={mediaId}"`).
- **Data / APIs:** Android `ColorMatrix`, `ImageDecoder`, `android.graphics.pdf.PdfDocument`, `EditRecipeDao` (`edit_recipe`), `MediaStore` `IS_PENDING`.
- **Edge cases & limitations:** Preview decodes at up to `2048 px`; full-resolution export can still hit device memory limits on unusually large bitmaps if sampled incorrectly (`FarImageSampling` mitigates bounds). Entering `"editor/{uri}?mediaId=..."` automatically loads any previously saved `EditRecipe` for `mediaId` before unlocking edits.
- **Status:** ✅ Working

### 4.8 Camera & QR / Document Scan-to-PDF
- **Summary:** Full-screen CameraX capture app bundled in-APK with hardware-verified capabilities, QR parsing, and multi-page PDF scan stitching.
- **User-facing behavior:** Switch among `VIDEO`, `PHOTO`, `SQUARE`, and `SCAN` modes; toggle 0.5x/1x/2x/5x lens stops (filtered strictly by hardware `minZoom`/`maxZoom`); pinch-to-zoom; tap-to-focus + long-press AE/AF lock; drag EV slider; enable gridlines, 3s/10s timer, volume-key shutter, burst capture, video quality (`4K`/`1080p`/`720p`/`480p` queried from `Recorder.getVideoCapabilities`); align horizon with live accelerometer spirit level; parse QR/barcodes into actionable offline cards (Wi-Fi credentials, URL copy, phone, email, SMS, geo, vCard); and stack Scan pages into a multi-page PDF (`PdfExporter`).
- **Files / components:** `CameraActivity.kt`, `feature/camera/{CameraManager.kt,CameraScreen.kt,QrParser.kt}`, `MainActivity.kt` (`CameraHardwareKeys`), `AppNav.kt` (`"camera"` route).
- **Data / APIs:** `LifecycleCameraController`, `Camera2` `CameraCharacteristics` (hardware level, RAW, focal lengths, OIS, max FPS), `SensorManager` accelerometer, ML Kit `BarcodeScanning`, `MediaStore`, `IntentResults.capture` (handles `EXTRA_OUTPUT` & legacy `"data"` bitmap return).
- **Edge cases & limitations:** Video mode disables audio if `RECORD_AUDIO` was denied or microphone hardware is absent. Live camera preview/recording cannot be verified in this headless container (`⚠️ UNCLEAR — verify` on hardware).
- **Status:** ✅ Working *(live sensor/recording ⚠️ UNCLEAR — verify on device)*

### 4.9 Duplicate, Burst & Blurry Photo Cleanup
- **Summary:** Three-mode media triage engine identifying exact SHA-256 duplicates, burst sequences, and out-of-focus photos while protecting favorites/albums.
- **User-facing behavior:** Run **Exact** duplicate scan (groups by size, caches SHA-256 in Room `media_asset`), inspect **Bursts** (auto-highlights highest-resolution/sharpest best shot), or scan **Blurry** photos (Laplacian variance sharpness score). Select redundant items and send to OS Trash (`createTrashRequest`); items marked Favorite or belonging to a user album are flagged `protected` by default.
- **Files / components:** `feature/duplicates/Duplicates.kt` (`DuplicateFinder`, `BurstFinder`, `BlurDetector`, `DuplicatesScreen`), `app/AppNav.kt` (`"duplicates"` route).
- **Data / APIs:** `Checksums.sha256`, `MediaAssetDao`, `FavoriteDao`, `AlbumDao`.
- **Edge cases & limitations:** SHA-256 hashes persist in `media_asset.sha256` (invalidated automatically if `sizeBytes` or `dateModifiedSec` changes), but `BlurDetector` sharpness scores are recomputed each scan rather than cached in Room.
- **Status:** ✅ Working

### 4.10 SAF File Manager, Previewers, DocumentsProvider & Backup
- **Summary:** Dual-pane-inspired Android file browser for granted SAF folder trees with built-in previews, safe ZIP tools, read-only document provider, and verified backups.
- **User-facing behavior:** Grant persistent SAF folder trees (`OPEN_DOCUMENT_TREE`), browse breadcrumbs, pin folder shortcuts or star directories (`FileFavorite`), multi-select to copy/move (with Skip/Replace/Keep-Both conflict dialog), bulk rename (`Prefix`/`Suffix`/`FindReplace`/`Numbering`), compress to ZIP (`SafeZip`), inspect & extract ZIPs safely, search recursively, preview PDFs/text/JSON/CSV/logs/code/hex-dumps/unknown binary signatures (`FilePreview`), share folders read-only to other apps via `FarDocumentsProvider`, and create SHA-256-verified backups into any SAF tree (`MediaBackup`).
- **Files / components:** `feature/files/{FilesScreen.kt,FilesViewModel.kt,FilePreview.kt}`, `core/storage/{DocumentOps.kt,FileTransferWorker.kt,MediaBackup.kt,FarDocumentsProvider.kt}`.
- **Data / APIs:** `DocumentsContract`, `DocumentFile`, `PdfRenderer`, `FolderDao` (`folder_grant`, `file_favorite`), `ExposedDocumentsStore` (`far_exposed_documents` prefs), `WorkManager`.
- **Edge cases & limitations:** `SafeZip.extract` rejects `..` zip-slip traversal paths and enforces entry caps. While SAF Copy/Move runs via WorkManager (`FileTransferWorker`), ZIP creation, extraction, bulk rename, and SAF delete still run in `FilesViewModel.runOp` (`viewModelScope`) and do not survive process kill. Exposed roots in `FarDocumentsProvider` strictly enforce read-only mode (`mode == "r"`).
- **Status:** ✅ Working *(non-transfer ops ⚠️ Partial wrt WorkManager durability)*

### 4.11 Background Operations Queue & Diagnostics Log
- **Summary:** Unified queue monitor for transfers/backups and a searchable, privacy-scrubbed local Error Log viewer.
- **User-facing behavior:** Open **Operations** from Files/Settings to inspect live/paused/interrupted/completed `FileTransferWorker` & `MediaBackup` jobs, view per-item `OperationItemEntity` statuses, pause/resume, retry failed items (`retryFailedItems`), cancel, or dismiss. Open **Error Log** from Settings or Operations to filter captured exceptions/warnings/StrictMode events by severity (`Critical`/`Error`/`Warning`/`Info`), status (`Open`/`Acknowledged`/`Resolved`), cause (`App`/`Device`/`Network`/`ThirdPartyService`/`Unknown`), view auto-generated privacy-scrubbed reproduction steps, update entry status, copy, export to `Downloads/Far Gallery` (`.json`/`.txt`), or share via `FileProvider`.
- **Files / components:** `feature/operations/OperationsScreen.kt`, `feature/diagnostics/{ErrorLogScreen.kt,ErrorLogState.kt}`, `core/common/ErrorLogEngine.kt`, `core/database/ErrorLogRepository.kt`, `app/AppNav.kt` (`"operations"`, `"error_log"`).
- **Data / APIs:** `OperationDao`, `OperationItemDao`, `ErrorLogDao`, `TransferJobStore`, `TransferQueueController`, `error_log_spool.json`, `StrictModeGuard`.
- **Edge cases & limitations:** `ErrorPrivacyScrubber` strips URIs, `/storage/...` paths, media filenames, emails, GPS coords, and credential tokens before saving to Room or exporting. Offline builds never generate `Network` or `ThirdPartyService` events during normal operation, though filter pills support all `ErrorCause` categories for classification completeness.
- **Status:** ✅ Working

### 4.12 Storage Analyzer, Folder Rules & Trash Manager
- **Summary:** Breakdown of local media consumption by file category/folder plus per-folder visibility rules and system trash recovery.
- **User-facing behavior:** Inspect proportional storage bars (Videos, Camera, Screenshots, Other), follow cleanup suggestions (`Large videos >50 MB`, `Duplicates & blurry`, `Empty Trash`), browse `TrashManagerScreen` to restore or permanently empty trashed MediaStore items (two-step confirm), and toggle per-folder rules (`hidden`, `excludedFromTimeline`, `excludedFromOcr`) in the `"excluded"` route (`ExcludedFoldersScreen`).
- **Files / components:** `feature/storage/{StorageAnalyzerScreen.kt,TrashManagerScreen.kt}`, `app/AppNav.kt` (`"storage"`, `"excluded"`).
- **Data / APIs:** `FolderDao` (`excluded_folder`), `FolderRuleDao` (`folder_rule`), `MediaStore.createTrashRequest(..., false)` / `createDeleteRequest`.
- **Edge cases & limitations:** Large-scale storage calculations depend on `GalleryViewModel.libraryRows` (`MediaStore` full query); SAF-only folders outside MediaStore aren't summed in the photo/video pie/bar chart.
- **Status:** ✅ Working

### 4.13 Biometric App Lock, Privacy Dashboard & Secure Recents
- **Summary:** Process-wide biometric / device-credential lock screen protecting both `MainActivity` and `CameraActivity`.
- **User-facing behavior:** Enable in Settings -> Security & Privacy; pick lock timeout (`Immediate`, `30s`, `1m`, `5m`); toggle `FLAG_SECURE` screenshot/Recents hiding (`lockHideRecents`); authenticate via `BiometricPrompt` (`BIOMETRIC_WEAK or DEVICE_CREDENTIAL`); inspect the Privacy Dashboard modal (`SettingsScreen`) showing permission posture, zero network permission verification, EXIF scrubbing, and active protections.
- **Files / components:** `core/common/AppLockManager.kt` (`AppLockStateHolder`, `AppLockAuthenticator`, `AppLockGateOverlay`, `SyncWindowSecureFlag`), `MainActivity.kt`, `CameraActivity.kt`, `feature/settings/SettingsScreen.kt`.
- **Data / APIs:** `androidx.biometric.BiometricManager`, `BiometricPrompt`, `WindowManager.LayoutParams.FLAG_SECURE`, `SettingsStore`.
- **Edge cases & limitations:** `AppLockStateHolder.suppressNextBackgroundLock()` prevents re-locking when launching system SAF folder pickers, permission sheets, or share sheets. Fails gracefully with a Settings shortcut if the device has no enrolled PIN/biometric (`noCredential`).
- **Status:** ✅ Working

### 4.14 System Integration: Intents, Default App Setup, Shortcuts, Widget & Tile
- **Summary:** Deep Android OS integration allowing Far Gallery / Camera / Files to act as a first-class viewer, picker, capture provider, default app, home widget, and QS tile.
- **User-facing behavior:** View/receive single or multiple shared media (`ACTION_VIEW`, `ACTION_SEND`, `ACTION_SEND_MULTIPLE`), pick media for caller apps (`ACTION_PICK`, `GET_CONTENT`, `ACTION_PICK_IMAGES`), edit external images (`ACTION_EDIT`), open directories from external file managers (`vnd.android.document/directory`), trigger static shortcuts (`fargallery://camera|favorites|search`), add the **Library Stats Widget** (`Photos`, `Videos`, `Favorites`, `Size` + quick buttons), toggle Theme Mode from Quick Settings (`ThemeTileService`), and audit/set Default App handlers (`Gallery`, `Videos`, `Camera`, `Picker`, `Folders`) right inside Settings -> Default Apps (opening Android's `ACTION_APP_OPEN_BY_DEFAULT_SETTINGS` / system defaults with `ON_RESUME` status refresh).
- **Files / components:** `app/IntentRouter.kt` (`IntentRouter`, `IntentResults`, `DefaultApps`, `DefaultRole`, `DefaultStatus`), `app/LibraryStatsBridge.kt`, `AndroidManifest.xml`, `res/xml/shortcuts.xml`, `res/xml/library_stats_widget_info.xml`, `feature/settings/SettingsScreen.kt`.
- **Data / APIs:** `PackageManager.resolveActivity` / `queryIntentActivities`, `SharedPreferences` (`far_widget_stats`), `AppWidgetManager`, `TileService`.
- **Edge cases & limitations:** `DefaultRole.label` and `DefaultRole.hint` in `IntentRouter.kt` are currently hardcoded English strings rather than string resources (see Section 9).
- **Status:** ✅ Working

### 4.15 Database Snapshots, Corruption Salvage & Safe Mode
- **Summary:** Defensive SQLite lifecycle layer ensuring migrations and database corruption never wipe user-authored albums, tags, favorites, or edit recipes.
- **User-facing behavior:** Automatically snapshots `far.db` before schema upgrades (`filesDir/snapshots/`), refuses unsafe schema downgrades (`DowngradeBlocked`), salvages readable rows from corrupt databases into a fresh schema with a detailed `RecoveryReport` card shown inside Settings, and enters Safe Mode on `CrashLoopTracker` trips (`>= 3` crashes inside 60s) with options to continue normally, clear thumbnail caches, or open DB Recovery tools (`DbRecoveryScreen`).
- **Files / components:** `core/database/{Db.kt,DbSnapshotManager.kt,DbRecoveryEngine.kt}`, `feature/recovery/DbRecoveryScreen.kt`, `core/common/ErrorLogEngine.kt` (`CrashLoopTracker`).
- **Data / APIs:** `RecoveringOpenHelperFactory`, `RecoveringOpenHelper`, `DbRecoveryStateBus`, `db_recovery_report.json`.
- **Edge cases & limitations:** Pre-migration snapshot creation checks available disk space first and pauses with `SnapshotStorageFull` if storage is exhausted (`DbRecoveryEngine`).
- **Status:** ✅ Working

### 4.16 External Companion Boundary (`SimServiceGateway` / Connections)
- **Summary:** Read-only connection status UI for an unconfigured external companion service (`Vault-Secure-App`).
- **User-facing behavior:** Open **Settings -> Connections** (or Settings summary card) to view companion integration status (`Not configured`), supported contract state enum (`NotConfigured`, `CompanionNotInstalled`, `Unsupported`, `Ready`, `Connected`, `AuthRequired`, `Unavailable`, `Error`), protocol version, and a Re-check button.
- **Files / components:** `core/integration/simservice/SimServiceGateway.kt`, `feature/connections/ConnectionsScreen.kt`, `app/AppNav.kt` (`"connections"`).
- **Data / APIs:** Bound unconditionally to `UnavailableSimServiceGateway` (`REASON_CONTRACT_UNSPECIFIED`).
- **Edge cases & limitations:** Intentionally does **not** probe unverified package names, bind unknown AIDL services, or transmit any media/SIM identifiers until an explicit companion protocol contract is added.
- **Status:** ⚠️ Partial (Typed contract boundary ready; concrete companion implementation unconfigured)

### 4.17 Encrypted Vault Infrastructure (Dormant / Intentionally Disabled)
- **Summary:** Pre-built AES-256-GCM KeyStore encryption and Room tables retained offline/unused per owner product decision.
- **User-facing behavior:** **None.** All Vault screens, routes (`"vault"`), smart collection links, and Settings triggers were explicitly removed per `FAR_DECISIONS.md` (`vault = OFF`).
- **Files / components:** `core/vault/VaultCrypto.kt`, `core/vault/VaultRepository.kt`, `VaultItemEntity` & `IdentityDocEntity` in `core/database/Db.kt`, `test/VaultCryptoAndMigrationTest.kt`.
- **Data / APIs:** `AndroidKeyStoreVaultKeyProvider` (`FarVaultMasterKeyV1`), `far_vault_security` DataStore, `vault_item`, `identity_doc`.
- **Edge cases & limitations:** Kept in codebase for migration continuity (`v2 -> v3 -> v6`) and unit test coverage without UI exposure. Do not surface without an `approved: Vault` entry in `FAR_DECISIONS.md`.
- **Status:** ⚠️ Intentionally Disabled in UI (`FAR_DECISIONS.md`)

---

## 5. UI / UX

### Screen-by-Screen Inventory (Navigation Routes & Entry Points)

All `NavHost` destinations live in `app/src/main/java/com/example/app/AppNav.kt` (start destination `"onboarding"` unless `onboardingDone == true` or launched via an external Intent/shortcut):

| Route / Host | Composable / Screen | Purpose |
|---|---|---|
| `"onboarding"` | `OnboardingScreen` | 3-page welcome & media permission picker (`Full`, `Selected`, `Skip`) |
| `"main"` | `FarApp` main scaffold + `GlassBottomBar` | Houses 3 root tabs: `Photos` (`Library` / `Albums` / `Search` via `PhotosSubNavBar`), `Camera` (inline launcher/preview launcher), `Files` (`FilesScreen`) |
| `"album/{albumId}"` | `AlbumDetailScreen` | Grid & management for one `AlbumEntity` |
| `"collection/{kind}"` | `CollectionDetailScreen` | Smart collections (`Favorites`, `Videos`, `Screenshots`, `Recordings`, `RAW`, `Edited`, `Camera`, `Recent`) |
| `"compare/{leftId}/{rightId}"` | `CompareScreen` | Dual-pane synchronized or independent zoom/pan photo comparison |
| `"duplicates"` | `DuplicatesScreen` | Exact Duplicates, Bursts (best-shot), and Blurry photo cleanup |
| `"excluded"` | `ExcludedFoldersScreen` (in `AppNav.kt`) | Manage `excluded_folder` and `folder_rule` (hide, exclude timeline, exclude OCR) |
| `"viewer"` | `ViewerScreen` | Full-screen photo/video `HorizontalPager`, EXIF sheet, Live Text OCR, histogram, video player/trimmer |
| `"camera"` | `CameraScreen` (in-nav route) + `CameraActivity` | Hardware-probed Photo/Video/Square/Scan capture + QR card & scan-to-PDF |
| `"editor/{uri}?mediaId={mediaId}"` | `EditorScreen` | Presets, tonal sliders, crop/straighten, undo/redo, save/recipe |
| `"storage"` | `StorageAnalyzerScreen` + `TrashManagerScreen` | Storage usage breakdown, cleanup prompts, OS Trash restore/empty |
| `"settings"` | `SettingsScreen` | Theme, accent, language (`EN`/`UR`), grid/trash/OCR/camera prefs, App Lock, Default Apps, Privacy Dashboard, Backup/Restore, Cache, Diagnostics links |
| `"operations"` | `OperationsScreen` | Background `FileTransferWorker` & backup job monitor, pause/resume/retry/cancel/inspect |
| `"error_log"` | `ErrorLogScreen` | Privacy-scrubbed crash & non-fatal diagnostic viewer, status filters, JSON/TXT export/share |
| `"connections"` | `ConnectionsScreen` | External companion service (`SimServiceGateway`) status & capability panel |
| `"debug_fixtures"` | `DebugToolsProvider.DebugScreen` | **Debug build only** (`DebugToolsProvider.isEnabled == true`): large-library & error fixture generator; blocked cleanly in release builds |
| *(Safe Mode Overlay)* | `DbRecoveryScreen` / Safe Mode banner (`MainActivity.kt` / `AppNav.kt`) | Shown when `CrashLoopTracker` trips or DB downgrade/storage failure occurs |
| *(Incoming Pick/View Host)* | Inline Pick/Shared Viewer modals inside `AppNav.kt` | Handles external `ACTION_PICK`, `GET_CONTENT`, `ACTION_VIEW`, `ACTION_SEND*` |

### Design System, Colors, Typography & Spacing (`ui/theme/Theme.kt`, `ui/glass/Glass.kt`)

- **Theme Modes (`ThemeMode`):** `System`, `Light`, `Dark`, `Amoled`, `HighContrast` (contrast-enforced by `enforceThemeContrast()`). Supports Android 12+ Material You `dynamicColor` toggle.
- **Curated Accent Palette (`FarPalette`):**
  - `Slate`: `#476A94` (default calm slate-blue)
  - `Blue`: `#0A84FF`
  - `Green`: `#2FA858`
  - `Orange`: `#E68A00`
  - `Purple`: `#9F5AF2`
  - `NeonCyan`: `#00E5FF`
  - `NeonPink`: `#FF2A85`
  - Camera tokens: `CameraYellow = #FFD60A`, `RecordRed = #FF3B30`.
- **Surfaces & Semantic Colors (`FarSemanticColors`):**
  - Light base: Background `#FAFAFC` (or `#FFFFFF` High Contrast), Surface `#FFFFFF`, OnBackground `#0B0B0F`, SurfaceVariant `#EEF0F4`.
  - Dark / AMOLED base: Background `#0B0B0F` (Dark) / `#000000` (AMOLED & High Contrast), Surface `#17171B` / `#0B0B0E` (AMOLED), Success `#1B873B` (Light) / `#34C759` (Dark), Error `#D93025` (Light) / `#FF453A` (Dark).
- **Typography (`FarTypography`, all local OFL `.ttf` files in `res/font/`):**
  - `DisplayFont`: `space_grotesk.ttf` (`displayLarge = 32.sp`, `headlineMedium = 22.sp`).
  - `BodyFont`: `plus_jakarta_sans.ttf` (`titleMedium = 17.sp`, `bodyLarge = 16.sp`, `bodyMedium = 14.sp`, `labelMedium = 12.sp`).
  - `MonoFont`: `jetbrains_mono.ttf` (EXIF data, hashes, hex dumps, EV/timer readouts, error codes).
- **Shapes & Spacing (`FarShapes`, `FarSpacing`):**
  - Radii: `extraSmall = 2.dp`, `small = 8.dp`, `medium = 14.dp`, `large = 22.dp`, `extraLarge = 28.dp`.
  - Spacing: `screenPadding = 16.dp`, `sectionGap = 12.dp`, `itemGap = 8.dp`, `tightGap = 4.dp`, `minTouch = 48.dp`, `bottomNavHeight = 56.dp`, `bottomDockClearance = 96.dp`.
- **Frosted Glass System (`ui/glass/Glass.kt`):**
  - `Modifier.glass(state, shape, kind = GlassKind.Bar|Chip|Sheet|Overlay)` renders pure-Compose vertical gradients + specular top/bottom borders (`0.75.dp`, `1.5.dp` in High Contrast) + elevation shadow—and automatically switches to opaque high-legibility `fallback` surfaces when `LocalReduceTransparency` or `HighContrast` is active.
- **Reusable UI Library (`ui/components/MinimalComponents.kt`, `ui/feedback/Feedback.kt`, `ui/theme/FarIcons.kt`, `ui/brand/FarLogo.kt`):**
  - `FarTopBar`, `FarFilterPill`, `FarFilterDrawer`, `FarBrandHeader` / `FarLogo` (custom animated Canvas sun + dusk mountain ridges), `GlassBottomBar` / `PhotosSubNavBar`, `FarErrorBoundary`, `ErrorCard`, `EmptyState`, `OperationUi` banner, `skeleton` shimmer placeholder, and `UiState<T>` (`Loading | Content | Empty | Failure`).

### Navigation Model, Accessibility, Responsiveness & Motion
- **Navigation Model:** Floating bottom `GlassBottomBar` (`Photos`, `Camera`, `Files`) paired with a top segmented `PhotosSubNavBar` (`Library`, `Albums`, `Search`) inside the Photos tab. Sub-screens push onto the `NavController` backstack and register `BackHandler` overrides cleanly.
- **Accessibility:** Minimum `48.dp` touch targets (`FarSpacing.minTouch` / `minimumInteractiveComponentSize()`), explicit `contentDescription` + semantic `Role`/`selected`/`stateDescription`/`liveRegion`, RTL auto-mirrored icons (`FarIcons` uses `Icons.AutoMirrored`), full English + Urdu (`values-ur/strings.xml`, 769 lines) translations with RTL layout support (`android:supportsRtl="true"`), High Contrast mode, and `LocalReducedMotion` listening live to `Settings.Global.ANIMATOR_DURATION_SCALE`.
- **Responsiveness:** Edge-to-edge system bars (`enableEdgeToEdge()`), `BoxWithConstraints` + `widthIn(max = 560..600.dp)` centered sheets/dialogs, adaptive grid column counts (`2`–`5`), `imePadding`/`navigationBarsPadding`, and dynamic system bar icon contrast via `WindowCompat.getInsetsController`. *(Tablet/foldable wide-screen `NavigationRail` / two-pane `List-Detail` canonical layouts are not yet implemented; the app stays mobile-first centered single-column on wide screens.)*
- **Animations (`FarMotion`):** Physics springs (`dampingRatio = 0.82f, stiffness = 380f`) for spatial movement and `180 ms` `FastOutSlowInEasing` tweens for alpha/color, collapsing to `80 ms` / `60 ms` under `ReduceMotion`.
- **Overall Look & Feel:** Clean, calm, high-contrast frosted-glass minimalism blending iOS/Apple Photos–inspired viewer/camera precision with Material 3 surfaces and Nautilus-style SAF file trees.

---

## 6. Data & State

### Room Database (`far.db`, Version `6`, `app/src/main/java/com/example/core/database/Db.kt`)

Schemas `1.json` through `6.json` are exported under `app/schemas/com.example.core.database.FarDatabase/`. Verified migrations cover `1->2->3->4->5->6`. Database contains **26 `@Entity` classes** (23 standard tables + 3 FTS4 virtual tables) and **18 `@Dao` interfaces**:

| Table (`@Entity`) | Primary Key / Key Columns | DAO (`FarDatabase`) | Purpose |
|---|---|---|---|
| `album` (`AlbumEntity`) | `id` (auto), `name`, `description`, `createdAt`, `pinned`, `sortOrder`, `coverMediaId` | `albums(): AlbumDao` | User-created albums |
| `album_media` (`AlbumMediaRef`) | `(albumId, mediaId)`, `position` | `albums(): AlbumDao` | Many-to-many album membership refs |
| `favorite` (`FavoriteEntity`) | `mediaId`, `addedAt` | `favorites(): FavoriteDao` | Starred media IDs |
| `tag` (`TagEntity`) | `id` (auto), `name`, `color` | `tags(): TagDao` | User-defined colored tags |
| `tag_fts` (`TagFtsEntity`) | FTS4(`tag`) -> `name` | `tags(): TagDao` | Full-text tag search index |
| `media_tag` (`MediaTagRef`) | `(mediaId, tagId)` | `tags(): TagDao` | Media-to-tag links |
| `excluded_folder` (`ExcludedFolder`) | `relativePath` | `folders(): FolderDao` | Legacy folder exclusion list |
| `recent_view` (`RecentView`) | `mediaId`, `viewedAt` | `history(): HistoryDao` | Viewer recent history (up to 200) |
| `search_history` (`SearchHistory`) | `query`, `at` | `history(): HistoryDao` | Recent search bar terms (top 20) |
| `saved_search` (`SavedSearch`) | `id` (auto), `name`, `queryJson` | `savedSearches(): SavedSearchDao` | Pinned/saved natural-language searches |
| `folder_grant` (`FolderGrant`) | `treeUri`, `displayName`, `addedAt`, `lastValidated` | `folders(): FolderDao` | Persisted SAF tree grants |
| `file_favorite` (`FileFavorite`) | `documentUri`, `name` | `folders(): FolderDao` | Starred SAF directories/files |
| `edit_recipe` (`EditRecipe`) | `id` (auto), `mediaId`, `sourceSize`, `operationsJson`, `outputUri`, `version`, `updatedAt` | `editRecipes(): EditRecipeDao` | Non-destructive editor JSON recipes |
| `ocr_index` (`OcrIndexEntity`) | `mediaId`, `mediaUri`, `extractedText`, `indexedAt` | `ocr(): OcrDao` | On-device ML Kit extracted image text |
| `ocr_fts` (`OcrFtsEntity`) | FTS4(`ocr_index`) -> `extractedText` | `ocr(): OcrDao` | Full-text OCR search index |
| `media_asset` (`MediaAssetEntity`) | `mediaStoreId`, `contentUri`, `displayName`, `relativePath`, `mimeType`, `sizeBytes`, `width`, `height`, `durationMs`, `sha256`, `capturedByFar`, `isTrashed`, `dateTakenMs`, `dateModifiedSec`, `lastSeenAt`, `availability` (`PRESENT`/`MISSING`) | `mediaAssets(): MediaAssetDao` | Reconciled canonical media index & hash cache |
| `media_asset_fts` (`MediaAssetFtsEntity`) | FTS4(`media_asset`) -> `displayName`, `relativePath` | `mediaAssets(): MediaAssetDao` | Fast filename & folder prefix search |
| `selection_session` (`SelectionSessionEntity`) | `(sessionId, mediaId)`, `addedAt` | `selectionSessions(): SelectionSessionDao` | Spillover table for >5,000 selected items |
| `folder_rule` (`FolderRuleEntity`) | `relativePath`, `hidden`, `excludedFromTimeline`, `excludedFromOcr`, `updatedAt` | `folderRules(): FolderRuleDao` | Granular per-folder privacy & OCR rules |
| `scan_checkpoint` (`ScanCheckpointEntity`) | `scope`, `lastSyncedAt`, `lastGeneration`, `lastMediaId`, `scannedCount` | `scanCheckpoints(): ScanCheckpointDao` | Incremental MediaStore/OCR cursor checkpoints |
| `quarantine_item` (`QuarantineItemEntity`) | `sourceUri`, `displayName`, `reason`, `errorCode`, `createdAt` | `quarantine(): QuarantineDao` | Corrupted/unreadable file isolation list |
| `operation` (`OperationRecord`) | `id`, `type`, `status`, `done`, `total`, `errorCode`, `updatedAt` | `operations(): OperationDao` | Persistent background operation journal |
| `operation_item` (`OperationItemEntity`) | `id` (auto), `operationId`, `sourceUri`, `destUri`, `status`, `errorCode`, `updatedAt` | `operationItems(): OperationItemDao` | Item-level SAF copy/move/backup checkpointing |
| `vault_item` (`VaultItemEntity`) | `id`, `encryptedFileName`, `ivHex`, `originalName`, `mimeType`, `sizeBytes`, `isVideo`, `width`, `height`, `createdAt`, `originalUri` | `vaultItems(): VaultDao` | **Dormant** (Vault UI disabled) |
| `identity_doc` (`IdentityDocEntity`) | `id`, `docType`, `title`, `holderName`, `docNumberCipherB64`, `docNumberIvHex`, `issuer`, `issuedDateMs`, `expiryDateMs`, `notesCipherB64`, `notesIvHex`, `frontFileName`, `frontIvHex`, `backFileName`, `backIvHex`, `createdAt`, `updatedAt` | `identityDocs(): IdentityDocDao` | **Dormant** (Vault UI disabled) |
| `error_log` (`ErrorLogEntity`) | `id`, `timestampMs`, `appVersion`, `deviceModel`, `osVersion`, `errorCode`, `errorMessage`, `stackTrace`, `contextSummary`, `cause`, `severity`, `status`, `isFatal`, `stepsToReproduceJson` | `errorLogs(): ErrorLogDao` | Sanitized crash, StrictMode & boundary logs (capped at 500) |

### DataStores, Preferences & Local File Artifacts

| Storage Name / Path | Type | Owner / Purpose |
|---|---|---|
| `far_settings` | Preferences DataStore | 23 `FarSettings` fields: `theme`, `accentIndex`, `dynamicColor`, `reduceMotion`, `reduceTransparency`, `haptics`, `gridColumns`, `onboardingDone`, `trashDays`, `resumeVideo`, `stripLocationOnShare`, `volumeKeyShutter`, `mirrorSelfie`, `cameraGrid`, `ocrEnabled`, `memoriesEnabled`, `languageTag`, `albumSort`, `pinnedFolders`, `diskCacheMb`, `appLockEnabled`, `appLockTimeoutSec`, `lockHideRecents` |
| `far_video_positions` | Preferences DataStore | JSON map of `uri -> positionMs` (capped at 100 entries) |
| `far_transfer_jobs` | Preferences DataStore | Persisted `TransferJobSpec` payloads keyed by `job_<opId>` |
| `far_vault_security` | Preferences DataStore | **Dormant** Vault PIN hash/salt/lockout settings (`VaultCrypto.kt`) |
| `far_exposed_documents` | `SharedPreferences` | Opt-in SAF trees exposed by `FarDocumentsProvider` |
| `far_widget_stats` | `SharedPreferences` | Cached photo/video/favorite/byte totals for `LibraryStatsWidgetProvider` |
| `far_diagnostics` | `SharedPreferences` | Crash-loop timestamps (`CrashLoopTracker`), lightweight ring-buffer events/breadcrumbs |
| `filesDir/error_log_spool.json` | Internal JSON file | Write-ahead spool if Room fails during crash/early boot; flushed on startup |
| `filesDir/snapshots/far-*` | Internal directory | Pre-migration & pre-recovery SQLite + WAL/SHM snapshots (`DbSnapshotManager`) |
| `filesDir/db_recovery_report.json` | Internal JSON file | Persisted `RecoveryReport` displayed in Settings |
| `cacheDir/thumb_cache` | Coil Disk Cache | Bounded thumbnail cache (`256 / 512 / 1024 MB`, default `512 MB`) |

### External / OS Endpoints & Permissions
- **Network APIs:** **None.** Zero HTTP/socket/remote calls anywhere in the project.
- **Manifest Permissions (`app/src/main/AndroidManifest.xml`):**
  - `READ_EXTERNAL_STORAGE` (`maxSdkVersion="32"`), `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`, `ACCESS_MEDIA_LOCATION`, `CAMERA`, `RECORD_AUDIO`, `POST_NOTIFICATIONS`.
  - Explicitly removed via `tools:node="remove"`: `android.permission.INTERNET`, `android.permission.ACCESS_NETWORK_STATE`, and ML Kit `DataTransport` services (`TransportBackendDiscovery`, `JobInfoSchedulerService`, `AlarmManagerSchedulerBroadcastReceiver`).
  - **Prohibited:** `MANAGE_EXTERNAL_STORAGE` is never declared; arbitrary folder access uses `Intent.ACTION_OPEN_DOCUMENT_TREE` (SAF).

### State Management Map
- `AppViewModel` (`MainActivity.kt`): `settings`, `route` (`IncomingRoute`), `incoming` (`IncomingResult?`), `access` (`Access`), `safeMode`, `splashReady`.
- `GalleryViewModel` (`MediaRepository.kt`): `filter`, `sort`, `descending`, `zoom`, `selectionStore` (`SelectionStore`), `favoriteIds`, `folderRules`, `quarantineItems`, `excludedFolders`, `albums`, `albumRefs`, `recentSearches`, `ocrCount`, `allTags`, `savedSearches`, `recentViewIds`, `farCapturedIds`, `libraryRows` (lazy while-subscribed), `items: Flow<PagingData<GalleryItem>>`.
- `FilesViewModel` (`FilesViewModel.kt`): `ui` (`FilesUiState`), `events` (`SharedFlow<FilesEvent>`), `operation` (`OperationUi?`).
- `CameraViewModel` (`CameraManager.kt`): Holds `FarCameraManager`, `CameraCapabilities`, capture/timer/burst/recording/scan-pages/QR states.
- `ErrorLogViewModel` (`ErrorLogState.kt`): Reactive list (`ErrorLogDao.observeAll()`), search, cause/severity/status filters, export/share triggers.
- Process-wide singletons: `AppLockStateHolder`, `MediaScanner` (`mutations`), `TransferQueueController` (`paused`, `transfersChanged`), `DbRecoveryStateBus`, `FarCacheManager`.

---

## 7. How to Run / Build / Test / Deploy

### Prerequisites
- **JDK:** Java 17 or Java 21 (project compiles Java 11 bytecode target under AGP `9.1.1`).
- **Android SDK:** Platforms & build-tools for `compileSdk = 36` (`minSdk = 30`, `targetSdk = 36`) configured via `ANDROID_SDK_ROOT` (do **not** create `local.properties` in this container).
- **Gradle:** Pre-installed `gradle` binary on `PATH` (or `./gradlew`, which automatically delegates to `gradle` when present, or falls back to `gradle/wrapper/gradle-wrapper.jar`).

### Install / Sync Steps
No manual dependency install script is needed; Gradle resolves dependencies from Google Maven and Maven Central (`settings.gradle.kts`):
```bash
gradle --version
```

### Build Commands
```bash
# Build debug APK and enforce strict-offline manifest audit
./scripts/build_debug.sh
# Equivalent direct commands:
gradle :app:verifyNoInternetPermission :app:assembleDebug

# Compile release Kotlin sources (verified locally)
gradle :app:compileReleaseKotlin

# Build release APK / Bundle (requires KEYSTORE_PATH, STORE_PASSWORD, KEY_PASSWORD env vars)
gradle :app:assembleRelease
```

### Test & Lint Commands
```bash
# Full strict-offline manifest gate + all 21 JUnit4 & Robolectric test suites
./scripts/test_all.sh
# Equivalent direct command:
gradle :app:verifyNoInternetPermission :app:testDebugUnitTest --console=plain

# Run a single test class
gradle :app:testDebugUnitTest --tests "com.example.DatabaseMigrationAndRecoveryTest"

# Android Lint + Release Kotlin compilation check
./scripts/lint.sh
# Equivalent direct command:
gradle :app:lintDebug :app:compileReleaseKotlin --console=plain

# Compile androidTest sources (cannot run instrumented tests inside headless build container)
gradle :app:compileDebugAndroidTestKotlin
```
- **Dev Server / Emulator Note:** This is a native Android app (not a web server). In AI Studio, the streaming Android emulator refreshes automatically at the end of a turn; the agent environment itself has **no ADB or emulator**, so `androidTest` execution and physical camera/Media3 hardware tests require a real Android device or local Android Studio emulator (`./gradlew :app:connectedDebugAndroidTest`).

### Test Suite Inventory
- **Unit & Robolectric Tests (`app/src/test/java/com/example/` — 21 files):**
  - `AppStartupRobolectricTest.kt`, `DatabaseMigrationAndRecoveryTest.kt`, `ErrorLogFeatureTest.kt`, `ExampleRobolectricTest.kt`, `ExampleUnitTest.kt`, `FaultInjectionRobolectricTest.kt`, `LargeLibraryScaleAndPerfTest.kt`, `LargeLibraryScaleTest.kt`, `NavigationContractTest.kt`, `Phase1SafetyAndAppLockTest.kt`, `Phase2GalleryExperienceTest.kt`, `Phase3FileManagerTest.kt`, `Phase4CameraTest.kt`, `Phase5ConnectedAndOperationsTest.kt`, `Phase6GlassDesignAndAccessibilityTest.kt`, `RoadmapUpgradesTest.kt`, `SafOpsAndConflictTest.kt`, `SharedInboxTest.kt`, `StrictOfflineManifestTest.kt`, `SuiteUpgradesRobolectricTest.kt`, `VaultCryptoAndMigrationTest.kt`.
- **Instrumented Tests (`app/src/androidTest/java/com/example/` — 2 files, compile-checked only here):**
  - `ExampleInstrumentedTest.kt`, `LargeLibraryInstrumentedTest.kt`.

### Deployment & Signing
- `app/build.gradle.kts` reads release signing credentials from environment variables `KEYSTORE_PATH` (defaults to `my-upload-key.jks`), `STORE_PASSWORD`, and `KEY_PASSWORD` (`keyAlias = "upload"`). Debug builds sign with `debug.keystore`.
- `verifyNoInternetPermission` must pass before distribution; `dependenciesInfo { includeInApk = false; includeInBundle = true }`.

---

## 8. Conventions & Code Style

- **Strict Engineering Rules (`FAR_RULES.md`):**
  - **Strict Offline (`G2`):** Never declare `INTERNET` or `ACCESS_NETWORK_STATE`; never load remote fonts, tiles, models, or telemetry.
  - **Non-Destructive Defaults (`G4`, `G5`):** Edits/trims/collages save new copies by default; overwrites require explicit user choice; deletes route through `createTrashRequest` or two-step permanent confirmation.
  - **Typed Error Boundaries (`G11`):** Avoid `!!` (force unwraps); wrap OS/provider/decoder calls in `SafeCalls.kt` (`FarResult<T>`) and render failures via `ErrorCard` / `FarErrorBoundary` (never show raw exception stacks or paths in user-facing alerts; sanitize everything in `ErrorPrivacyScrubber`).
  - **Database Integrity (`G9`):** Every Room schema change requires a `Migration`, exported schema JSON (`app/schemas/...`), migration unit test (`DatabaseMigrationAndRecoveryTest`), and relies on `DbSnapshotManager` pre-migration snapshots—never `fallbackToDestructiveMigration()` or `deleteDatabase()`.
  - **Accessibility & Theming (`G12`):** Never hardcode colors inside UI composables (`MaterialTheme.colorScheme` / `LocalSemanticColors` / `LocalGlass` only); keep `48.dp` minimum touch targets; use `FarIcons` (`Icons.AutoMirrored` for directionals); add `Modifier.testTag("snake_case_name")` to primary interactive controls.
- **Naming & Organization:**
  - Package layout splits cleanly between `com.example.core.*` (reusable data/media/storage/safety engines), `com.example.feature.*` (vertical UI features), `com.example.ui.*` (design system tokens/components), `com.example.shared.local.*` (shared media contract), and `com.example.app.*` (navigation/intents/widgets).
  - Strings live in `res/values/strings.xml` (774 lines) with 100% key parity in `res/values-ur/strings.xml` (769 lines).
- **Formatting & Kotlin Style:** Official Kotlin style (`kotlin.code.style=official` in `gradle.properties`), `nonTransitiveRClass=true`, `@Immutable` annotations on Compose state/UI models, explicit parameter defaults over overloaded functions.
- **Commit / Branch Conventions:** ⚠️ UNCLEAR — verify (no `.git` workflow/commit-lint config or PR template present in repo root).

---

## 9. Known Issues, TODOs & Tech Debt

- **Explicit TODO/FIXME/HACK Comments:** `0` matches found across `app/src`, `scripts`, and `docs`.
- **Verified Architectural & Technical Debt:**
  1. **Monolithic `AppNav.kt` (`4,844` lines):** Handles all 16 `NavHost` routes, batch gallery operations (resize, rename, SAF copy/move, collage/PDF exports), album detail state, excluded-folder rules, and incoming share/pick sheets in a single file (`app/src/main/java/com/example/app/AppNav.kt`).
  2. **Eager In-Memory `libraryRows` Flow (`core/media/MediaRepository.kt:478`):** While the main timeline grid properly pages via `Paging 3`, `GalleryViewModel.libraryRows` runs `repo.queryAll(...)` whenever observed by Albums, Collections, Search, Duplicates, Storage Analyzer, or Widget stats—creating high memory pressure and latency risk on 100k+ item libraries.
  3. **No Live `ContentObserver` on `MediaStore` (`core/media/MediaScanner.kt`):** Background photos/videos added or deleted by other apps (e.g., third-party camera or Downloads) while Far Gallery is running do not auto-refresh the grid until pull-to-refresh or app foreground/manual scan.
  4. **Mixed WorkManager vs In-Memory Long Operations (`feature/files/FilesViewModel.kt:1090` & `AppNav.kt`):** SAF copy/move uses durable `FileTransferWorker`, but ZIP compression, extraction, bulk rename, SAF recursive delete (`FilesViewModel.runOp`), and Gallery batch resize/rename/export run inside `viewModelScope` and abort on process death without `OperationDao` recovery.
  5. **Non-Localized Kotlin UI Strings:** While `values/strings.xml` and `values-ur/strings.xml` have 100% XML key parity, several Kotlin UI strings bypass `stringResource(...)`:
     - `DefaultRole.label` and `DefaultRole.hint` in `app/IntentRouter.kt:145–150`.
     - `AlbumSort.label` in `feature/albums/LibraryScreens.kt:116–121`.
     - Subtitles/progress toasts in `TrashManagerScreen.kt:99` (`"${rows.size} item(s) · ..."`), `FilesViewModel.kt:1049–1053` (`"$done done, $skipped skipped..."`), and `AppNav.kt:3572,3594`.
  6. **Unoptimized Release Build Config (`app/build.gradle.kts:41–42`):** `release` sets `isMinifyEnabled = false` and `isCrunchPngs = false` (larger APK and unminified bytecode).
  7. **Blur Sharpness Not Cached (`feature/duplicates/Duplicates.kt`):** Unlike `DuplicateFinder` (which caches SHA-256 in `media_asset.sha256`), `BlurDetector` re-decodes and scores images on every scan.
  8. **Unverified Physical-Device Hardware Paths (`⚠️ UNCLEAR — verify`):** Live CameraX video/RAW/focus/scan recording, Media3 PiP & `Transformer` hardware codecs, Android 14+ `READ_MEDIA_VISUAL_USER_SELECTED` re-prompts, and `LargeLibraryInstrumentedTest` frame metrics have not been run against physical hardware in this headless container.
  9. **Repo & Docs Clutter:**
     - `README_DEV.md` documents `:app:lintVitalRelease`, whereas `scripts/lint.sh` runs `:app:lintDebug :app:compileReleaseKotlin`.
     - Root folder retains legacy planning files (`Far_Gallery_Complete_*.md`, `IMPLEMENTATION_STATUS.md`, `P01_ARCHITECTURE_*.md`), Windows PowerShell scripts (`WinOptimize_*.ps1`), `deps_snapshot*`, and a `web/` placeholder directory.
     - Dormant `core/vault/*` + `UnavailableSimServiceGateway` (`core/integration/simservice/`) exist without active user features unless product direction changes.

---

## 10. Open Areas for Improvement

### 🚀 New Feature Ideas
1. **Batch EXIF Scrubber & Metadata Editor (`ExifScrubber.kt`):** Currently EXIF scrubbing is single-item in `ViewerScreen` or implicit on share; add batch GPS/device-tag scrubbing for multi-selected items and editable date/time (`DATE_TAKEN`) or caption/description adjustment workflows (writing safe copies or updating MediaStore/Room).
2. **Offline Video Editor Extensions (`feature/video/VideoPlayer.kt`):** Extend `TrimStudio` (already built on Media3 `Transformer`) with mute-audio toggle, 90° video rotation, resolution downscale (`1080p`/`720p`) for sharing, and animated GIF/WebP clip export.
3. **Interactive Collage Layout Templates & Reordering (`feature/editor/CollageEngine.kt`, `CreationStudioDialog.kt`):** Add drag-to-swap cell ordering, pinch-to-pan/crop within individual collage tiles, outer border/corner-radius controls, and multi-aspect templates beyond uniform grid slicing.
4. **Media Map / Offline Place Clustering (Zero-Network):** Group photos that carry embedded EXIF GPS lat/lon by approximate distance clusters or country/region polygons bundled offline—without map tiles or `INTERNET`—or show an "Approximate Distance / Same Trip" timeline clusterer.
5. **Custom Album & Folder Cover-Lock / Sorting (`AlbumDetailScreen`, `LibraryScreens.kt`):** Allow manual drag-to-reorder inside user albums (using existing `AlbumMediaRef.position`, which currently isn't exposed for drag-reordering in UI) and support exporting an entire Album directly to a PDF photobook or SAF backup folder.

### ✨ Existing-Feature Enhancements
6. **Persist Blur & Quality Scores in `media_asset` (`Db.kt` v7 + `Duplicates.kt`):** Add a nullable `sharpnessScore: Double?` column to `MediaAssetEntity` (with `MIGRATION_6_7` + snapshot test) so `BlurDetector` skips re-decoding unchanged photos just like `DuplicateFinder` skips SHA-256.
7. **Live `ContentObserver` for MediaStore (`core/media/MediaScanner.kt`):** Register a debounced `ContentObserver` on `MediaStore.Images.Media.EXTERNAL_CONTENT_URI` and `MediaStore.Video.Media.EXTERNAL_CONTENT_URI` while foregrounded so photos/screenshots taken by other apps appear immediately in the timeline.
8. **Route ZIP, Bulk Rename & Gallery Batch Ops Through `FileTransferWorker` (`FilesViewModel.kt`, `AppNav.kt`):** Move ZIP creation/extraction, bulk rename, and Gallery batch resize/rename/export off `viewModelScope` into WorkManager workers backed by `OperationDao` + `OperationItemDao` so every bulk job appears in `OperationsScreen` and survives process kill.
9. **Natural-Language Search Autocomplete & Multilingual Urdu Synonyms (`SearchQueryParser.kt`):** Add live syntax hints (e.g., `#tag`, `>10mb`, `last week`, `edited`, `portrait`) as tappable suggestions in the Search bar and support Urdu/localized keyword aliases alongside English tokens.
10. **Clean Up Remaining `ErrorLog` & `Operations` Bulk Utilities (`ErrorLogScreen.kt`, `OperationsScreen.kt`):** Add "Bulk Mark Resolved for Selected Filter" in `ErrorLogScreen` and storage usage reporting for `filesDir/snapshots/` inside `StorageAnalyzerScreen` / Settings.

### 🎨 UI Polish Opportunities
11. **True Tablet / Foldable Canonical Layouts (`AppNav.kt`, `GlassBottomBar.kt`):** Introduce `WindowSizeClass` breakpoints so `Medium`/`Expanded` widths swap `GlassBottomBar` for a Material 3 `NavigationRail` and render List-Detail splits in `Albums` + `AlbumDetailScreen`, `Files` + `FilePreview`, and `ErrorLogScreen` master/detail.
12. **Edge-to-Edge Polish & Adaptive Predictive Back Previews (`Theme.kt`, `AppNav.kt`):** Ensure all modal bottom sheets and dialogs harmonize blur/border contrast across `Amoled` vs `HighContrast` themes and verify predictive back animations (`enableOnBackInvokedCallback="true"`) on API 34+ across nested routes.
13. **Video Timeline Scrubbing Thumbnails (`VideoPlayer.kt`):** Render a filmstrip preview bar when scrubbing the seek slider or `TrimStudio` range slider using cached `MediaMetadataRetriever` keyframes.

### 🧭 UX Flow Improvements
14. **Eliminate Remaining Hardcoded Strings in Kotlin (`IntentRouter.kt`, `LibraryScreens.kt`, `TrashManagerScreen.kt`, `FilesViewModel.kt`):** Move `DefaultRole`, `AlbumSort`, `TrashManagerScreen` subtitle, and `FilesViewModel` completion messages into `values/strings.xml` + `values-ur/strings.xml` so Urdu RTL users never see mixed English labels.
15. **Guided "Open by Default" Checklist (`SettingsScreen.kt`, `IntentRouter.kt`):** In Settings -> Default Apps, add a one-tap summary banner showing how many roles are currently assigned to Far Gallery vs another app, plus clearer deep-link guidance for OEM ROMs (MIUI/OneUI/ColorOS) where `ACTION_APP_OPEN_BY_DEFAULT_SETTINGS` behaves differently.
16. **In-Viewer Swipe-Down-to-Dismiss & Quick Favorite Animation (`ViewerScreen.kt`):** Add vertical drag-to-dismiss back to the exact timeline grid index and tactile heart/action feedback matching `FarMotion`.

### 🐛 Likely Bug Fixes
17. **Audit `FilePreview` Memory & Large Text/PDF Handling (`feature/files/FilePreview.kt`):** Ensure massive log/JSON files and high-DPI PDF pages enforce bounded page rasterization / line-streaming without holding multi-megabyte strings in Compose state.
18. **Reconcile Offline `MediaBackup` Incremental Resume (`core/storage/MediaBackup.kt`):** `MediaBackup.backupToTree` skips existing files by generating unique suffix names (`-1`, `-2`) rather than skipping identical SHA-256 matches in the backup folder, which can duplicate files if re-run against the same destination.
19. **Release Shrinker Verification (`app/build.gradle.kts`, `app/proguard-rules.pro`):** Test and enable `isMinifyEnabled = true` + `isShrinkResources = true` for `release` builds after verifying Room, CameraX, Media3, and ML Kit keep rules so production APKs are smaller and obfuscated.

### ⚡ Performance & Code-Quality Wins
20. **Decompose `AppNav.kt` (`4,844` lines -> Modular Coordinators):** Extract `GalleryBatchCoordinator`, `AlbumFeatureHost`, `MediaViewerHost`, `EditorHost`, and `IncomingIntentHost` into dedicated files under `app/` or `feature/`, and adopt type-safe `@Serializable` Navigation routes (`Navigation Compose 2.8.9` supports them natively).
21. **Replace Eager `GalleryViewModel.libraryRows` with SQLite / Targeted Queries (`MediaRepository.kt`):** Back Collections, Memories, Storage Analyzer, and Counts with lightweight cursor projections / SQL queries against `media_asset` or bounded queries rather than materializing every full `MediaRow` object in RAM.
22. **Migrate Legacy `SharedPreferences` to DataStore or Room & Prune Repo Clutter:** Migrate `far_widget_stats` / `far_exposed_documents` if helpful, align `README_DEV.md` with `scripts/lint.sh`, and archive stale root markdown/PowerShell/placeholder files (`WinOptimize_*.ps1`, `deps_snapshot*`, `IMPLEMENTATION_STATUS.md`, `web/`).

---

## 11. Quick-Reference Cheat Sheet

| If you want to change… | Look at… |
|---|---|
| App colors, glass tokens, shapes, fonts, spacing | `app/src/main/java/com/example/ui/theme/Theme.kt`, `ui/glass/Glass.kt`, `app/src/main/res/font/` |
| Centralized Material icons | `app/src/main/java/com/example/ui/theme/FarIcons.kt` |
| Main navigation routes & screen wiring | `app/src/main/java/com/example/app/AppNav.kt` |
| Bottom tab bar & Photos sub-nav bar | `app/src/main/java/com/example/ui/nav/GlassBottomBar.kt` |
| App startup, StrictMode, Coil factory, Permissions | `app/src/main/java/com/example/MainActivity.kt` |
| Incoming intents, deep links & Default Apps probing | `app/src/main/java/com/example/app/IntentRouter.kt`, `app/src/main/AndroidManifest.xml` |
| Room database schema, entities, DAOs & migrations | `app/src/main/java/com/example/core/database/Db.kt`, `app/schemas/.../FarDatabase/` |
| DB snapshots, downgrade guard & corruption salvage | `app/src/main/java/com/example/core/database/{DbSnapshotManager.kt,DbRecoveryEngine.kt}` |
| MediaStore paging, sorting, ViewModel & scanner | `app/src/main/java/com/example/core/media/{MediaRepository.kt,MediaScanner.kt,MediaDataSource.kt}` |
| Photo timeline grid UI | `app/src/main/java/com/example/feature/gallery/GalleryScreen.kt` |
| Albums, Memories, Collections & natural-language Search | `app/src/main/java/com/example/feature/albums/{LibraryScreens.kt,SearchQueryParser.kt}`, `app/LibraryDetailScreens.kt` |
| On-device ML Kit OCR & background worker | `app/src/main/java/com/example/core/media/{OcrIndexer.kt,OcrWorkManager.kt}` |
| Photo Viewer, Histogram, EXIF Scrub, Compare | `app/src/main/java/com/example/feature/viewer/{ViewerScreen.kt,CompareScreen.kt}`, `core/media/{HistogramEngine.kt,ExifScrubber.kt}` |
| Video Player, PiP, track switching & Trimmer | `app/src/main/java/com/example/feature/video/VideoPlayer.kt` |
| Photo Editor, Collages & PDF Exporter | `app/src/main/java/com/example/feature/editor/{EditorScreen.kt,CollageEngine.kt,PdfExporter.kt,CreationStudioDialog.kt}` |
| CameraX modes, Camera2 probing & QR/Scan-to-PDF | `app/src/main/java/com/example/CameraActivity.kt`, `feature/camera/{CameraManager.kt,CameraScreen.kt,QrParser.kt}` |
| Duplicates, Bursts & Blurry Photo finder | `app/src/main/java/com/example/feature/duplicates/Duplicates.kt` |
| SAF File Browser, Previews, ZIP, Transfers & Backup | `app/src/main/java/com/example/feature/files/*`, `core/storage/{DocumentOps,FileTransferWorker,MediaBackup,FarDocumentsProvider}.kt` |
| Operations Queue screen | `app/src/main/java/com/example/feature/operations/OperationsScreen.kt` |
| Error boundaries, privacy scrubber & Error Log UI | `app/src/main/java/com/example/core/common/{AppErrors.kt,SafeCalls.kt,ErrorLogEngine.kt}`, `core/database/ErrorLogRepository.kt`, `feature/diagnostics/*` |
| Biometric App Lock & FLAG_SECURE | `app/src/main/java/com/example/core/common/AppLockManager.kt` |
| Settings, DataStores, Languages (`EN`/`UR`) & Privacy Dashboard | `app/src/main/java/com/example/feature/settings/SettingsScreen.kt`, `res/values/strings.xml`, `res/values-ur/strings.xml` |
| External companion (`SimServiceGateway`) stub | `app/src/main/java/com/example/core/integration/simservice/SimServiceGateway.kt`, `feature/connections/ConnectionsScreen.kt` |
| Storage Analyzer, Folder Rules & Trash Manager | `app/src/main/java/com/example/feature/storage/{StorageAnalyzerScreen.kt,TrashManagerScreen.kt}` |
| Dependencies, offline build gate & ProGuard | `gradle/libs.versions.toml`, `app/build.gradle.kts`, `app/proguard-rules.pro` |

---

## How to Use This Document

Read sections 1–6 for context, then jump to section 10 to pick an improvement area.
