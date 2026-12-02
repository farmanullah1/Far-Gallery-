# Far Gallery — Codebase Architecture & Engineering Reference (`agent.md`)

---

## 1. Project Overview

- **App Name:** Far Gallery (`com.aistudio.fargallery.mnpxqv`, Kotlin package `com.example`), with two companion launcher entry points bundled in the same APK: **Far Camera** and **Far Files**.
- **One-Line Description:** Strict-offline, local-first Android photo/video gallery, camera, non-destructive photo editor, video trimmer, and Storage Access Framework (SAF) file manager.
- **Long Description:** Far Gallery is a privacy-focused Android 11+ (API 30+) media suite built with Kotlin and Jetpack Compose. It merges `INTERNET` and `ACCESS_NETWORK_STATE` permission removals (`tools:node="remove"`), strips Google DataTransport telemetry components, and enforces that policy via a custom Gradle manifest verification task (`verifyNoInternetPermission`). All intelligence features—natural-language offline search parsing, on-device OCR indexing (ML Kit), QR/barcode scanning, duplicate SHA-256 detection, burst grouping, blur detection, RGB histograms, and non-destructive image/PDF/video editing—execute completely on-device using MediaStore, Room, SAF, CameraX, Media3, and bundled ML Kit models.
- **Problem It Solves & Target Users:** Replaces fragmented, cloud-tethered stock gallery, camera, and file-manager apps for privacy-conscious Android users, photographers, and power users who manage large local photo/video libraries, SD cards/USB SAF folders, or documents offline without accounts, telemetry, or cloud lock-in.
- **Current Stage:** Feature-complete offline Android media suite having completed Phases 1–7 of `Far_Gallery_Complete_Product_Plan_and_AI_Studio_Prompt.md` (with 20 unit/Robolectric/Compose test files, 135 tests passing, 0 lint errors, and `:app:compileReleaseKotlin` + `:app:verifyNoInternetPermission` green). Live physical hardware behaviors (CameraX hardware capture, Media3 hardware video codecs, biometric hardware prompt UI, physical USB/SD SAF multi-app handoffs) remain unverified in the no-emulator build container.

### Repository Layout at a Glance

```text
/
├── app/                          # Main Android application module (Kotlin/Compose source, resources, tests, schemas)
│   ├── src/main/                 # Production Android code, manifest, and XML/drawable/font resources
│   ├── src/debug/                # Debug-only large-library fixture generator UI and DebugToolsProvider
│   ├── src/release/              # Release no-op DebugToolsProvider stub
│   ├── src/test/                 # JVM & Robolectric test suites (20 test files)
│   ├── src/androidTest/          # Device/emulator instrumented tests (2 files; not runnable in container)
│   ├── schemas/                  # Exported Room SQLite schema JSON snapshots (`1.json`..`5.json`)
│   ├── build.gradle.kts          # App Gradle config, signing configs, dependencies, `verifyNoInternetPermission`
│   └── proguard-rules.pro        # R8/ProGuard keep rules for Room, CameraX, Media3, ML Kit
├── docs/                         # Engineering specs, architecture proposal, perf budgets, and license inventory
├── gradle/                       # Version catalog (`libs.versions.toml`) and wrapper properties
├── public/assets/aistudio/       # Archived product/implementation specification markdown export
├── scripts/                      # Helper shell scripts (`build_debug.sh`, `test_all.sh`, `lint.sh`)
├── web/                          # Template SVG favicon assets (`favicon*.svg`) unused by Android runtime
├── build.gradle.kts              # Top-level Gradle plugin declarations
├── settings.gradle.kts           # Gradle module settings (`rootProject.name = "Far Gallery"`, includes `:app`)
├── gradle.properties             # JVM heap (`-Xmx4g`), configuration cache, parallel build, Kotlin official style
├── metadata.json                 # AI Studio project display metadata (must stay synced with `app_name`)
├── README.md / README_DEV.md     # High-level overview and developer build/test commands
├── CAMPAIGN_AUTHORITY.md         # Ground-truth lock on package identity (`com.example`) and camera modes
├── FAR_DECISIONS.md              # Owner decision log (e.g., Private Vault UI = OFF)
├── FAR_RULES.md                  # Non-negotiable engineering guardrails for the hardening campaign
├── FAR_PROGRESS.md               # Prompt-by-prompt tracker for campaign P00–P60
├── IMPLEMENTATION_STATUS.md      # Earlier P52 release gate summary (partially superseded by FAR_DECISIONS/P04+)
└── *.md / *.ps1 / deps_snapshot* # Legacy prompt packs, Windows host audit scripts, and dependency snapshots
```

---

## 2. Tech Stack

All versions below come directly from `gradle/libs.versions.toml` and `app/build.gradle.kts`.

| Category | Technology / Library | Version | Purpose |
|---|---|---|---|
| **Language** | Kotlin | `2.2.10` | Exclusive application language (`kotlin.code.style=official`) |
| **Build System** | Android Gradle Plugin (AGP) + Gradle Kotlin DSL | AGP `9.1.1` | Single-module `:app` build (`compileSdk 36.1`, `minSdk 30`, `targetSdk 36`, Java 11 target) |
| **Codegen** | KSP (`com.google.devtools.ksp`) | `2.3.5` | Room DAO/schema code generation |
| **UI Framework** | Jetpack Compose BOM (Material 3, UI, Icons Extended) | BOM `2024.09.00` | Declarative UI, custom `Glass.kt` backdrop/translucent surfaces, Material 3 tokens |
| **Activity / Splash** | AndroidX Activity Compose, AppCompat, Core SplashScreen | `1.10.1`, `1.7.0`, `1.2.0` | Edge-to-edge hosts, per-app locales (`AppCompatDelegate`), splash keep-on-screen |
| **Navigation** | Navigation Compose (`androidx.navigation:navigation-compose`) | `2.8.9` | String-based `NavHost` routing + `BackHandler` overrides |
| **State & Concurrency** | Lifecycle ViewModel/Runtime Compose, Kotlin Coroutines | `2.8.7`, `1.10.2` | `AndroidViewModel`, `StateFlow`/`SharedFlow`, structured IO dispatch |
| **Data & Caching** | Room (runtime, ktx, paging), Preferences DataStore, Paging 3 | Room `2.7.0`, DataStore `1.1.7`, Paging `3.3.6` | SQLite metadata/FTS4 (`far.db` v5), user settings/video positions, paged MediaStore lists |
| **Media & Imaging** | Coil Compose + Coil Video, Media3 (ExoPlayer, UI, Transformer) | Coil `2.7.0`, Media3 `1.5.1` | Async image/video thumbnails, hardware-accelerated video playback & trimming |
| **Camera** | CameraX (`camera-core`, `camera2`, `lifecycle`, `view`, `video`) | `1.5.0` | `LifecycleCameraController` preview/photo/video/QR analysis + Camera2 characteristics probe |
| **On-Device ML** | ML Kit Text Recognition & Barcode Scanning | `16.0.1`, `17.3.0` | Bundled offline OCR indexing (`OcrIndexer`) and live QR/barcode scanning (`CameraManager`) |
| **Background Work** | WorkManager (`work-runtime-ktx`) | `2.10.0` | `OcrIndexWorker` background OCR indexing and durable `FileTransferWorker` SAF copy/move jobs (`TransferJobStore`) |
| **Storage / Security** | AndroidX DocumentFile, AndroidX Biometric (`biometric`) | `1.1.0`, `1.1.0` | SAF tree traversal/operations, verified SAF `MediaBackup`, and whole-app `Biometric` / device-credential `AppLockGate` |
| **Diagnostics & QA** | LeakCanary (`debugImplementation`), Android `StrictMode` | `2.14` | Debug memory leak detection & disk/SQLite main-thread enforcement |
| **Testing** | JUnit, Robolectric, Compose UI Test JUnit4, Room Testing, Coroutines Test | JUnit `4.13.2`, Robolectric `4.16.1`, Test Core `1.6.1` | Local JVM + Robolectric UI/DB/manifest/SAF verification (`forkEvery = 1L`) |
| **Backend / Cloud** | None (Strict Offline) | — | No backend, Firebase, REST client, or analytics; `INTERNET` permission stripped |

---

## 3. Architecture

### High-Level Module & Data Flow

```text
+-----------------------------------------------------------------------------------+
|                              System Entry Points                                  |
|  MainActivity (Gallery/Pick/View/Send/Edit/Shortcuts)                             |
|  MainActivity.FilesLauncher (Launcher icon -> FarTab.Files)                       |
|  CameraActivity (Launcher icon + IMAGE_CAPTURE/VIDEO_CAPTURE)                     |
|  LibraryStatsWidgetProvider  |  ThemeTileService  |  FarDocumentsProvider (SAF)   |
+-----------------------------------------+-----------------------------------------+
                                          |
                                          v
+-----------------------------------------------------------------------------------+
|                           App Shell & Navigation (`app/`)                         |
|  IntentRouter / IntentResults  -->  AppViewModel (`settings`, `access`, `safeMode`)|
|  AppNav.kt (`FarApp` NavHost, 3-Tab Shell, shared sheets/dialogs, BackHandlers)   |
+-----------+-----------------------------+-------------------------------+---------+
            |                             |                               |
            v                             v                               v
+-----------------------+   +---------------------------+   +-----------------------+
|   Feature UI Layer    |   |    Core Media & Storage   |   |  Design System (`ui/`)|
|  gallery / albums /   |   |  MediaRepository (Paging) |   |  Theme.kt, FarIcons   |
|  viewer / video /     |   |  MediaScanner (sync)      |   |  Glass.kt, Minimal-   |
|  editor / camera /    |   |  OcrIndexer / WorkManager |   |  Components, Feedback |
|  files / storage /    |   |  BatchMediaOps / Exif /   |   +-----------------------+
|  duplicates / settings|   |  Histogram / DocumentOps  |
|  onboarding / recovery|   |  SafeZip / FileTransfer   |
+-----------+-----------+   +-------------+-------------+
            |                             |
            +--------------+--------------+
                           |
                           v
+-----------------------------------------------------------------------------------+
|                        Local Persistence & Device Sources                         |
|  Room `FarDatabase` v5 (`Db.kt` + `RecoveringOpenHelper` + `DbRecoveryEngine`)    |
|  Preferences DataStore (`far_settings`, `far_video_positions`, `vault_security`)  |
|  Android MediaStore  |  SAF DocumentTrees  |  Internal Cache (`FarCacheManager`)  |
+-----------------------------------------------------------------------------------+
```

### Architectural Patterns
- **Single-Module Feature-Packaged Clean/MVVM Hybrid:** Organized under `com.example` into `app/`, `core/`, `feature/`, `ui/`, `shared/`, and `debug/`.
- **Reactive State & Unidirectional Data Flow:** ViewModels (`AppViewModel`, `GalleryViewModel`, `FilesViewModel`, `CameraViewModel`) expose immutable `StateFlow` and `SharedFlow` streams consumed via `collectAsState()`.
- **Typed Error Boundary (`FarResult<T>` & `FarError`):** `core/common/AppErrors.kt` and `SafeCalls.kt` wrap all I/O, Room, MediaStore, SAF, Camera, Bitmap, and OCR calls in `farCatching`, preserving coroutine `CancellationException` while converting exceptions into 16 sealed `FarError` variants (`FG-FMT`, `FG-COR`, `FG-MIS`, `FG-PRM`, `FG-SPC`, `FG-VOL`, `FG-PRV`, `FG-OOM`, `FG-IO`, `FG-INP`, `FG-CNC`, `FG-TMO`, `FG-HW`, `FG-MDL`, `FG-CNF`, `FG-UNK`).
- **Crash-Safe Non-Destructive Database Factory:** `Db.kt` wraps `FrameworkSQLiteOpenHelperFactory` in `RecoveringOpenHelperFactory`, blocking Android's default `deleteDatabase()` on corruption, validating SQLite header versions before opening, blocking downgrades, taking pre-migration snapshots (`DbSnapshotManager`), and salvaging readable rows into a fresh schema via `DbRecoveryEngine`.
- **Business Logic vs. UI Separation:**
  - *Data & Domain Logic:* `core/database/`, `core/media/`, `core/storage/`, `core/common/`, `shared/local/`, and helper engines inside `feature/` (`SearchQueryParser`, `AlbumListLogic`, `DuplicateFinder`, `BurstDetector`, `BlurDetector`, `CollageEngine`, `PdfExporter`, `EditorEngine`, `StorageAnalyzer`, `QrParser`).
  - *UI & Presentation:* Compose screens in `feature/*/*Screen.kt`, `ui/*`, and `app/AppNav.kt` (note: `AppNav.kt` currently acts as a central state coordinator/orchestrator holding ~2,209 lines of cross-feature glue).

### Entry Points
- **Application:** `FarApplication` (`app/src/main/java/com/example/MainActivity.kt`) — configures debug `StrictMode`, installs uncaught crash-loop breadcrumbs (`CrashLoopTracker`), cleans stale `trim_*.mp4` temp files, configures Coil disk cache (`FarCacheManager`), and marks interrupted DB operations on launch.
- **Primary Activity:** `MainActivity` (`MainActivity.kt`) — `@Composable FarApp(vm, activity, startOnFiles)` handling launcher icon, `farGallery://` deep links, `VIEW`, `SEND`/`SEND_MULTIPLE`, `GET_CONTENT`/`PICK`/`PICK_IMAGES`, `EDIT`, folder intents, and volume-key camera shutter forwarding.
- **Files Launcher Alias:** `.FilesLauncher` (`AndroidManifest.xml`) — targets `MainActivity` with `<meta-data android:name="far.start_tab" android:value="files" />` so **Far Files** opens directly to `FarTab.Files`.
- **Standalone Camera Activity:** `CameraActivity` (`app/src/main/java/com/example/CameraActivity.kt`) — hosts `CameraHost` for the **Far Camera** launcher icon and third-party `IMAGE_CAPTURE` / `VIDEO_CAPTURE` / `STILL_IMAGE_CAMERA` / `VIDEO_CAMERA` intents.
- **Widgets, Tile & Document Provider:** `LibraryStatsWidgetProvider` & `ThemeTileService` (`app/LibraryStatsBridge.kt`), and `FarDocumentsProvider` (`core/storage/FarDocumentsProvider.kt`, authority `${applicationId}.documents`).

---

## 4. Features (Current)

### 4.1 Onboarding & Scoped Media Permissions
- **Summary:** 3-page privacy-first onboarding flow introducing local-only operation and requesting Android media access without upfront permission popups.
- **User-Facing Behavior:** Users swipe through 3 pages (`Welcome`, `Photos, camera and files`, `Choose what Far Gallery can see`) and choose *Allow full library access*, *Choose photos to share* (Android 14+ `READ_MEDIA_VISUAL_USER_SELECTED` or `PickMultipleVisualMedia` fallback on API 30–33), or *Skip for now* (enters app cleanly with an empty state and "Review access" banner).
- **Files / Components:** `feature/onboarding/Onboarding.kt` (`OnboardingScreen`), `MainActivity.kt` (`Permissions`, `Access`), `app/AppNav.kt`.
- **Data / APIs:** `far_settings` DataStore (`onboardingDone`), `ActivityResultContracts.RequestMultiplePermissions`, `PickMultipleVisualMedia`.
- **Edge Cases & Limitations:** Recomputes `Permissions.access(ctx)` on every `ON_RESUME` so external system Settings revocations reflect immediately. On API 30–33, selecting "Choose photos to share" opens the system visual picker directly into `viewer` rather than granting persistent gallery browse access.
- **Status:** ✅ Working

### 4.2 Photos Timeline, Grid Controls & Batch Operations
- **Summary:** Paged MediaStore timeline with pinch-to-zoom grid density, date section headers, multi-select, and batch file/metadata actions.
- **User-Facing Behavior:** Scroll chronologically with `Years`, `Months`, `Days`, or `All` grouping; pinch to resize grid from 2 to 6 columns; filter by All / Photos / Videos / Favorites; sort by Taken / Added / Modified / Name / Size (ascending or descending); pull-to-refresh; long-press tiles or tap date-group headers to multi-select across sections; trigger Favorite, Add to Album, Quick Share presets (Original / PrivacyClean / Compact 1600px / Messaging 1080px), Batch Resize/Convert, Batch Sequential Rename, Creation Studio (Collage/PDF), Compare (2 items), or System Trash.
- **Files / Components:** `feature/gallery/GalleryScreen.kt`, `core/media/MediaRepository.kt` (`GalleryViewModel`, `MediaRepository`), `core/media/MediaDataSource.kt`, `core/media/SelectionStore.kt`, `core/media/BatchMediaOps.kt`, `app/BatchDialogs.kt`, `app/AppNav.kt`.
- **Data / APIs:** `ContentResolver` MediaStore queries + Paging 3 (`PagingSource`), Room `selection_session` (survives SQLite `IN` bind limits via 400-ID chunking), `MediaStore.createTrashRequest`.
- **Edge Cases & Limitations:** `MediaStore.createTrashRequest` delegates confirmation to the Android OS sheet (cancel returns safely without mutation). Custom `Rename` creates renamed copies/modifies MediaStore display name depending on API write ownership (`⚠️ UNCLEAR — verify exact behavior of BatchMediaOps.renameMedia on third-party-owned MediaStore items`).
- **Status:** ✅ Working

### 4.3 Albums, On-Device Memories & System Collections
- **Summary:** Custom local albums, rule-based "On this day" / "Recent highlights" memories, and smart system collections.
- **User-Facing Behavior:** Create, rename, pin, set cover photo, reorder/add/remove items, filter (`All`, `Pinned`, `Non-empty`), and sort (`Pinned`, `Newest`, `Most items`, `A–Z`) virtual albums without duplicating underlying files. View auto-generated "On this day (Year)" or "Recent highlights" memory cards, and open system collections: Favorites, Recently Viewed, Videos, Screenshots, Camera, Storage & Cleanup, Duplicates, Recently Deleted, and Excluded Folders.
- **Files / Components:** `feature/albums/LibraryScreens.kt` (`AlbumsScreen`, `AlbumListLogic`, `MemoryRules`, `SystemCollection`), `app/LibraryDetailScreens.kt`, `core/database/Db.kt` (`AlbumDao`, `RecentView`), `app/AppNav.kt`.
- **Data / APIs:** Room tables `album`, `album_media`, `favorite`, `recent_view`, `media_asset`; MediaStore rows (`libraryRows`).
- **Edge Cases & Limitations:** "Memories" can be disabled in Settings (`memoriesEnabled`). Virtual albums store MediaStore IDs; if a photo is deleted externally, `MediaAssetEntity` reconciliation (`MediaScanner`) prunes or marks entries stale.
- **Status:** ✅ Working

### 4.4 Offline Smart Search & On-Device OCR Indexing
- **Summary:** Natural-language offline search across filenames, relative paths, user `#tags`, and ML Kit-extracted image text.
- **User-Facing Behavior:** Search via natural tokens (e.g., `"receipts last month >5mb #tax"`, `"2024"`, `"videos last week"`, quoted exact phrases) or visual filter pills (Scope: All/Photos/Videos/Screenshots/Favorites; Date: Any/7d/30d/This Year/Older; Size: >5MB/>25MB/>100MB; Tag chips). Save named searches, inspect recent search history, view live OCR indexing progress percentage, or trigger manual "Scan now".
- **Files / Components:** `feature/albums/SearchQueryParser.kt`, `feature/albums/LibraryScreens.kt` (`SearchScreen`), `core/media/OcrIndexer.kt`, `core/media/OcrWorkManager.kt` (`OcrIndexWorker`, `OcrScheduler`), `core/database/Db.kt` (`OcrDao` FTS4, `TagDao` FTS4, `MediaAssetDao` FTS4, `SavedSearchDao`).
- **Data / APIs:** Room FTS4 virtual tables (`ocr_fts`, `tag_fts`, `media_asset_fts`), WorkManager (`OcrIndexWorker`), bundled `com.google.mlkit:text-recognition:16.0.1`.
- **Edge Cases & Limitations:** Respects `FolderRuleEntity` (`excludedFromOcr`, `hidden`, `excludedFromTimeline`) and `s.ocrEnabled`. OCR only recognizes Latin script text (`TextRecognizerOptions.DEFAULT_OPTIONS`) and requires `Access.Full` or `Access.Selected` (only granted items can be indexed).
- **Status:** ✅ Working

### 4.5 Media Viewer, Quick EXIF, RGB Histogram & Side-by-Side Compare
- **Summary:** Full-screen swipe pager with gesture zoom, metadata inspection, offline GPS display, RGB histogram, tagging, and photo comparison.
- **User-Facing Behavior:** Swipe between photos/videos, pinch/double-tap up to 6x zoom, vertical swipe-down to dismiss, toggle immersive chrome, run 4-second auto slideshow, favorite, add tags, add to albums, run single-photo OCR copy, inspect Quick EXIF pill & full Details bottom sheet (resolution, size, path, date, camera EXIF, offline GPS coordinates with copy & `geo:` chooser), overlay live R/G/B/Luma `HistogramOverlay` with shadow/highlight clipping %, open Compare view (synchronized zoom/pan or split curtain slider with Keep Left / Keep Right actions), or share with default EXIF-strip option.
- **Files / Components:** `feature/viewer/ViewerScreen.kt`, `feature/viewer/CompareScreen.kt`, `core/media/ExifScrubber.kt`, `core/media/HistogramEngine.kt`, `app/LibraryDetailScreens.kt` (`MediaDetailsSheetContent`), `app/BatchDialogs.kt`.
- **Data / APIs:** Coil image decoding, `ExifInterface`, Room `TagDao`, `FavoriteDao`, `OcrDao`, `HistoryDao`.
- **Edge Cases & Limitations:** Displays an explicit `ErrorCard` with "Open with…" fallback when encountering corrupt files or codecs unsupported by the device rather than showing a blank tile. `CompareScreen` requires 2 photo IDs (`compare/{leftId}/{rightId}`).
- **Status:** ✅ Working

### 4.6 Video Playback, Frame Grabber, Trimmer & Picture-in-Picture
- **Summary:** Media3 ExoPlayer video viewer with speed presets, audio track selection, frame capture, on-device MP4 trimming, and PiP.
- **User-Facing Behavior:** Play/pause, +/-10s seek with flash feedback, scrub timeline, cycle playback speed (`0.5x`, `1x`, `1.5x`, `2x`), switch embedded audio tracks, remember and resume last playback position (`far_video_positions` DataStore), enter Picture-in-Picture (`PictureInPictureParams`), grab high-res still frame to Pictures/MediaStore (`FrameGrabber`), or trim start/end range and optionally mute audio (`VideoTrimmer` via Media3 `Transformer`).
- **Files / Components:** `feature/video/VideoPlayer.kt` (`VideoPlayer`, `FrameGrabber`, `VideoTrimmer`, `TrimPanel`), `feature/settings/SettingsScreen.kt` (`VideoPositionStore`).
- **Data / APIs:** Media3 `ExoPlayer`, `Transformer`, `MediaMetadataRetriever`, `MediaStore`, DataStore `far_video_positions`.
- **Edge Cases & Limitations:** Live hardware video decoding/encoding codecs are untested in the container environment (JVM/Robolectric only). `FarApplication.onCreate()` sweeps orphaned `trim_*.mp4` temp cache files on cold boot.
- **Status:** ⚠️ Partial (Implemented and compiles cleanly; live hardware ExoPlayer/Transformer decode & PiP unverified on physical device)

### 4.7 Non-Destructive Photo Editor & Creation Studio (Collage / PDF)
- **Summary:** Recipe-backed photo editor plus multi-image JPEG collage and PDF photobook/contact-sheet generator.
- **User-Facing Behavior:**
  - *Editor:* Adjust Brightness, Contrast, Saturation, Warmth, Vignette; apply 8 presets (`Original`, `Vivid`, `WarmFilm`, `Matte`, `CoolCrisp`, `Noir`, `DocumentScan`, `GoldenHour`) with live preview thumbnails; drag-handle freeform crop + aspect presets (`1:1`, `4:3`, `3:2`, `16:9`, `Passport 35:45`, `Wallpaper 9:16`); straighten (`-45°`..`+45°` with auto-fit scaling); rotate 90°/flip horizontally; toggle live Histogram; hold-to-compare before/after; Undo/Redo; Copy & Paste `EditRecipe` across photos; export non-destructive copy (`EDIT_*.jpg`) or side-by-side split comparison (`SPLIT_*.jpg`), stripping EXIF GPS by default.
  - *Creation Studio:* Combine 2–9 selected images into JPEG collages (`CollageEngine`) or single/multi-page PDF photo books & contact sheets (`PdfExporter`).
- **Files / Components:** `feature/editor/EditorScreen.kt` (`EditState`, `EditHistory`, `EditorEngine`), `feature/editor/CollageEngine.kt`, `feature/editor/PdfExporter.kt`, `feature/editor/CreationStudioDialog.kt`, `core/database/Db.kt` (`EditRecipeDao`).
- **Data / APIs:** Android `Canvas`, `ColorMatrix`, `ImageDecoder`, `PdfDocument`, `ExifInterface`, Room `edit_recipe` table, MediaStore output inserts.
- **Edge Cases & Limitations:** Edits never overwrite the original photo; recipes are saved in Room keyed by `mediaId` + `sourceSize`. Exported JPEGs respect `FarImageSampling` / OOM bounds (`farCatching`).
- **Status:** ✅ Working

### 4.8 Camera (`FarCameraManager`)
- **Summary:** CameraX viewfinder with exactly 4 honest modes (`Video`, `Photo`, `Square`, `Scan`), Camera2 hardware inspection, QR parsing, and Scan-to-PDF.
- **User-Facing Behavior:** Switch between `Video`, `Photo`, `Square` (1:1 crop), and `Scan` modes; pinch/tap lens zoom stops (0.5x/1x/2x/5x gated by actual min/max zoom); Flash (`Off`/`Auto`/`On`/Torch); EV exposure slider with `0.0 EV` reset; tap-to-focus + AE/AF lock; rule-of-thirds Grid; live sensor Horizon Level; capture Timer (`0/3/5/10s`); Burst shutter mode; front/back camera flip + selfie mirror toggle; hardware Volume-Up/Down shutter; live ML Kit QR/barcode scanner overlay (`QrParser` handling URLs, Wi-Fi strings, contacts, text); Scan-to-PDF export (`PdfExporter`); inspect Camera2 hardware badge (HW level, RAW support, max FPS, OIS, focal lengths). Stops active recording safely on `ON_STOP`.
- **Files / Components:** `feature/camera/CameraScreen.kt` (`CameraMode`, `CameraScreen`), `feature/camera/CameraManager.kt` (`FarCameraManager`, `CameraViewModel`, `probeCamera2Details`), `feature/camera/QrParser.kt`, `CameraActivity.kt`.
- **Data / APIs:** CameraX `LifecycleCameraController`, `android.hardware.camera2.CameraManager`, `SensorManager` accelerometer/gravity, ML Kit `BarcodeScanning`, MediaStore (`MediaScanner.markCapturedByFar`).
- **Edge Cases & Limitations:** Explicitly implements **only 4 modes** (`Video`, `Photo`, `Square`, `Scan`); `Portrait` and `SloMo` modes do not exist (see `CAMPAIGN_AUTHORITY.md`). Live Camera2 hardware streaming, focus/metering, and video recording cannot be run in the container without physical/emulator camera hardware.
- **Status:** ⚠️ Partial (Fully implemented & Robolectric UI/QR logic tested; live hardware capture untested on physical device)

### 4.9 Duplicates, Burst Best-Frame & Blur Review
- **Summary:** Three-mode photo tidy workflow finding exact duplicates, burst sequences, and blurry shots.
- **User-Facing Behavior:** Scan library in 3 tabs:
  1. *Exact Duplicates:* Groups files with identical size + SHA-256 hash (`DuplicateFinder`), lets users auto-mark extra copies (`DuplicateLogic.smartSelectExtraCopies` keeping favorites/in-album/newest) and see reclaimable bytes before trashing.
  2. *Bursts:* Groups rapid-fire timestamp/resolution clusters (`BurstDetector`) and suggests the sharpest/best frame.
  3. *Blurry Photos:* Scores image sharpness via Laplacian variance (`BlurDetector`) to highlight out-of-focus candidates for cleanup.
- **Files / Components:** `feature/duplicates/Duplicates.kt` (`DuplicateFinder`, `BurstDetector`, `BlurDetector`, `DuplicateLogic`, `DuplicatesScreen`), `app/AppNav.kt`.
- **Data / APIs:** `ContentResolver`, `MessageDigest` SHA-256, downsampled `Bitmap` pixel variance, `MediaStore.createTrashRequest`.
- **Edge Cases & Limitations:** Full-library SHA-256 and Laplacian blur scans run on-demand in IO coroutines without persistent hash caching in `MediaAssetEntity.sha256` during initial scan (`MediaAssetEntity` has a `sha256` column, though `MediaScanner.syncIncremental` leaves it `null`), meaning repeat scans recompute hashes.
- **Status:** ✅ Working

### 4.10 SAF File Manager (`Far Files`) & Opt-In `FarDocumentsProvider`
- **Summary:** Adaptive file manager for SAF folder grants with safe ZIP handling, previewers, code editor, and opt-in read-only DocumentsProvider.
- **User-Facing Behavior:**
  - *Browse & Organize:* Persistable SAF folder grants (`Add folder…`), Starred files/folders, Pinned shortcuts, Grid/List toggle, Sort (`Name`/`Size`/`Type`/`Modified`), hidden dot-file toggle, breadcrumb navigation, recursive subfolder search, copy/cut/paste with pre-flight space check + conflict resolution (`Rename`/`Replace`/`Skip`), create folder, rename, batch ZIP create/extract, delete, share, and file properties with SHA-256 checksum calculation. Desktop/tablet screens (`>= 840.dp`) use a multi-pane sidebar + content layout.
  - *Built-in Previewers (`FilePreview.kt`):* `PdfRenderer` multi-page PDF viewer, Text/Code viewer with Find-in-file line filtering and UTF-8 editing/save, Read-only Binary Hex dump inspector (`000000` offset + magic byte signature detection), ZIP archive contents inspector.
  - *Opt-in DocumentsProvider (`FarDocumentsProvider`):* Users can explicitly toggle "Expose to system picker" per SAF folder grant (`ExposedDocumentsStore`); exposed roots become browsable read-only in Android's system file picker (`${applicationId}.documents`).
- **Files / Components:** `feature/files/FilesScreen.kt`, `feature/files/FilesViewModel.kt`, `feature/files/FilePreview.kt`, `core/storage/DocumentOps.kt` (`DocumentOps`, `SafeZip`, `Checksums`), `core/storage/FarDocumentsProvider.kt`, `core/storage/FileTransferWorker.kt`, `app/LibraryDetailScreens.kt` (`FilesTab`).
- **Data / APIs:** `DocumentsContract`, `DocumentFile`, `PdfRenderer`, `ZipInputStream`/`ZipOutputStream` (`SafeZip` blocks `../` zip-slip and zip bombs), Room `folder_grant`, `file_favorite`, `operation_item`, DataStore `pinnedFolders`, SharedPreferences `far_exposed_documents`.
- **Edge Cases & Limitations:** `FileTransferWorker` (WorkManager background queue) exists, **but `FilesViewModel` never calls `FileTransferWorker.enqueue()`**—transfers instead run directly inside `viewModelScope` (`opJob`), so navigating away/killing `MainActivity` interrupts active transfers (recorded via `operation` / `operation_item` journal). Live cross-app SAF picker UX unverified outside Robolectric.
- **Status:** ⚠️ Partial (Core SAF ops, previews, and Robolectric tests work; WorkManager queue not wired and live device SAF handoffs unverified)

### 4.11 Storage Analyzer, Folder Rules & Trash Manager
- **Summary:** Disk breakdown, cleanup suggestions, per-folder visibility/OCR exclusions, and system Recently Deleted manager.
- **User-Facing Behavior:**
  - *Storage Analyzer:* Displays Category Breakdown bar (Videos, Camera, Screenshots, Other), Folder Treemap slices, Tidy Suggestions (e.g., old Screenshots > 30 days, Large Videos > 25 MB), Large Files filter (`>1MB`, `>5MB`, `>10MB`, `>25MB`, `>100MB`), multi-select trash with projected reclaimable bytes, and an honest notice explaining Android prevents reading third-party app caches.
  - *Folder Visibility & Exclusions:* Toggle per-folder rules (`Hidden` / hide from gallery & search, `Exclude from timeline`, `Exclude from OCR indexing`) with explicit notice that exclusion is a filter, not encryption.
  - *Trash Manager:* Lists `IS_TRASHED = 1` MediaStore items for Restore (`createTrashRequest(..., false)`) or Permanent Delete (`createDeleteRequest`).
- **Files / Components:** `feature/storage/StorageAnalyzerScreen.kt`, `feature/storage/TrashManagerScreen.kt`, `app/LibraryDetailScreens.kt` (`ExcludedFoldersScreen`), `core/database/Db.kt` (`FolderRuleDao`, `FolderDao`).
- **Data / APIs:** `libraryRows`, MediaStore `MediaColumns.IS_TRASHED`, Room `folder_rule`, `excluded_folder`.
- **Edge Cases & Limitations:** Requires `Access.Full` or `Access.Selected` to list MediaStore files; third-party app cache inspection is intentionally omitted due to Android scoped storage constraints.
- **Status:** ✅ Working

### 4.12 System Intents, Widgets, Quick Settings Tile, Settings & Localization
- **Summary:** Full system Android intent integration, home widget, QS theme tile, searchable settings, and English + Urdu (RTL) localization.
- **User-Facing Behavior:**
  - Handles incoming `VIEW`, `EDIT`, `SEND`, `SEND_MULTIPLE`, `GET_CONTENT`, `PICK`, `PICK_IMAGES`, `IMAGE_CAPTURE`, `VIDEO_CAPTURE`, `farGallery://` shortcuts (`camera`, `favorites`, `search`), and directory intents (`vnd.android.document/directory`, `resource/folder`, `inode/directory`). Validates incoming streams via `IncomingMediaResolver` (magic-byte sniffing, 0-byte rejection, filename sanitization, max 500 items).
  - Provides Home Screen `LibraryStatsWidgetProvider` (Photo/Video/Favorite counts + total size + Gallery/Camera/Search buttons) and Quick Settings `ThemeTileService` cycling `System -> Light -> Dark -> Amoled`.
  - Searchable Settings screen covering Default App role diagnostics (`DefaultApps`), Appearance (Theme mode, 6 curated accents, Android 12+ Dynamic Color, Reduce Motion, Reduce Transparency, Haptics), Photos (grid columns, trash retention display, disk cache MB `64–1024`, OCR toggle, Memories toggle, resume video), Camera (volume-key shutter, mirror selfie, grid), Privacy/Data (`MetadataBackup` JSON export/import), Diagnostics & Recovery (`LocalDiagnostics`, operation history, quarantine items, DB recovery report export), Language selector (`System`, `en`, `ur` RTL), and Debug Fixtures (debug builds only).
- **Files / Components:** `app/IntentRouter.kt`, `core/common/AppErrors.kt` (`IncomingMediaResolver`), `app/LibraryStatsBridge.kt`, `feature/settings/SettingsScreen.kt`, `res/xml/shortcuts.xml`, `res/values/strings.xml`, `res/values-ur/strings.xml`.
- **Data / APIs:** DataStore `far_settings`, SharedPreferences `far_widget_stats`, `AppCompatDelegate.setApplicationLocales`, `AppWidgetProvider`, `TileService`.
- **Edge Cases & Limitations:** `values-ur/strings.xml` (590 lines) slightly trails `values/strings.xml` (613 lines), leaving some newer P03/P04 error/recovery strings falling back to English.
- **Status:** ✅ Working

### 4.13 Crash-Safe Database Recovery, Metadata Backup & Local Diagnostics
- **Summary:** Non-destructive SQLite salvage engine, crash-loop safe mode, local metadata JSON backup, and privacy-safe diagnostic logs.
- **User-Facing Behavior:**
  - *DB Recovery (`DbRecoveryHostScreen` & `DbRecoveryEngine`):* Automatically intercepts corrupt SQLite headers, open/migration failures, or downgrades; saves a WAL-checkpointed snapshot to `filesDir/snapshots/`; salvages albums, favorites, tags, rules, recipes, saved searches, and folder grants into a rebuilt DB; blocks downgrades cleanly with a clear error card instead of wiping data; surfaces a recovery summary screen with JSON details and allows re-inspecting/exporting reports from Settings.
  - *Crash-Loop Safe Mode:* `CrashLoopTracker` detects repeated startups crashing within 10s (`3` crashes) and boots into Safe Mode (pausing background `MediaScanner` and `OcrScheduler` and showing `RecoveryBanner` until cleared).
  - *Metadata Backup:* Exports/imports Albums, Favorites, Tags, Folder exclusions/rules, Saved searches, Edit recipes, and select settings as versioned JSON via SAF, relinking MediaStore IDs using fallback keys (`relativePath`/`displayName`/`sizeBytes`) when IDs change across devices.
  - *Local Diagnostics:* Stores up to 30 sanitized error events + 200 ring-buffer breadcrumbs locally (strictly stripping URIs, filenames, GPS, and OCR text) with clipboard copy and `.txt` export to `Downloads/Far Gallery` (`far_diagnostics_*`).
- **Files / Components:** `core/database/Db.kt`, `core/database/DbRecoveryEngine.kt`, `core/database/DbSnapshotManager.kt`, `core/database/MetadataBackup.kt`, `feature/recovery/DbRecoveryScreen.kt`, `core/common/AppErrors.kt` (`LocalDiagnostics`, `CrashLoopTracker`).
- **Data / APIs:** Room `SupportSQLiteOpenHelper.Factory` wrapper, `PRAGMA integrity_check`, SAF `CreateDocument`/`OpenDocument`, MediaStore `Downloads` collection.
- **Edge Cases & Limitations:** **Schema snapshot `4.json` is missing** from `app/schemas/com.example.core.database.FarDatabase/` (`1.json`, `2.json`, `3.json`, `5.json` exist; see §9).
- **Status:** ✅ Working

### 4.14 Private Vault & App Lock (Decommissioned / Unwired)
- **Summary:** Hardware-backed Vault cryptography and tables exist on disk, but the Vault UI was removed per owner decision and App Lock UI has not yet been built.
- **User-Facing Behavior:** Currently **not accessible anywhere in the UI**. Users cannot open a Private Vault or enable App Lock in Settings; however, existing `vault_item` and `identity_doc` tables are preserved during DB migrations/recovery, and "Excluded Folders" (`Hidden` rule) exists as a non-encrypted gallery filter.
- **Files / Components:** `core/vault/VaultCrypto.kt` (`VaultCrypto`, `VaultPinStore`), `core/vault/VaultRepository.kt`, `core/database/Db.kt` (`VaultItemEntity`, `IdentityDocEntity`, `VaultDao`, `IdentityDocDao`), `FAR_DECISIONS.md`, `res/values/strings.xml` (`vault_*` & `about_offline_note`).
- **Data / APIs:** Android Keystore AES-256-GCM, `vault_security` DataStore, `androidx.biometric` dependency.
- **Edge Cases & Limitations:** `FAR_DECISIONS.md` records `vault = OFF confirmed` (Nov 4, 2026) instructing to remove Vault UI and instead implement **App Lock** and Hidden albums. App Lock (`BiometricPrompt` gate) has not yet been wired into `AppNav.kt` / `SettingsScreen.kt`, while `strings.xml` (`about_offline_note`, `vault_*`) and `SettingsScreen.kt` search keywords (`"biometric"`, `"pin"`) still contain stale Vault/Biometric copy.
- **Status:** ⚠️ Partial (Vault intentionally disabled; crypto backend + DB schema remain orphaned; App Lock not yet implemented)

---

## 5. UI / UX

### Screen-by-Screen Inventory

| Route / Host | Composable / Activity | Purpose |
|---|---|---|
| `MainActivity` -> `"onboarding"` | `OnboardingScreen` (`feature/onboarding/Onboarding.kt`) | 3-page welcome & scoped media permission chooser |
| `MainActivity` -> `"main"` (Tab `Photos` / `Library`) | `GalleryScreen` (`feature/gallery/GalleryScreen.kt`) | Primary media timeline grid, pinch 2–6 columns, filter/sort drawer, batch selection bar |
| `MainActivity` -> `"main"` (Tab `Photos` / `Albums`) | `AlbumsScreen` (`feature/albums/LibraryScreens.kt`) | Memories horizontal carousel, system collections pills, 2-column custom albums grid |
| `MainActivity` -> `"main"` (Tab `Photos` / `Search`) | `SearchScreen` (`feature/albums/LibraryScreens.kt`) | Natural-language search bar, scope/date/size/tag filters, OCR status card, saved & recent searches |
| `MainActivity` -> `"main"` (Tab `Camera`) | `CameraHost` -> `CameraScreen` (`feature/camera/CameraScreen.kt`) | Embedded Camera tab sharing `CameraViewModel` + viewfinder & mode switcher |
| `MainActivity` -> `"main"` (Tab `Files`) | `FilesTab` -> `FilesScreen` + `FilePreview` (`feature/files/`) | SAF folder sidebar/places, breadcrumbs, file list/grid, HEX/Text/PDF/ZIP previewers |
| `MainActivity` -> `"album/{albumId}"` | Custom album detail grid (`AppNav.kt`) | Paged/filtered grid of items in a user album with add/remove/cover actions |
| `MainActivity` -> `"collection/{kind}"` | `SubCollectionHeader` + grid (`AppNav.kt`, `TrashManagerScreen`) | Favorites, Recently Viewed, Videos, Screenshots, Camera, Memory slices, or Trash Manager |
| `MainActivity` -> `"compare/{leftId}/{rightId}"` | `CompareScreen` (`feature/viewer/CompareScreen.kt`) | Side-by-side sync-zoom or split-curtain photo comparison |
| `MainActivity` -> `"duplicates"` | `DuplicatesScreen` (`feature/duplicates/Duplicates.kt`) | 3-tab tidy screen: Exact Duplicates, Bursts, Blurry Photos |
| `MainActivity` -> `"excluded"` | `ExcludedFoldersScreen` (`app/LibraryDetailScreens.kt`) | Per-folder Hidden / Timeline Exclusion / OCR Exclusion switches |
| `MainActivity` -> `"viewer"` | `ViewerScreen` (`feature/viewer/ViewerScreen.kt`) | Swipe pager for photos/videos, zoom, EXIF, RGB histogram, tags, OCR, details sheet, VideoPlayer |
| `MainActivity` -> `"camera"` | `CameraHost` (`CameraActivity.kt` / `AppNav.kt`) | Dedicated route for camera navigation from `NavHost` |
| `MainActivity` -> `"editor/{uri}?mediaId={mediaId}"` | `EditorScreen` (`feature/editor/EditorScreen.kt`) | Full-screen non-destructive photo editor |
| `MainActivity` -> `"storage"` | `StorageAnalyzerScreen` (`feature/storage/StorageAnalyzerScreen.kt`) | Category bar, folder slices, cleanup suggestions, large files selector |
| `MainActivity` -> `"settings"` | `SettingsScreen` (`feature/settings/SettingsScreen.kt`) | Searchable app preferences, default role probe, backup/restore, diagnostics, language |
| `MainActivity` -> `"debug_fixtures"` (Debug only) | `DebugFixturesScreen` (`debug/debug/DebugFixturesScreen.kt`) | Generate 1k–100k synthetic `media_asset` rows, inspect perf budgets, test UI error showcase |
| Full-screen Overlay (when active) | `DbRecoveryHostScreen` (`feature/recovery/DbRecoveryScreen.kt`) | Intercepts `FarApp` when `DbRecoveryStateBus.phase` is Restoring / Completed / Blocked / StorageFull |
| `CameraActivity` | `CameraHost` -> `CameraScreen` (`CameraActivity.kt`) | Separate launcher task for Far Camera & `IMAGE_CAPTURE`/`VIDEO_CAPTURE` system intents |

### Component Library & Design System
Custom M3 + translucent glass primitives (`ui/`):
- **Surfaces & Chrome:** `Modifier.glass(state, shape, kind)` (`ui/glass/Glass.kt` — `GlassKind.Bar`, `Chip`, `Sheet`, `Overlay`), `FarTopBar`, `FarFilterPill`, `FarFilterDrawer`, `GlassBottomBar`, `GlassNavRail`, `PhotosSubNavBar`.
- **Feedback & States:** `ErrorCard`, `InlineErrorText`, `FarErrorBoundary`, `ErrorKindShowcase`, `EmptyState` (`EmptyReason`), `Modifier.skeleton()`, `OperationProgressSheet`, `GlassToast`, `RecoveryBanner`.
- **Branding & Icons:** `FarLogo` (`ui/brand/FarLogo.kt`), `FarIcons` (`ui/theme/FarIcons.kt`, centralized Material Filled/Outlined/AutoMirrored icon mappings).

### Color Palette, Typography & Spacing (`ui/theme/Theme.kt`)
- **Theme Modes (`ThemeMode`):** `System`, `Light`, `Dark`, `Amoled`, `HighContrast` (+ Android 12+ `dynamicLightColorScheme`/`dynamicDarkColorScheme` opt-in). Contrast invariants are post-enforced by `enforceThemeContrast(...)`.
- **Curated Accents (`FarPalette`):**
  - `Slate = #476A94` (default), `Blue = #0A84FF`, `Green = #2FA858`, `Orange = #E68A00`, `Purple = #9F5AF2`, `NeonCyan = #00E5FF`, `NeonPink = #FF2A85`
  - Camera tokens: `CameraYellow = #FFD60A`, `RecordRed = #FF3B30`
- **Core Surface Hexes:**
  - Light: background `#FAFAFC`, surface `#FFFFFF`, surfaceVariant `#EEF0F4`, onBackground `#0B0B0F`, onSurfaceVariant `#4A4A52`, error `#D93025`, success `#1B873B`, warning `#A85700`, info `#0A66C2`.
  - Dark: background `#0B0B0F`, surface `#17171B`, surfaceVariant `#24242A`, onSurfaceVariant `#BDBDC5`, error `#FF453A`, success `#34C759`, warning `#FFB340`, info `#64B5F6`.
  - AMOLED: background `#000000`, surface `#0B0B0E`, elevatedSurface `#0E0E12`, surfaceVariant `#16161B`, onSurfaceVariant `#C2C2CA`.
- **Typography (`FarTypography`, bundled `.ttf` in `res/font/`):**
  - `DisplayFont`: `Space Grotesk` (`displayLarge` 32sp/38sp Bold, `headlineMedium` 22sp/28sp SemiBold)
  - `BodyFont`: `Plus Jakarta Sans` (`titleMedium` 17sp SemiBold, `bodyLarge` 16sp, `bodyMedium` 14sp, `labelMedium` 12sp Medium)
  - `MonoFont`: `JetBrains Mono` (used in hex viewer, EXIF/diagnostics, error codes/counts)
- **Shapes (`FarShapes`):** `extraSmall=2.dp`, `small=8.dp`, `medium=14.dp`, `large=22.dp`, `extraLarge=28.dp`.
- **Spacing (`FarSpacing`):** `screenPadding=16.dp`, `sectionGap=12.dp`, `itemGap=8.dp`, `tightGap=4.dp`, `minTouch=48.dp`, `bottomNavHeight=56.dp`, `bottomDockClearance=96.dp`.

### Layout, Navigation, Accessibility & Motion
- **Navigation Model:** 3 primary destinations (`FarTab.Photos`, `FarTab.Camera`, `FarTab.Files`). Under `Photos`, a segmented top pill (`PhotosSubNavBar`) switches between `Library`, `Albums`, and `Search`. Secondary flows push onto `NavHost` with explicit `BackHandler` interceptors so selection, active search, or sub-tabs unwind cleanly before exiting.
- **Responsiveness:** Adapts via `BoxWithConstraints` rather than hardcoded screen pixels (`maxWidth >= 600.dp` switches `GlassBottomBar` to side `GlassNavRail` in `AppNav.kt`; `maxWidth >= 840.dp` switches `FilesScreen` to desktop-style dual-pane sidebar + content).
- **Accessibility:** Enforces `48.dp` minimum touch targets (`FarSpacing.minTouch`), descriptive `contentDescription`, semantic `Role.Tab`/`selected`/`liveRegion`/`progressBarRangeInfo`, `HighContrast` `ThemeMode`, OS `ANIMATOR_DURATION_SCALE` observer (`rememberSystemReducedMotion`), `reduceTransparency` glass bypass, full RTL layout support (`android:supportsRtl="true"`, `values-ur`), and deterministic `Modifier.testTag(...)` strings across interactive controls.
- **Animations & Glass:** Uses `FarMotion.spatial` (`spring(0.82f, 380f)` or `tween(80)` when reduced motion is active) and `FarMotion.effects` (`tween(180)` / `60ms`). Translucent `Modifier.glass()` applies `RenderEffect` blur (24.dp) on API 31+ (`S+`) and clean gradient/tint fallbacks on API 30 (`R`) or when `reduceTransparency` / `HighContrast` is enabled.
- **Overall Look & Feel:** Crisp, media-first, high-contrast minimalist aesthetic inspired by Apple Photos / Google Photos, iPhone Camera, and Nautilus/Files, using floating translucent frosted bars over edge-to-edge media canvases.

---

## 6. Data & State

### Room Database (`FarDatabase` v5, `app/src/main/java/com/example/core/database/Db.kt`)
Database file: `far.db`, WAL mode, `exportSchema = true`, explicit non-destructive migrations `MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4`, `MIGRATION_4_5` (`ALL_MIGRATIONS`).

| Table (`@Entity`) | Entity Class | Key Fields & Purpose |
|---|---|---|
| `album` | `AlbumEntity` | `id` (PK), `name`, `description`, `createdAt`, `pinned`, `sortOrder`, `coverMediaId` |
| `album_media` | `AlbumMediaRef` | `albumId`, `mediaId` (composite PK), `position` |
| `favorite` | `FavoriteEntity` | `mediaId` (PK), `addedAt` |
| `tag` / `tag_fts` | `TagEntity`, `TagFtsEntity` | `id` (PK), `name`, `color` + FTS4 tag name index |
| `media_tag` | `MediaTagRef` | `mediaId`, `tagId` (composite PK) |
| `excluded_folder` | `ExcludedFolder` | `relativePath` (PK) — legacy timeline exclusion table |
| `recent_view` | `RecentView` | `mediaId` (PK), `viewedAt` |
| `search_history` | `SearchHistory` | `query` (PK), `at` |
| `saved_search` | `SavedSearch` | `id` (PK), `name`, `queryJson` |
| `folder_grant` | `FolderGrant` | `treeUri` (PK), `displayName`, `addedAt`, `lastValidated` |
| `file_favorite` | `FileFavorite` | `documentUri` (PK), `name` |
| `edit_recipe` | `EditRecipe` | `id` (PK), `mediaId` (idx), `sourceSize`, `operationsJson`, `outputUri`, `version`, `updatedAt` |
| `ocr_index` / `ocr_fts` | `OcrIndexEntity`, `OcrFtsEntity` | `mediaId` (PK), `mediaUri`, `extractedText`, `indexedAt` + FTS4 text index |
| `media_asset` / `media_asset_fts` | `MediaAssetEntity`, `MediaAssetFtsEntity` | Canonical MediaStore index (`mediaStoreId` PK, `contentUri`, `displayName`, `relativePath`, `mimeType`, `sizeBytes`, `width`, `height`, `durationMs`, `sha256`, `capturedByFar`, `isTrashed`, `dateTakenMs`, `dateModifiedSec`, `lastSeenAt`, `availability`) + FTS4 |
| `selection_session` | `SelectionSessionEntity` | `sessionId`, `mediaId` (composite PK), `addedAt` — scalable large multi-select store |
| `folder_rule` | `FolderRuleEntity` | `relativePath` (PK), `hidden`, `excludedFromTimeline`, `excludedFromOcr`, `updatedAt` |
| `scan_checkpoint` | `ScanCheckpointEntity` | `scope` (PK), `lastSyncedAt`, `lastGeneration`, `lastMediaId`, `scannedCount` |
| `quarantine_item` | `QuarantineItemEntity` | `sourceUri` (PK), `displayName`, `reason`, `errorCode`, `createdAt` |
| `operation` | `OperationRecord` | `id` (PK), `type`, `status`, `done`, `total`, `errorCode`, `updatedAt` |
| `operation_item` | `OperationItemEntity` | `id` (PK), `operationId` (idx), `sourceUri`, `destUri`, `status`, `errorCode`, `updatedAt` |
| `vault_item` | `VaultItemEntity` | *(Dormant/Vault OFF)* `id` (PK), `encryptedFileName`, `ivHex`, `originalName`, `mimeType`, `sizeBytes`, `isVideo`, `width`, `height`, `createdAt`, `originalUri` |
| `identity_doc` | `IdentityDocEntity` | *(Dormant/Vault OFF)* `id` (PK), `docType`, `title`, `holderName`, `docNumberCipherB64`, `docNumberIvHex`, `issuer`, `issuedDateMs`, `expiryDateMs`, notes/front/back cipher fields |

### Preferences, Caches & Local Files
- **DataStore (`far_settings`):** `FarSettings` (`theme`, `accentIndex`, `dynamicColor`, `reduceMotion`, `reduceTransparency`, `haptics`, `gridColumns`, `onboardingDone`, `trashDays`, `resumeVideo`, `stripLocationOnShare`, `volumeKeyShutter`, `mirrorSelfie`, `cameraGrid`, `ocrEnabled`, `memoriesEnabled`, `languageTag`, `albumSort`, `pinnedFolders`, `diskCacheMb`). Uses `ReplaceFileCorruptionHandler { emptyPreferences() }`.
- **DataStore (`far_video_positions`):** `VideoPositionStore` JSON map capping at 100 entries for resume timestamps (`>= 1000ms`).
- **DataStore (`vault_security`):** *(Dormant)* `VaultPinStore` PIN hash/salt/biometric toggle.
- **SharedPreferences:** `far_widget_stats` (widget counts), `far_exposed_documents` (opt-in `FarDocumentsProvider` roots), `LocalDiagnostics` / `CrashLoopTracker` prefs/files under `filesDir`.
- **Caches & Snapshots:** Coil disk cache bounded to `64–1024 MB` (default `256 MB`, memory cap 15% app heap) via `FarCacheManager`; DB corruption/migration snapshots under `filesDir/snapshots/` (max 2 retained).

### Device Providers & System APIs
- **No Network APIs:** Zero HTTP/REST/Firebase endpoints.
- **MediaStore & OS:** `MediaStore.Files` / `Images` / `Video`, `MediaStore.createTrashRequest`, `MediaStore.createDeleteRequest`, `MediaStore.Downloads`, `ContentResolver`, `ExifInterface`, `MediaMetadataRetriever`, `PdfRenderer`.
- **SAF:** `DocumentsContract`, `DocumentFile`, and custom exported `FarDocumentsProvider` (`MANAGE_DOCUMENTS` permission guard; rejects write modes `"w"`, `"wt"`, `"wa"`, `"rw"`, `"rwt"`).

### State Management Structure
- `AppViewModel` (`MainActivity.kt`): Global settings `StateFlow`, `IncomingRoute`, `IncomingMediaResolver` result, runtime `Access`, `safeMode`, `volumeShutterHandler`.
- `GalleryViewModel` (`core/media/MediaRepository.kt`): `PagingData<GalleryItem>`, `SelectionStore` (`selection`, `isSelectionRoomBacked`), `filter`, `sort`, `descending`, `zoom`, `libraryRows`, Room-backed `albums`, `favoriteIds`, `folderRules`, `quarantineItems`, `ocrCount`, `allTags`, `savedSearches`.
- `FilesViewModel` (`feature/files/FilesViewModel.kt`): `FilesUiState`, `FilesEvent` shared flow, `OperationUi`, SAF tree stack, recursive search job, clipboard (`Copy`/`Move`).
- `CameraViewModel` (`feature/camera/CameraManager.kt`): `CameraUiState`, `CameraCapabilities`, countdown/burst/QR state, `LifecycleCameraController` wrapper.
- Event Buses: `DbRecoveryStateBus` (`DbRecoveryEngine.kt`), `TransferQueueController` (`FileTransferWorker.kt`).

### Permissions Model (`AndroidManifest.xml`)
- **Removed:** `INTERNET`, `ACCESS_NETWORK_STATE`, Google DataTransport services/receivers.
- **Runtime:** `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED` (API 34+), `READ_EXTERNAL_STORAGE` (`maxSdkVersion="32"`), `ACCESS_MEDIA_LOCATION`, `CAMERA`, `RECORD_AUDIO`, `POST_NOTIFICATIONS`.
- **Provider / Backup:** `android:allowBackup="false"`, `FileProvider` (`${applicationId}.fileprovider`, non-exported), `FarDocumentsProvider` (`${applicationId}.documents`, `MANAGE_DOCUMENTS`).

---

## 7. How to Run / Build / Test / Deploy

### Prerequisites
- Linux/macOS/Windows environment with **JDK 11+** (agp `9.1.1` typically uses JDK 17/21 in Android Studio; `compileOptions` targets Java 11).
- **Android SDK** with `compileSdk = 36` (`minorApiLevel = 1` / `36.1`) and build tools installed, configured via `ANDROID_SDK_ROOT` environment variable.
- **Important:** **Do NOT create `local.properties`** in the container environment, and **use system `gradle` rather than `./gradlew`** (`gradlew` script exists at root, `README_DEV.md` explicitly notes `gradle` is required in Linux container builds).
- No API keys or `.env` secrets are required (`.env.example` contains comments only).

### Build, Lint & Test Commands
Run from the repository root:

```bash
# 1. Verify strict-offline manifest contract + assemble Debug APK
gradle :app:verifyNoInternetPermission :app:assembleDebug --console=plain
# Or using helper script:
./scripts/build_debug.sh

# 2. Run all JVM unit & Robolectric tests (14 test suites) + offline manifest check
gradle :app:verifyNoInternetPermission :app:testDebugUnitTest --console=plain
# Or using helper script:
./scripts/test_all.sh

# 3. Run Android Debug Lint + Release Kotlin compilation check
gradle :app:lintDebug :app:compileReleaseKotlin --console=plain
# Or using helper script:
./scripts/lint.sh

# 4. Run Vital Release Lint
gradle :app:lintVitalRelease --console=plain

# 5. Run instrumented tests (requires physical device or emulator with ADB; NOT available in container)
gradle :app:connectedDebugAndroidTest --console=plain
```

### Build Outputs & Deployment / Release Signing
- Debug APK output: `app/build/outputs/apk/debug/app-debug.apk` (signed with `debug.keystore` / `debugConfig`).
- Release APK/AAB requires signing environment variables defined in `app/build.gradle.kts`:
  - `KEYSTORE_PATH` (defaults to `${rootDir}/my-upload-key.jks`)
  - `STORE_PASSWORD` (alias `"upload"`)
  - `KEY_PASSWORD`
  ```bash
  gradle :app:assembleRelease --console=plain
  # or AAB:
  gradle :app:bundleRelease --console=plain
  ```
- **Deployment Target:** Google Play / Android 11+ (`minSdk 30`–`targetSdk 36`) APK/AAB distribution. Currently `isMinifyEnabled = false` on `release` buildType (`app/build.gradle.kts:42`).

---

## 8. Conventions & Code Style

- **Kotlin Style:** `kotlin.code.style=official` (`gradle.properties`).
- **Package Organization:**
  - `com.example.app` — Navigation shell (`AppNav`), intents, dialogs, home widget/QS tile.
  - `com.example.core.*` — Cross-feature infrastructure (`common`, `database`, `media`, `storage`, `vault`).
  - `com.example.feature.*` — Feature screens and domain engines (`albums`, `camera`, `duplicates`, `editor`, `files`, `gallery`, `onboarding`, `recovery`, `settings`, `storage`, `video`, `viewer`).
  - `com.example.ui.*` — Theme tokens, custom glass modifiers, shared chrome, feedback/error widgets, icons, brand logo.
  - `com.example.shared.local` — Intent guards and media source abstractions (`RoughlySameIntentGuard`, `MediaSources`, `MediaSourceReadWrapper`).
  - `app/src/debug/` vs `app/src/release/` — `DebugToolsProvider` build-variant isolation so debug fixture tooling never ships in release.
- **Naming Conventions:**
  - Compose test tags use `snake_case` (e.g., `onboarding_continue_button`, `tab_photos`, `files_hidden_pill`).
  - Error codes follow `"FG-<DOMAIN>"` (`FG-FMT`, `FG-DB-REC`, `FG-PREFS`, etc.) and are **never shown to end users** on `ErrorCard` or `GlassToast` (`FAR_RULES.md`).
  - UI strings belong in `app/src/main/res/values/strings.xml` (mirrored in `values-ur/strings.xml`).
- **Engineering Campaign Guardrails (`FAR_RULES.md`, `FAR_DECISIONS.md`, `CAMPAIGN_AUTHORITY.md`):**
  1. Never add `INTERNET`, network code, or model downloaders.
  2. Never use `deleteDatabase()` or `fallbackToDestructiveMigration()`—every Room version bump requires explicit `Migration(n, n+1)`, snapshot, and migration test.
  3. Never change `namespace = "com.example"` or `applicationId = "com.aistudio.fargallery.mnpxqv"`.
  4. Never re-add Private Vault UI without explicit `"approved: Vault"` in `FAR_DECISIONS.md`.
  5. Never add `SloMo` or `Portrait` stub modes that silently fall back to standard capture.

---

## 9. Known Issues, TODOs & Tech Debt

### TODO / FIXME / HACK Audit
- A repository-wide scan of `app/src/` found **0 `TODO`, `FIXME`, or `HACK` comments**.

### Verified Bugs, Gaps & Tech Debt
1. **Missing Room Schema `4.json` (`app/schemas/com.example.core.database.FarDatabase/`):**
   - `Db.kt` is at `version = 5` with `MIGRATION_3_4` and `MIGRATION_4_5`, yet `app/schemas/.../` currently contains `1.json`, `2.json`, `3.json`, and `5.json` (`4.json` is missing). Any test trying to open/validate schema version `4` via `MigrationTestHelper` directly against `4.json` will fail unless `4.json` is generated/checked in.
2. **Orphaned Vault Code, Dependency & Stale UI Strings (`core/vault/*`, `strings.xml`, `app/build.gradle.kts`):**
   - Vault UI was removed per `FAR_DECISIONS.md`, leaving `VaultCrypto.kt`, `VaultRepository.kt`, `VaultDao`, `IdentityDocDao`, `androidx.biometric:1.1.0`, and `VaultCryptoAndMigrationTest.kt` unused by any production UI screen.
   - `res/values/strings.xml:88` (`about_offline_note`) still claims the build `"keeps your Private Vault encrypted locally with Android Keystore"`, and `strings.xml` / `values-ur/strings.xml` retain `vault_*` strings, while `SettingsScreen.kt:354` still indexes `"biometric"` and `"pin"` in settings search even though neither setting exists.
3. **App Lock Missing (`FAR_DECISIONS.md`):**
   - `FAR_DECISIONS.md` specifies building **App Lock** and Hidden albums in place of Vault, and `Hidden` folder rules (`FolderRuleEntity`) are implemented, **but App Lock (`BiometricPrompt` lock screen + Settings toggle) is not implemented anywhere**.
4. **`FileTransferWorker` Never Invoked (`feature/files/FilesViewModel.kt`, `core/storage/FileTransferWorker.kt`):**
   - `FileTransferWorker` implements a WorkManager-backed pause/resume `operation_item` transfer queue, **but `FilesViewModel` never calls `FileTransferWorker.enqueue()`**. Transfers execute in `viewModelScope` (`opJob`), so closing the app or killing the process aborts long SAF copy/move jobs.
5. **Monolithic `AppNav.kt` (~2,209 Lines) & String-Based Routes (`app/AppNav.kt`):**
   - `AppNav.kt` handles navigation, 15+ ViewModel/remember states, album/collection/excluded-folder glue, search filtering orchestration, creation studio triggers, quick-share dialog state, and batch jobs in one 2,209-line file. It also uses untyped string routes (`"album/{albumId}"`, `"editor/{uri}?mediaId={mediaId}"`) rather than `@Serializable` Navigation Compose destinations.
6. **`GalleryScreen` Header/Item Favorite Mapping (`core/media/MediaRepository.kt:486`):**
   - `GalleryViewModel.items` maps `page.map { it.toItem(emptySet()) }` instead of binding live `favoriteIds` directly inside the paged flow (UI relies on passing `favoriteIds` separately into `GalleryScreen`), which decouples `GalleryItem.Media.isFavorite` from the backing `MediaItem` model.
7. **`MediaAssetEntity.sha256` Unused by Duplicate Finder (`core/media/MediaScanner.kt`, `feature/duplicates/Duplicates.kt`):**
   - `MediaAssetEntity` defines an indexed `sha256` column, but `MediaScanner.syncIncremental` never populates or caches it, and `DuplicateFinder` re-hashes files on every Duplicates scan.
8. **Release Minification Disabled & Script/Doc Drift (`app/build.gradle.kts`, `README_DEV.md`, `scripts/lint.sh`):**
   - `release` build has `isMinifyEnabled = false`.
   - `README_DEV.md` documents `scripts/lint.sh` as running `:app:lintDebug :app:lintVitalRelease`, whereas `scripts/lint.sh` actually runs `:app:lintDebug :app:compileReleaseKotlin --console=plain`.
   - `IMPLEMENTATION_STATUS.md` is stale (describes schema v3 and Private Vault as active).
9. **Incomplete Urdu Translation Coverage (`res/values-ur/strings.xml`):**
   - `values/strings.xml` has 613 lines while `values-ur/strings.xml` has 590 lines; newer P03/P04 strings fall back to English in Urdu mode.
10. **Unverified Hardware & Instrumented Test Paths:**
    - Physical Camera2 capture/focus/video recording, Media3 hardware decoders/Transformer trims, live multi-app SAF picker round-trips, and 100k-item real MediaStore device soak tests (`LargeLibraryInstrumentedTest.kt`) cannot run in the cloud container (`No ADB / Emulator`).

---

## 10. Open Areas for Improvement

### 🚀 New Feature Ideas (Grounded in Existing Codebase)
1. **Implement Biometric / PIN App Lock (`AppNav.kt`, `SettingsScreen.kt`, `VaultCrypto.kt`):**
   - Fulfill `FAR_DECISIONS.md` by reusing the already-included `androidx.biometric:1.1.0` dependency and `VaultPinStore` hashing utilities to add an opt-in App Lock toggle (lock on launch / lock Hidden/Excluded folders access) without re-introducing the rejected Vault.
2. **Cache Media SHA-256 & Blur Scores Incrementally (`Db.kt`, `MediaScanner.kt`, `Duplicates.kt`):**
   - Populate `MediaAssetEntity.sha256` (already indexed in Room v5!) lazily or via `WorkManager` so opening **Duplicates** is instant on subsequent runs instead of re-reading every file of matching byte size.
3. **Add In-Place Non-Destructive Edit Recipe Reloading (`EditorScreen.kt`, `Db.kt`):**
   - `edit_recipe` already stores `operationsJson` (`EditState`) and `outputUri` per `mediaId`. Wire `EditorScreen` to auto-load the prior `EditRecipe` when re-opening a photo (with a "Reset to Original" pill) so users can tweak past edits non-destructively.

### ✨ Existing-Feature Enhancements
4. **Wire `FileTransferWorker` Into `FilesViewModel` (`FilesViewModel.kt`, `FileTransferWorker.kt`):**
   - Replace the in-memory `opJob` transfer loop with `FileTransferWorker.enqueue(...)` (plus foreground notification when `POST_NOTIFICATIONS` is granted) so multi-GB SD-card/SAF transfers survive app backgrounding and process death, matching `operation_item` journaling already built in Room.
5. **Expand `SearchQueryParser` & Metadata Search (`SearchQueryParser.kt`, `AppNav.kt`):**
   - Support camera/EXIF tokens (e.g., `camera:pixel`, `edited`, `raw`, `portrait`/`landscape` orientation filters, or date ranges like `YYYY-MM`) using `MediaAssetEntity` (`width`, `height`, `capturedByFar`) and `ExifInterface` indexing.
6. **Persist Batch Operations & Resize/Rename Progress in Room (`AppNav.kt`, `BatchMediaOps.kt`):**
   - Record batch resize/rename/export jobs into `OperationDao` + `OperationItemDao` so `SettingsScreen`'s Activity Log reflects gallery batch work as well as SAF transfers.

### 🎨 UI Polish Opportunities
7. **Complete Urdu (`values-ur/strings.xml`) Translations & Audit Hardcoded Strings:**
   - Sync missing keys from `values/strings.xml` into `values-ur/strings.xml` and extract remaining hardcoded English strings in `AppNav.kt` (e.g., `"Moved to Recently Deleted"`, `"On this day (%d)"`, `DefaultRole` hints in `IntentRouter.kt`) into `strings.xml`.
8. **Remove or Reword Stale Vault Strings & Settings Search Keywords (`strings.xml`, `SettingsScreen.kt`):**
   - Update `about_offline_note` (`strings.xml:88`) so it accurately describes offline storage + App Lock/Folder rules instead of advertising a disabled Private Vault, and prune orphaned `vault_*` resources or `"biometric"`/`"pin"` search keywords until App Lock ships.
9. **Empty-State & Thumbnail Polish for Unsupported Formats (`GalleryScreen.kt`, `FilePreview.kt`):**
   - Surface format/codec reason badges on thumbnail tiles when Coil decode fails (honoring `FAR_DECISIONS.md` rule: "never show a blank tile; say why it cannot be decoded").

### 🧭 UX Flow Improvements
10. **Preserve Scroll & Filter State Across Viewer/Editor Round-Trips (`AppNav.kt`, `GalleryScreen.kt`):**
    - Ensure returning from `ViewerScreen` or `EditorScreen` to `GalleryScreen` smoothly scrolls/retains position and highlights newly saved `EDIT_*.jpg` / `SPLIT_*.jpg` copies immediately via `MediaScanner` delta sync instead of requiring manual pull-to-refresh.
11. **Guided Conflict Resolution Sheet for Multi-File SAF Pastes (`FilesViewModel.kt`, `FilesScreen.kt`):**
    - Add a "Apply to all remaining conflicts" checkbox and preview file sizes/timestamps in `AskConflict` dialogs (`Rename` / `Replace` / `Skip`).

### 🐛 Likely Bug Fixes
12. **Restore Missing Room Schema Snapshot `4.json` (`app/schemas/com.example.core.database.FarDatabase/`):**
    - Generate or capture `4.json` so every schema step `1 -> 2 -> 3 -> 4 -> 5` is strictly auditable and testable with `MigrationTestHelper`.
13. **Fix `FilesScreen` Paused/Interrupted Operation Recovery (`AppNav.kt`, `FilesViewModel.kt`):**
    - Currently `FarApplication.onCreate()` marks running operations as `Interrupted`, and `AppNav.kt` observes `interruptedOps`, **`⚠️ UNCLEAR — verify`** whether `AppNav.kt` offers a resume action for `operation_item` rows—wire an actionable Resume/Dismiss prompt on interrupted SAF transfers.
14. **Synchronize `GalleryItem.Media.isFavorite` Directly in Paging Stream (`MediaRepository.kt:486`):**
    - Pass `favoriteIds` cleanly or combine safely without invalidating `PagingData` diffing unnecessarily, eliminating split truth between `GalleryItem.Media.isFavorite` and `favoriteIds` Set lookups.

### ⚡ Performance & Code-Quality Wins
15. **Decompose `AppNav.kt` (2,209 Lines) Into Focused Navigation Graph Modules:**
    - Split `AppNav.kt` into domain sub-graphs (`GalleryGraph`, `FilesGraph`, `ViewerEditorGraph`, `SettingsRecoveryGraph`) and migrate string routes (`"album/{albumId}"`, `"editor/{uri}?mediaId={mediaId}"`) to `@Serializable` Navigation Compose 2.8+ type-safe routes.
16. **Add `@Immutable` / Lazy Pagination for Large `libraryRows` Consumers (`MediaRepository.kt:465`, `StorageAnalyzerScreen.kt`):**
    - `GalleryViewModel.libraryRows` eagerly loads `repo.queryAll(...)` into an in-memory `List<MediaRow>` whenever MediaStore/excluded folders change. On 50k–100k libraries, replace eager full-list materialization with SQL aggregates on `MediaAssetDao` (`COUNT`, `SUM(sizeBytes)`, folder `GROUP BY`) for Widget stats, Storage Analyzer, and Memories.
17. **Enable and Test Release R8/ProGuard (`app/build.gradle.kts:42`, `app/proguard-rules.pro`):**
    - Test `isMinifyEnabled = true` + `isShrinkResources = true` against `compileReleaseKotlin`, Robolectric/release APK verification, and `proguard-rules.pro` to shrink APK size and strip dormant/unused code paths.
18. **Align `scripts/lint.sh` and `README_DEV.md`:**
    - Reconcile `:app:lintVitalRelease` documentation in `README_DEV.md` with `scripts/lint.sh` (`:app:lintDebug :app:compileReleaseKotlin`).

---

## 11. Quick-Reference Cheat Sheet

| If you want to change… | Look at… |
|---|---|
| App ID, SDK targets, dependencies, signing, offline manifest check | `app/build.gradle.kts`, `gradle/libs.versions.toml` |
| Manifest permissions, launcher aliases, intent filters, FileProvider | `app/src/main/AndroidManifest.xml` |
| App startup, StrictMode, Crash handling, `AppViewModel`, hardware volume shutter | `app/src/main/java/com/example/MainActivity.kt` |
| Standalone Far Camera launcher activity & capture intents | `app/src/main/java/com/example/CameraActivity.kt` |
| Incoming intent classification (`VIEW`/`SEND`/`PICK`/`EDIT`) & defaults | `app/src/main/java/com/example/app/IntentRouter.kt` |
| Root `NavHost`, routes, 3-tab shell, cross-feature glue & dialogs | `app/src/main/java/com/example/app/AppNav.kt` |
| Theme hex colors, accents, typography (`Space Grotesk`/`Plus Jakarta Sans`/`JetBrains Mono`), spacing, motion | `app/src/main/java/com/example/ui/theme/Theme.kt` |
| Translucent glass modifiers & API 30 fallback | `app/src/main/java/com/example/ui/glass/Glass.kt` |
| Bottom navigation bar, tablet navigation rail, Photos segmented sub-bar | `app/src/main/java/com/example/ui/nav/GlassBottomBar.kt` |
| Top bars, pills, filter drawer, error cards, empty states, toasts | `app/src/main/java/com/example/ui/components/MinimalComponents.kt`, `ui/feedback/Feedback.kt` |
| Room database entities, DAOs, schema version, migrations `1..5` | `app/src/main/java/com/example/core/database/Db.kt` |
| Non-destructive DB corruption salvage & migration snapshots | `core/database/DbRecoveryEngine.kt`, `DbSnapshotManager.kt`, `feature/recovery/DbRecoveryScreen.kt` |
| JSON metadata backup & fallback-key relinking | `app/src/main/java/com/example/core/database/MetadataBackup.kt` |
| MediaStore Paging 3 queries, `GalleryViewModel`, `SelectionStore`, chunked cursors | `core/media/MediaRepository.kt`, `MediaDataSource.kt`, `SelectionStore.kt`, `ChunkedMediaCursor.kt` |
| MediaStore incremental sync, batch resize/rename/QuickShare, EXIF, histograms | `core/media/MediaScanner.kt`, `BatchMediaOps.kt`, `ExifScrubber.kt`, `HistogramEngine.kt` |
| On-device OCR extraction & background WorkManager scheduling | `core/media/OcrIndexer.kt`, `core/media/OcrWorkManager.kt` |
| Photos grid, zoom levels, pinch columns | `app/src/main/java/com/example/feature/gallery/GalleryScreen.kt` |
| Albums, Memories, Collections, Search UI & natural-language parser | `feature/albums/LibraryScreens.kt`, `feature/albums/SearchQueryParser.kt` |
| Photo Viewer & Side-by-Side / Split Compare | `feature/viewer/ViewerScreen.kt`, `feature/viewer/CompareScreen.kt` |
| Video Player (ExoPlayer), PiP, Frame Grabber & Trimmer (Transformer) | `app/src/main/java/com/example/feature/video/VideoPlayer.kt` |
| Photo Editor, Collage & PDF export | `feature/editor/EditorScreen.kt`, `CollageEngine.kt`, `PdfExporter.kt`, `CreationStudioDialog.kt` |
| CameraX controller, Camera2 probing, QR parser, Camera UI | `feature/camera/CameraManager.kt`, `CameraScreen.kt`, `QrParser.kt` |
| Duplicates (SHA-256), Burst best-frame, Laplacian Blur review | `app/src/main/java/com/example/feature/duplicates/Duplicates.kt` |
| SAF File Manager, PDF/Text/Hex/ZIP previews, SafeZip, MediaBackup, DocumentsProvider | `feature/files/FilesScreen.kt`, `FilesViewModel.kt`, `FilePreview.kt`, `core/storage/DocumentOps.kt`, `MediaBackup.kt`, `FarDocumentsProvider.kt` |
| Unified Operations queue UI & SIM Service Connections adapter | `feature/operations/OperationsScreen.kt`, `feature/connections/ConnectionsScreen.kt`, `core/integration/simservice/SimServiceGateway.kt` |
| Whole-app Biometric App Lock & FLAG_SECURE guard | `core/common/AppLock.kt` |
| Storage Analyzer, Folder Exclusions/Hidden rules & Trash Manager | `feature/storage/StorageAnalyzerScreen.kt`, `TrashManagerScreen.kt`, `app/LibraryDetailScreens.kt` |
| Preferences DataStore (`FarSettings`), Settings screen & video resume positions | `app/src/main/java/com/example/feature/settings/SettingsScreen.kt` |
| Home widget (`LibraryStatsWidgetProvider`) & QS theme tile (`ThemeTileService`) | `app/src/main/java/com/example/app/LibraryStatsBridge.kt` |
| Typed `FarError`, `farCatching`, MIME sniffer (`IncomingMediaResolver`), diagnostics, crash-loop tracker | `core/common/AppErrors.kt`, `SafeCalls.kt`, `CacheGuardrails.kt` |
| Localized copy (English & Urdu RTL) | `app/src/main/res/values/strings.xml`, `app/src/main/res/values-ur/strings.xml` |
| Debug large-library fixtures (1k–100k synthetic rows) | `app/src/debug/java/com/example/debug/LargeLibraryFixtures.kt`, `DebugFixturesScreen.kt` |
| Campaign authority, owner approvals, engineering rules & progress | `CAMPAIGN_AUTHORITY.md`, `FAR_DECISIONS.md`, `FAR_RULES.md`, `FAR_PROGRESS.md` |

---

## How to Use This Document

Read sections 1–6 for context, then jump to section 10 to pick an improvement area.
