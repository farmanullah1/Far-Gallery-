# Far Gallery — Codebase Architecture & Engineering Reference (`agent.md`)

---

## 1. Project Overview

- **App Name:** Far Gallery (`@string/app_name` in `app/src/main/res/values/strings.xml`, `metadata.json`, `settings.gradle.kts`)
- **Application ID / Namespace:** `com.aistudio.fargallery.mnpxqv` / `com.example` (`app/build.gradle.kts`)
- **One-Line Description:** Strict-offline native Android media gallery, non-destructive photo/video studio, hardware-aware CameraX capture & document scanner, and SAF file manager with optional companion Vault handoff.
- **Long Description:**
  Far Gallery is a native Android (`minSdk = 30`, `targetSdk = 36`) Kotlin + Jetpack Compose application combining three launcher entry points in one APK: **Far Gallery** (`MainActivity`), **Far Camera** (`CameraActivity`), and **Far Files** (`.FilesLauncher` `<activity-alias>`). It operates strictly offline (`INTERNET` and `ACCESS_NETWORK_STATE` permissions and Google DataTransport telemetry components are explicitly removed in `app/src/main/AndroidManifest.xml` and verified by the `verifyNoInternetPermission` Gradle task). Media lives in Android `MediaStore` and Storage Access Framework (SAF) trees, while app-owned albums, favorites, tags, FTS4 OCR indexes, perceptual hashes, edit recipes, operation journals, and structured crash logs live in a corruption-recoverable Room database (`FarDatabase` v8, `far.db`).
- **Problem It Solves / Target Users:**
  Gives privacy-conscious Android users a fast, zero-network replacement for cloud-linked stock gallery, camera, and file browser apps—preserving original files by default, enabling offline text/OCR search, EXIF GPS scrubbing, exact/similar/burst/blur cleanup, document perspective scanning to multi-page PDF, and verified encrypted handoff to the companion **Vault-Secure-App** (`com.aistudio.simvault.pzxyvw`).
- **Current Stage:** Feature-complete **MVP / Pre-production Release Candidate** (`versionCode = 1`, `versionName = "1.0"`, R8 minification & resource shrinking enabled in `release`, 24 JVM/Robolectric unit test suites + 2 instrumented test suites).
- **Authoritative Spec Stance:** Per `CAMPAIGN_AUTHORITY.md` and `FAR_DECISIONS.md`, `com.example` (`com.aistudio.fargallery.mnpxqv`) is the canonical codebase. Legacy specs mentioning `com.far.gallery` or internal Vault UI (`Vault = OFF`) are non-authoritative.

### Repo Layout at a Glance

```text
.
├── app/                                      # Main Android application module (:app)
│   ├── build.gradle.kts                      # Module build config, dependencies, verifyNoInternetPermission task
│   ├── proguard-rules.pro                    # R8 keep rules (Room, Serialization, CameraX, Media3, ML Kit)
│   ├── schemas/com.example.core.database.FarDatabase/
│   │   └── 1.json .. 8.json                  # Exported Room database schemas (v1 through v8)
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml           # 3 launcher entry points, providers, QS tile, widget, strict-offline strips
│       │   ├── java/com/example/             # 85 Kotlin source files (~40.9k LOC)
│       │   │   ├── MainActivity.kt           # FarApplication, Permissions, AppViewModel, MainActivity
│       │   │   ├── CameraActivity.kt         # Far Camera launcher Activity + CameraHost composable
│       │   │   ├── app/                      # Navigation routes, shell coordinator, split nav graphs, intent router, widget/tile
│       │   │   ├── core/                     # Common/error/lock, Room DB/recovery, MediaStore/OCR/pHash, SAF/WorkManager, integrations, dormant vault
│       │   │   ├── debug/                    # DebugToolsBridge interface between main and debug/release source sets
│       │   │   ├── feature/                  # UI & domain logic for Gallery, Viewer, Video, Editor, Albums/Search, Camera, Files, Duplicates, Storage, Settings, Diagnostics
│       │   │   ├── shared/local/             # MediaSources, MediaStoreReadWrapper, RoughlySameIntentGuard, SourceInitialization
│       │   │   └── ui/                       # FarTheme, FarPalette, FarIcons, FarLogo, Glass tokens/modifiers, Feedback, MinimalComponents, GlassBottomBar/Rail
│       │   └── res/                          # Drawables (vector + 4 .jpg illustrations), fonts (.ttf), layouts, mipmaps, values (en + ur RTL), xml
│       ├── debug/java/com/example/debug/     # DebugToolsProvider, DebugFixturesScreen, LargeLibraryFixtures
│       ├── release/java/com/example/debug/   # No-op DebugToolsProvider stub for release builds
│       ├── test/java/com/example/            # 24 JVM + Robolectric test suites
│       └── androidTest/java/com/example/     # 2 Android instrumented test files
├── docs/                                     # Shared-library ADR, Vault integration audit, guard layer, licenses, perf budgets
├── gradle/                                   # Version catalog (libs.versions.toml) and Gradle 9.3.1 wrapper
├── scripts/                                  # build_debug.sh, test_all.sh, lint.sh
├── build.gradle.kts                          # Root Gradle plugin declarations
├── gradle.properties                         # JVM -Xmx4g, parallel, configuration cache, in-process Kotlin compiler
├── settings.gradle.kts                       # Root project name ("Far Gallery") and :app include
├── CAMPAIGN_AUTHORITY.md                     # Authoritative ground-truth rules for com.example & camera modes
├── FAR_RULES.md                              # Non-negotiable engineering guardrails (G1–G24)
├── FAR_DECISIONS.md                          # Owner approvals (Vault = OFF, Vault-Secure-App protocol v1, strict offline)
├── README.md / README_DEV.md                 # Project summary & developer build guide
├── agent.md                                  # Complete self-contained codebase reference for AI agents
├── metadata.json                             # AI Studio app metadata ("Far Gallery")
└── .env.example                              # Environment placeholder note (strict offline, no API key needed)
```

---

## 2. Tech Stack

All versions below are verified directly from `gradle/libs.versions.toml`, `gradle/wrapper/gradle-wrapper.properties`, `app/build.gradle.kts`, and `README_DEV.md`.

| Category | Technology / Library | Version | Source |
| :--- | :--- | :--- | :--- |
| **Language** | Kotlin | `2.2.10` | `gradle/libs.versions.toml` |
| **Android Gradle Plugin** | `com.android.application` | `9.1.1` | `gradle/libs.versions.toml` |
| **Build System / Runtime** | Gradle Wrapper (`minSdk 30`, `targetSdk 36`, `compileSdk 36.1`, Java 11 bytecode) | `9.3.1` | `gradle-wrapper.properties`, `app/build.gradle.kts` |
| **Annotation Processing** | KSP (`com.google.devtools.ksp`) | `2.3.5` | `gradle/libs.versions.toml` |
| **UI Framework** | Jetpack Compose + Material 3 (`androidx.compose:compose-bom`) | `2024.09.00` | `gradle/libs.versions.toml` |
| **Icons & Typography** | Material Icons Core/Extended + bundled `.ttf` (`Space Grotesk`, `Plus Jakarta Sans`, `JetBrains Mono`) | Compose BOM / local `.ttf` | `Theme.kt`, `app/src/main/res/font/` |
| **Styling System** | Custom `FarTheme` (`ThemeMode`: System/Light/Dark/Amoled/HighContrast), `FarPalette`, `FarSpacing`, `EditorialGlassCard` / `Modifier.glass()` | In-house Compose | `ui/theme/Theme.kt`, `ui/glass/Glass.kt` |
| **Navigation** | Navigation Compose (`androidx.navigation:navigation-compose`) with `@Serializable` routes | `2.8.9` | `FarRoutes.kt`, `AppNav.kt` |
| **State Management** | `ViewModel` + `StateFlow`/`MutableStateFlow` + Coordinator `@Stable` class (`FarShellCoordinator`) | `lifecycle 2.8.7` | `MainActivity.kt`, `MediaRepository.kt`, `MediaMutationCoordinator.kt` |
| **Local Persistence** | Room (`runtime`, `ktx`, `ksp`, FTS4) + Jetpack DataStore Preferences | Room `2.7.0`, DataStore `1.1.7` | `core/database/Db.kt`, `SettingsScreen.kt` |
| **Pagination & Async** | Paging 3 (`paging-runtime`, `paging-compose`) + Kotlin Coroutines (`core`, `android`) + WorkManager | Paging `3.3.6`, Coroutines `1.10.2`, Work `2.10.0` | `MediaRepository.kt`, `OcrWorkManager.kt`, `FileTransferWorker.kt` |
| **Serialization** | `kotlinx-serialization-json` + `org.json` | `1.8.0` | `FarRoutes.kt`, `MetadataBackup.kt` |
| **Camera** | CameraX (`camera2`, `core`, `lifecycle`, `view`, `video`) | `1.5.0` | `CameraManager.kt`, `CameraScreen.kt` |
| **Video Playback & Trim** | AndroidX Media3 (`exoplayer`, `ui`, `transformer`) | `1.5.1` | `feature/video/VideoPlayer.kt` |
| **Image Loading** | Coil (`coil-compose`, `coil-video`) | `2.7.0` | `MainActivity.kt`, `CacheGuardrails.kt` |
| **On-Device ML** | Google ML Kit Text Recognition (`16.0.1`) & Barcode Scanning (`17.3.0`) (bundled, offline) | `16.0.1` / `17.3.0` | `OcrIndexer.kt`, `CameraManager.kt` |
| **Security & Storage** | `androidx.biometric`, `androidx.documentfile`, `ExifInterface`, Android `PdfDocument` | Biometric `1.1.0`, DocumentFile `1.1.0` | `AppLockManager.kt`, `DocumentOps.kt`, `ExifScrubber.kt`, `PdfExporter.kt` |
| **Testing, Linting & Formatting** | JUnit4 (`4.13.2`), Robolectric (`4.16.1`), Room Testing (`2.7.0`), Coroutines Test (`1.10.2`), Compose UI Test (`BOM`), Espresso (`3.7.0`), LeakCanary (`2.14` debug only), Android Lint (`:app:lintDebug` / `:app:lintVitalRelease`), `kotlin.code.style=official` (no standalone `.editorconfig`, `ktlint`, or `detekt` config) | See versions | `gradle/libs.versions.toml`, `scripts/lint.sh`, `gradle.properties` |
| **Networking / Cloud Backend** | **None (Strict Offline)** — `verifyNoInternetPermission` Gradle gate fails build if network permissions/services appear | — | `AndroidManifest.xml`, `app/build.gradle.kts` |

---

## 3. Architecture

### High-Level Architecture Diagram

```text
+---------------------------------------------------------------------------------------------------+
|                                      ANDROID ENTRY POINTS                                         |
|  MainActivity (Far Gallery / VIEW / SEND / PICK / EDIT / .FilesLauncher)                          |
|  CameraActivity (Far Camera / IMAGE_CAPTURE / VIDEO_CAPTURE)                                      |
|  FarDocumentsProvider (.documents SAF root) | ThemeTileService (QS) | LibraryStatsWidgetProvider  |
+-------------------------------------------------+-------------------------------------------------+
                                                  |
                                                  v
+---------------------------------------------------------------------------------------------------+
|                                   COMPOSITION & NAVIGATION SHELL                                  |
|  FarApp() [AppNav.kt] -> FarTheme + AppLockGateOverlay + DbRecoveryHostScreen + NavHost(16 routes)|
|    ├── MainShellContent.kt  : BottomBar (<600dp) / NavRail (>=600dp) -> Photos(Lib|Albums|Search) |
|    │                          + Files (DesktopLayout >=840dp) + inline CameraHost                 |
|    ├── LibraryNavGraph.kt   : AlbumRoute, CollectionRoute, CompareRoute, DuplicatesRoute,         |
|    │                          ExcludedFoldersRoute                                                |
|    ├── StudioNavGraph.kt    : ViewerRoute (Image/VideoPlayer + TrimPanel), CameraRoute,           |
|    │                          EditorRoute (Adjust/Presets/Crop/Rotate/Redact)                     |
|    ├── UtilityNavGraph.kt   : StorageRoute, SettingsRoute, ConnectionsRoute, OperationsRoute,     |
|    │                          ErrorLogRoute, DebugFixturesRoute (debug only)                      |
|    └── Coordinators/Dialogs : FarShellCoordinator [MediaMutationCoordinator.kt], BatchDialogs.kt  |
+-------------------+-----------------------------+-------------------------------+-----------------+
                    |                             |                               |
                    v                             v                               v
+-----------------------------+   +-------------------------------+   +-----------------------------+
|        MEDIA & ML CORE      |   |       ROOM & PREFS LAYER      |   |    STORAGE & COMPANION      |
|  GalleryViewModel           |   |  FarDatabase (v8, far.db)     |   |  FilesViewModel             |
|  MediaRepository (Paging 3) |   |  RecoveringOpenHelperFactory  |   |  DocumentOps + SafeZip      |
|  MediaScanner (incremental) |   |  DbSnapshotManager            |   |  FileTransferWorker         |
|  SelectionStore (Room-backed|   |  DbRecoveryEngine             |   |  FarDocumentsProvider       |
|  when >200 items)           |   |  MetadataBackup (JSON export) |   |  MediaBackup                |
|  BatchMediaOps / ExifScrubber|  |  SettingsStore (DataStore)    |   |  SimServiceGatewayImpl      |
|  ExifDateShifter / pHash    |   |  VideoPositionStore           |   |  FarGalleryTransferUseCase  |
|  OcrIndexWorker + OcrIndexer|   |  ErrorLogRepository + Spool   |   |  (-> com.aistudio.simvault) |
+--------------+--------------+   +---------------+---------------+   +--------------+--------------+
               |                                  |                                  |
               v                                  v                                  v
       [Android MediaStore]               [App-private SQLite]             [SAF Trees & Companion APK]
```

### Architectural Patterns
- **Feature-Packaged MVVM + Shell Coordinator:**
  - `feature/*` holds screens (`@Composable` UI) and screen-specific state holders/ViewModels (`CameraViewModel`, `FilesViewModel`).
  - `app/FarShellCoordinator` (`MediaMutationCoordinator.kt`) centralizes cross-screen state, `ActivityResultLauncher` consent senders (`createTrashRequest`, `createDeleteRequest`, `createWriteRequest`, SAF pickers, Vault-Secure-App result handling), and batch coroutine jobs (`Dispatchers.IO`/`Default`).
  - `app/AppNav.kt` was decomposed into focused route graphs (`LibraryNavGraph.kt`, `StudioNavGraph.kt`, `UtilityNavGraph.kt`), `MainShellContent.kt`, `LibraryDetailScreens.kt`, and `BatchDialogs.kt`.
- **Typed Error & Fault Boundary Layer (`core/common/`):**
  - `FarResult<T>` + `FarError` (`AppErrors.kt`) and `farCatching` / `safeMediaStore` (`SafeCalls.kt`) wrap external OS/IO boundaries (`ContentResolver`, `MediaStore`, `SAF`, `CameraX`, `Media3`, `ML Kit`, codecs, SQLite).
  - `FarErrorBoundary` (`ui/feedback/Feedback.kt`) wraps route contents and catches recoverable UI faults cleanly without leaking raw stack traces to users.
  - `ErrorLogEngine` + `ErrorLogRepository` + `CrashLoopTracker` track uncaught crashes and non-fatal diagnostics offline, activating **Safe Mode** if startup crash loops occur (`MainActivity.kt`).
- **Source of Truth Separation (`FAR_RULES.md` Rule G3):**
  - Android `MediaStore` is the source of truth for shared photos/videos; SAF trees are the source of truth for arbitrary files/folders; `FarDatabase` (`far.db`) stores **only app-owned metadata** (albums, favorites, tags, FTS indexes, cached hashes, edit recipes, operation journals).
- **Resilient Initialization & Non-Destructive DB Recovery:**
  - `FarDatabase` uses `RecoveringOpenHelperFactory` (`Db.kt`) which verifies SQLite headers, blocks version downgrades (`DowngradeRefusedException`), captures pre-migration snapshots (`DbSnapshotManager`), checks free space (`SnapshotStorageFullException`), and performs non-destructive row salvage (`DbRecoveryEngine`) surfaced to the user in `DbRecoveryHostScreen`.

### Entry Points
1. **`FarApplication`** (`app/src/main/java/com/example/MainActivity.kt`): Initializes `StrictModeGuard` (debug), `CrashLoopTracker`, `ErrorLogEngine` -> Room hook, activity lifecycle callbacks for `AppLockStateHolder`, Coil `ImageLoaderFactory`, stale `trim_*.mp4` cleanup, marks interrupted operations in Room (`markInterrupted`), and flushes spooled diagnostic logs.
2. **`MainActivity`** (`app/src/main/java/com/example/MainActivity.kt`): Single-task main activity handling `LAUNCHER`, `APP_GALLERY`, `fargallery://` deep links, `VIEW`, `SEND`, `SEND_MULTIPLE`, `GET_CONTENT`, `PICK`, `PICK_IMAGES`, `EDIT`, directory intents, PiP mode, and hardware volume-key shutter delegation when on `FarTab.Camera`.
3. **`.FilesLauncher`** (`app/src/main/AndroidManifest.xml`): `<activity-alias>` targeting `.MainActivity` with `far.start_tab = "files"` metadata so users can open Far Files directly from the Android launcher.
4. **`CameraActivity`** (`app/src/main/java/com/example/CameraActivity.kt`): Dedicated `Far Camera` launcher Activity handling `IMAGE_CAPTURE`, `VIDEO_CAPTURE`, `STILL_IMAGE_CAMERA`, `VIDEO_CAMERA`, and `fargallery://camera`, sharing `AppLockGateOverlay` and `CameraHost`.
5. **`FarDocumentsProvider`** (`app/src/main/java/com/example/core/storage/FarDocumentsProvider.kt`), **`ThemeTileService`** & **`LibraryStatsWidgetProvider`** (`app/src/main/java/com/example/app/LibraryStatsBridge.kt`).

---

## 4. Features (Current)

### 4.1 Onboarding & Permission Matrix
- **Summary:** First-run visual permission selector handling Full Access, Android 14+ Selected Photos Access, or Skip.
- **User-Facing Behavior:** Displays privacy & camera editorial illustrations (`img_onboarding_camera.jpg`, `img_onboarding_privacy.jpg`), lets user grant full library permissions, pick selected media (`READ_MEDIA_VISUAL_USER_SELECTED`), or continue without access (prompting on-demand later).
- **Files / Components:** `feature/onboarding/Onboarding.kt`, `MainActivity.kt` (`Permissions`, `Access`), `AppNav.kt` (`OnboardingRoute`).
- **Data / APIs:** `SettingsStore.onboardingDone`, Android runtime permissions (`READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`, `READ_EXTERNAL_STORAGE` <= API 32, `ActivityResultContracts.PickVisualMedia`).
- **Edge Cases & Limitations:** Recomputes `Access` on `ON_RESUME` so revocations in Android Settings reflect immediately.
- **Status:** ✅ Working

### 4.2 Photos Timeline & Media Library Grid
- **Summary:** Paging 3 media grid with pinch-to-zoom columns, chronological date headers, sticky date pill, sorting, and multi-select.
- **User-Facing Behavior:** Browse photos & videos across Years / Months / Days / All granularities (`LibraryZoom`); switch sort (`Taken`, `Added`, `Modified`, `Name`, `Size`, ascending/descending); toggle Favorites or All/Photos/Videos filters; pinch grid columns (`2..5`); swipe-drag or tap multi-select with large-selection Room spillover.
- **Files / Components:** `feature/gallery/GalleryScreen.kt`, `core/media/MediaRepository.kt` (`GalleryViewModel`, `MediaPagingSource`, `MediaDataSource`), `core/media/SelectionStore.kt`, `app/MainShellContent.kt`.
- **Data / APIs:** `ContentResolverMediaDataSource` querying `MediaStore.Files`, Paging 3 (`pageSize = 120`, `initialLoadSize = 240`), Room `selection_session` table (switches to Room-backed selection when >200 items).
- **Edge Cases & Limitations:** Respects `excluded_folder` and `folder_rule` exclusions. Album/Collection/Memories derivations still depend on `GalleryViewModel.libraryRows` eager snapshot (`repo.queryAll`).
- **Status:** ✅ Working

### 4.3 Fullscreen Viewer, Histogram & Side-by-Side Compare
- **Summary:** Horizontal pager viewer with pinch/double-tap zoom, EXIF info + histogram overlay, and 2-up comparison screen.
- **User-Facing Behavior:** Swipe between media, zoom/pan, toggle favorite, view EXIF metadata & RGB/luma histogram (`HistogramOverlay`), copy OCR text detected on image, launch Editor, share clean (EXIF-stripped) or full, export single image to PDF, trash, Hide in Vault, or compare two photos side-by-side (sync or independent pan/zoom, overlay/diff controls).
- **Files / Components:** `feature/viewer/ViewerScreen.kt`, `feature/viewer/CompareScreen.kt`, `core/media/HistogramEngine.kt`, `core/media/ExifScrubber.kt`, `app/LibraryDetailScreens.kt`, `app/StudioNavGraph.kt`.
- **Data / APIs:** Coil image decoding, `ExifInterface`, `MediaRepository`, `OcrIndexer`.
- **Edge Cases & Limitations:** `ViewerItem` passes URI strings and IDs rather than bitmaps; large `viewerList` is stored in `FarShellCoordinator` rather than SavedStateHandle/Nav args (clears if process dies while backgrounded).
- **Status:** ✅ Working

### 4.4 Video Player, Keyframe Strip & Media3 Trimmer
- **Summary:** Hardware-backed Media3 ExoPlayer with PiP, playback speed, position resume, frame grab, and lossless/re-encoded trim & mute.
- **User-Facing Behavior:** Plays videos at `0.5x/1x/1.5x/2x`, ±10s seek flash, saves/resumes playback positions (`VideoPositionStore`), enters Picture-in-Picture (`MainActivity.supportsPictureInPicture`), grabs current frame as JPEG (`FrameGrabber`), and opens `TrimPanel` with an 8-frame thumbnail `KeyframeStrip`, range slider, speed selector, and mute-audio toggle exporting via `Media3 Transformer`.
- **Files / Components:** `feature/video/VideoPlayer.kt` (`VideoPlayer`, `TrimPanel`, `KeyframeStripExtractor`, `FrameGrabber`, `VideoTrimmer`), `feature/settings/SettingsScreen.kt` (`VideoPositionStore`), `app/StudioNavGraph.kt`.
- **Data / APIs:** `androidx.media3:media3-exoplayer`, `media3-ui`, `media3-transformer`, `MediaMetadataRetriever`, `MediaStore.Video`.
- **Edge Cases & Limitations:** Inactive pager pages render `InactiveVideoPreview` thumbnail so multiple ExoPlayers aren't allocated simultaneously; orphaned `trim_*.mp4` temp files are swept on app launch and cache clear.
- **Status:** ✅ Working

### 4.5 Non-Destructive Photo Editor & Redaction Studio
- **Summary:** Non-destructive image editor with color adjustments, 8 filter presets, crop/aspect, free rotate/flip, and privacy redaction.
- **User-Facing Behavior:** Edit under 5 tabs (`Adjust`: brightness, contrast, saturation, warmth, vignette; `Presets`: Original, Vivid, WarmFilm, Matte, CoolCrisp, Noir, DocumentScan, GoldenHour; `Crop`: Free/1:1/4:3/16:9/3:2/9:16; `Rotate`: 90° steps, flip H/V, ±45° straighten; `Redact`: Pixelate, Blur, Solid brush strokes with adjustable size). Includes live histogram, Undo/Redo (`EditHistory`), Hold-to-Compare original, Copy/Paste recipe, Before/After split export, EXIF location strip toggle, and Save Copy vs Overwrite (with MediaStore write consent).
- **Files / Components:** `feature/editor/EditorScreen.kt` (`EditorEngine`, `EditState`, `EditHistory`, `FilterPreset`, `RedactionMode`), `app/StudioNavGraph.kt`.
- **Data / APIs:** Room `edit_recipe` table (`EditRecipeDao`), `ImageDecoder` downsampled preview & full-res export, `ExifInterface`, `MediaStore.createWriteRequest` for overwrite.
- **Edge Cases & Limitations:** Saves new copy to `Pictures/Far Gallery` by default (`G4` rule); batch recipe application is supported via `BatchMediaOps.applyRecipeBatch`.
- **Status:** ✅ Working

### 4.6 CameraX Capture & Multi-Page Document Scanner
- **Summary:** Hardware-aware camera supporting Photo, Video, Square, and Scan modes, live luma histogram, QR/barcode scanner, and perspective-warped PDF export.
- **User-Facing Behavior:** Runs standalone (`CameraActivity`) or inline (`FarTab.Camera`). Exposes real queried `CameraCapabilities` (zoom stops, hardware level, max fps, OIS, RAW capability, video qualities `4K/1080p/720p/480p`), tap-to-focus/AE-AF lock, EV slider, timer (`0/3/10s`), grid, spirit level (`SensorManager`), burst capture, mirror selfie setting, audio mute in Video, live 32-bin Y-plane luma histogram (`camera_luma_histogram`), aspect toggle (`4:3` / `16:9` / `1:1`), live ML Kit QR/barcode overlay (`QrParser`), and `Scan` mode with multi-page queue, reorder/retake, and interactive 4-corner `DocScanAdjustDialog` (`Enhanced`, `BlackAndWhite`, `Original`) exporting multi-page PDFs.
- **Files / Components:** `feature/camera/CameraScreen.kt`, `feature/camera/CameraManager.kt`, `feature/camera/DocPerspectiveEngine.kt`, `feature/camera/QrParser.kt`, `CameraActivity.kt`, `feature/editor/PdfExporter.kt`.
- **Data / APIs:** CameraX `1.5.0` (`LifecycleCameraController`, `ImageAnalysis`, `Recorder`), ML Kit Barcode Scanning (`17.3.0`), `Matrix.setPolyToPoly`, Android `PdfDocument`.
- **Edge Cases & Limitations:** Per `CAMPAIGN_AUTHORITY.md`, only 4 modes exist (`Video`, `Photo`, `Square`, `Scan`); `Portrait` and `SloMo` are intentionally absent with no fallback stubs.
- **Status:** ✅ Working

### 4.7 Albums, Memories, Collections, Tags & Excluded/Hidden Folders
- **Summary:** Local album management, "On This Day" Memories, system smart collections, custom tags, and per-folder hide/timeline/OCR exclusions.
- **User-Facing Behavior:** Create, rename, pin, delete, set custom cover, and add/remove items in Room albums; browse smart `SystemCollection` views (`Favorites`, `Videos`, `Screenshots`, `FarCamera`, `Recents`, `Trash`, `Uncategorized`, `DeviceFolder`, `Memory`); inspect Memories (`MemoryRules.onThisDay` or `Recent highlights`); attach/remove color-coded tags; exclude or hide folders via `FolderRuleEntity` (hiding from timeline, search, OCR, memories, and widgets).
- **Files / Components:** `feature/albums/LibraryScreens.kt`, `app/LibraryDetailScreens.kt`, `app/LibraryNavGraph.kt`, `core/database/Db.kt`.
- **Data / APIs:** Room `album`, `album_media`, `favorite`, `tag`, `media_tag`, `recent_view`, `excluded_folder`, `folder_rule`.
- **Edge Cases & Limitations:** Folder rule hiding is app-level metadata filtering (does not move physical files or create `.nomedia`).
- **Status:** ✅ Working

### 4.8 Offline Smart Search & FTS4 OCR Indexing
- **Summary:** Natural/structured query search over filenames, paths, tags, and WorkManager ML Kit OCR text index.
- **User-Facing Behavior:** Search bar (`SearchScreen`) with natural query tokens parsed by `SearchQueryParser` (e.g., `#tag`, `year:2024`, `favorites`, `videos`, `screenshots`, `edited`, `camera`, `portrait`/`landscape`), filter pills (scope, date range, file size, orientation, tag), recent queries, and Saved Searches (`saved_search`). Background `OcrIndexWorker` indexes photos in thermal/battery-aware 500-item chunks using ML Kit Text Recognition.
- **Files / Components:** `feature/albums/LibraryScreens.kt` (`SearchScreen`), `feature/albums/SearchQueryParser.kt`, `core/media/OcrIndexer.kt`, `core/media/OcrWorkManager.kt`, `app/AppNav.kt`.
- **Data / APIs:** Room FTS4 tables `media_asset_fts`, `tag_fts`, `ocr_fts`, WorkManager `OcrIndexWorker`, ML Kit Text Recognition (`16.0.1`).
- **Edge Cases & Limitations:** ML Kit Latin text recognizer only; thermal throttling (`isThermallyThrottled`) triggers `Result.retry()`.
- **Status:** ✅ Working

### 4.9 Batch Operations & Creation Studio (Collage, Multi-Page PDF, Date Shift, Quick Share)
- **Summary:** Multi-select productivity tools for batch resizing, renaming, EXIF date shifting, look application, collages, PDFs, and privacy-preset sharing.
- **User-Facing Behavior:** From multi-select action bars/sheets, run Batch Resize (`BatchResizeDialog`), Batch Rename (`BatchRenameDialog`), Batch EXIF Date Shift (`BatchDateShiftDialog` with `createWriteRequest` consent), Batch Apply Edit Recipe, Creation Studio (`CreationStudioDialog`: 2–9 photo Collage layouts or Contact Sheet / Photo Book PDF), and Quick Share Presets (`QuickSharePresetDialog` with `ShareMetadataDiff` warning showing stripped GPS/EXIF vs original).
- **Files / Components:** `core/media/BatchMediaOps.kt`, `core/media/ExifDateShifter.kt`, `feature/editor/CollageEngine.kt`, `feature/editor/CreationStudioDialog.kt`, `feature/editor/PdfExporter.kt`, `app/BatchDialogs.kt`, `app/MediaMutationCoordinator.kt`.
- **Data / APIs:** `MediaStore.createWriteRequest`, `ExifInterface`, `PdfDocument`, `FileProvider`.
- **Edge Cases & Limitations:** Runs in `FarShellCoordinator`'s coroutine scope (`batchJob`) rather than `WorkManager`, so killing the app aborts in-flight batch image edits (unlike SAF file transfers).
- **Status:** ✅ Working

### 4.10 Duplicate, Similar, Burst & Blurry Photo Cleanup + Storage Analyzer + Trash Manager
- **Summary:** On-device SHA-256 exact duplicates, 64-bit dHash perceptual similarity clustering, burst grouping, Laplacian blur detection, storage breakdown, and trash recovery.
- **User-Facing Behavior:**
  - `DuplicatesScreen`: 4 modes (`Exact` via size + SHA-256 cached in `media_asset.sha256`; `Similar` via `PerceptualHashEngine` 64-bit dHash + adjustable Hamming similarity slider; `Bursts`; `Blurry` via sharpness score). Marks favorites/in-album items as protected before trash confirmation.
  - `StorageAnalyzerScreen`: Category breakdown bar & size filters (`All`, `Videos`, `Large`, `Screenshots`) with selection to trash.
  - `TrashManagerScreen`: Browse `MediaStore` trashed items, restore, or confirm permanent delete.
- **Files / Components:** `feature/duplicates/Duplicates.kt`, `core/media/PerceptualHashEngine.kt`, `feature/storage/StorageAnalyzerScreen.kt`, `feature/storage/TrashManagerScreen.kt`, `app/LibraryNavGraph.kt`.
- **Data / APIs:** `Checksums`, `MediaAssetDao`, `MediaStore` (`IS_TRASHED`), `createTrashRequest` / `createDeleteRequest`.
- **Edge Cases & Limitations:** Both Storage Analyzer and Duplicate scanning consume `libraryRows` in-memory list (`repo.queryAll`).
- **Status:** ✅ Working

### 4.11 SAF File Manager, Inline Previewer, Zip & `FarDocumentsProvider`
- **Summary:** Nautilus/Apple Files-inspired SAF file manager with Places sidebar, adaptive desktop multi-pane layout (`>= 840dp`), recursive search, WorkManager transfers, SafeZip, and opt-in `DocumentsProvider`.
- **User-Facing Behavior:** Grant persistent SAF folder trees (`ACTION_OPEN_DOCUMENT_TREE`), browse breadcrumbs, toggle Grid/List views, compute recursive folder sizes, star files (`file_favorite`), pin folder shortcuts to Settings, cut/copy/paste/rename/bulk-rename/delete/compress (`SafeZip` with zip-slip/bomb bounds) via crash-safe `FileTransferWorker` (pause/resume/cancel + conflict resolution), preview text/code/CSV/PDF/ZIP/audio/images/video inline (`FilePreview.kt`), check SHA-256 hashes, and optionally expose specific granted folders through `FarDocumentsProvider` (`ExposedDocumentsStore`).
- **Files / Components:** `feature/files/FilesScreen.kt`, `feature/files/FilesViewModel.kt`, `feature/files/FilePreview.kt`, `core/storage/DocumentOps.kt`, `core/storage/FileTransferWorker.kt`, `core/storage/FarDocumentsProvider.kt`.
- **Data / APIs:** Android SAF (`DocumentsContract`, `DocumentFile`, `takePersistableUriPermission`), `WorkManager`, `TransferJobStore` (DataStore), Room `folder_grant` / `file_favorite` / `operation` / `operation_item`.
- **Edge Cases & Limitations:** Operations depend on SAF document provider capabilities (`FLAG_SUPPORTS_RENAME`, `FLAG_SUPPORTS_MOVE`, `FLAG_SUPPORTS_DELETE`); system restrictions on `/Android/data` apply.
- **Status:** ✅ Working

### 4.12 App Lock, Privacy Controls & Companion Vault-Secure-App Handoff
- **Summary:** Biometric/device-credential whole-app lock, `FLAG_SECURE` recents protection, EXIF location scrubbing, and protocol-v1 encrypted companion transfer.
- **User-Facing Behavior:**
  - `AppLockManager`: Locks `MainActivity` and `CameraActivity` across background/foreground transitions after configurable timeout (`Immediate`, `30s`, `1m`, `5m`), hides recents thumbnail (`FLAG_SECURE`), provides quick-lock action buttons in main shell/Files, and suppresses relock during system pickers/permissions (`suppressNextBackgroundLock`).
  - **Hide in Vault (`Vault-Secure-App` companion):** Sends selected `content://` URIs to `com.aistudio.simvault.pzxyvw` via `ACTION_SEND`/`ACTION_SEND_MULTIPLE` (`FarGalleryIntegrationContract` v1, destination `"Far-Gallery"`), records per-item status/SHA-256 in `operation_item`, and prompts source Trash/Delete **only** after verified acknowledgement (`STATUS_VERIFIED` / `STATUS_DUPLICATE_REUSED`).
- **Files / Components:** `core/common/AppLockManager.kt`, `core/integration/simservice/SimServiceGateway.kt`, `core/integration/simservice/SimServiceGatewayImpl.kt`, `core/integration/fargallery/FarGalleryIntegrationContract.kt`, `core/integration/fargallery/FarGalleryTransferUseCase.kt`, `feature/connections/ConnectionsScreen.kt`, `feature/connections/VaultHandoffDialogs.kt`.
- **Data / APIs:** `androidx.biometric.BiometricPrompt`, `WindowManager.LayoutParams.FLAG_SECURE`, `PackageManager`, `OperationItemDao`.
- **Edge Cases & Limitations:** Requires separate **Vault-Secure-App** (`com.aistudio.simvault.pzxyvw`) APK installed for Hide-in-Vault; otherwise `ConnectionsScreen` and `VaultUnavailableDialog` report install/protocol/update status cleanly. Internal `core/vault/*` UI remains intentionally disabled (`FAR_DECISIONS.md`).
- **Status:** ✅ Working (Companion handoff active; internal `core/vault` UI intentionally disabled per owner decision)

### 4.13 Diagnostics, Operations Journal, DB Recovery, Backups, Widget & QS Tile
- **Summary:** Local operations monitor, privacy-sanitized crash/error logger, Room backup/recovery, SAF media backup, Home screen stats widget, and theme Quick Settings tile.
- **User-Facing Behavior:**
  - `OperationsScreen`: Inspect active/recent/interrupted jobs, per-item transfer & Vault handoff audit rows, cancel/retry/dismiss transfers, and monitor OCR progress.
  - `ErrorLogScreen`: Filter/resolve/export (`Downloads` JSON/TXT) or share privacy-sanitized diagnostic bundles (`ErrorLogEngine`, `ErrorLogExporter`).
  - `SettingsScreen`: 23 settings, metadata JSON export/import (`MetadataBackup`), one-tap SAF media folder backup (`MediaBackup`), default-app role status (`DefaultApps`), quarantine list, disk cache sizing (`FarCacheManager`), language picker (`System`/`English`/`Urdu` RTL), theme/accent switcher, and debug fixtures link (debug builds only).
  - `LibraryStatsWidgetProvider` & `ThemeTileService`: Live home screen library count/storage widget and Quick Settings theme cycler.
- **Files / Components:** `feature/operations/OperationsScreen.kt`, `feature/diagnostics/ErrorLogScreen.kt`, `feature/recovery/DbRecoveryScreen.kt`, `feature/settings/SettingsScreen.kt`, `core/database/MetadataBackup.kt`, `core/storage/MediaBackup.kt`, `core/common/ErrorLogEngine.kt`, `app/LibraryStatsBridge.kt`.
- **Data / APIs:** Room, DataStore, `AppWidgetProvider`, `TileService`, `AppCompatDelegate.setApplicationLocales`.
- **Edge Cases & Limitations:** In `UtilityNavGraph.kt:170`, `simSnapshot` in Settings initializes via `UnavailableSimServiceGateway.inspectStatus()` before asynchronously loading `shell.simGateway.inspectStatus()` inside `produceState`.
- **Status:** ✅ Working

---

## 5. UI / UX

### Screen-by-Screen Inventory

| Route / Entry | Screen Composable | File Path | Purpose |
| :--- | :--- | :--- | :--- |
| `OnboardingRoute` | `OnboardingScreen` | `feature/onboarding/Onboarding.kt` | Initial permission & privacy onboarding |
| `MainRoute` (Photos -> Library) | `GalleryScreen` | `feature/gallery/GalleryScreen.kt` | Paged timeline grid, pinch-zoom, sort, multi-select |
| `MainRoute` (Photos -> Albums) | `AlbumsScreen` | `feature/albums/LibraryScreens.kt` | Smart collections, Memories, custom albums, device folders, quick-lock |
| `MainRoute` (Photos -> Search) | `SearchScreen` | `feature/albums/LibraryScreens.kt` | Offline FTS4 + OCR + tag + filter search & saved searches |
| `MainRoute` (Files) | `FilesScreen` + `FilePreview` | `feature/files/FilesScreen.kt`, `FilePreview.kt` | Dual-pane/desktop-adaptive SAF file manager & inline previewer |
| `MainRoute` (Camera) / `CameraRoute` / `CameraActivity` | `CameraHost` -> `CameraScreen` | `CameraActivity.kt`, `feature/camera/CameraScreen.kt` | Viewfinder, modes (`Video`/`Photo`/`Square`/`Scan`), histogram, QR, doc scan adjust |
| `AlbumRoute(albumId)` | Inline album gallery | `app/LibraryNavGraph.kt`, `GalleryScreen.kt` | Album grid, rename/pin/cover/add/remove items |
| `CollectionRoute(kind)` | Inline collection / `TrashManagerScreen` | `app/LibraryNavGraph.kt`, `feature/storage/TrashManagerScreen.kt` | Favorites, Videos, Screenshots, FarCamera, Recents, Uncategorized, DeviceFolder, Memory, Trash |
| `CompareRoute(leftId, rightId)` | `CompareScreen` | `feature/viewer/CompareScreen.kt` | Side-by-side photo comparison & diff controls |
| `DuplicatesRoute` | `DuplicatesScreen` | `feature/duplicates/Duplicates.kt` | Exact SHA-256, Similar perceptual hash, Bursts, Blurry review |
| `ExcludedFoldersRoute` | `ExcludedFoldersScreen` | `app/LibraryDetailScreens.kt` | Hidden / timeline-excluded / OCR-excluded folder rules |
| `ViewerRoute` | `ViewerScreen` + `VideoPlayer` | `feature/viewer/ViewerScreen.kt`, `feature/video/VideoPlayer.kt` | Fullscreen media pager, EXIF/histogram/OCR sheets, Video playback & trim |
| `EditorRoute(uri, mediaId)` | `EditorScreen` | `feature/editor/EditorScreen.kt` | Non-destructive image adjustment, presets, crop, rotate, redaction |
| `StorageRoute` | `StorageAnalyzerScreen` | `feature/storage/StorageAnalyzerScreen.kt` | Category storage bars & large-item cleanup |
| `SettingsRoute` | `SettingsScreen` | `feature/settings/SettingsScreen.kt` | Appearance, privacy/app lock, camera, OCR, backups, defaults, diagnostics |
| `ConnectionsRoute` | `ConnectionsScreen` | `feature/connections/ConnectionsScreen.kt` | Vault-Secure-App companion probe, protocol/audit details |
| `OperationsRoute` | `OperationsScreen` | `feature/operations/OperationsScreen.kt` | WorkManager/SAF/batch/Vault transfer journal & retry |
| `ErrorLogRoute` | `ErrorLogScreen` | `feature/diagnostics/ErrorLogScreen.kt` | Offline crash/error diagnostic viewer & bundle exporter |
| `DebugFixturesRoute` *(debug only)* | `DebugFixturesScreen` | `app/src/debug/java/com/example/debug/DebugFixturesScreen.kt` | Synthetic library stress-test fixture generator |
| Overlay Gate / Recovery | `AppLockGateOverlay` / `DbRecoveryHostScreen` | `core/common/AppLockManager.kt`, `feature/recovery/DbRecoveryScreen.kt` | Whole-app biometric/PIN gate & DB salvage summary |

### Component Library / Design System (`ui/components/MinimalComponents.kt`, `ui/feedback/Feedback.kt`, `ui/glass/Glass.kt`)
- **Surface & Chrome Primitives:** `EditorialGlassCard`, `Modifier.glass(GlassKind.Bar | Chip | Sheet | Overlay)` (pure-Compose translucent gradient + `0.75.dp` hairline border), `ambient editorialBackdrop()`, `FarTopBar`, `GlassBottomBar`, `GlassNavRail`.
- **Interactive Controls & Feedback:** `FarFilterPill`, `FarFilterDrawer`, `EmptyState` (with bundled editorial `.jpg` art `img_empty_gallery.jpg` / `img_empty_files.jpg`), `ErrorCard`, `GlassToast`, `OperationProgressSheet`, `Skeleton`, `FarErrorBoundary`.

### Color Palette, Typography & Spacing Scale (`ui/theme/Theme.kt`, `ui/theme/Type.kt`)
- **Color Modes (`ThemeMode`):** `System`, `Light` (`#F7F5F0` warm paper background, `#FFFFFF` surface, `#111318` text), `Dark` (`#0A0C10` background, `#14171F` surface, `#F4F5F7` text), `Amoled` (`#000000` background, `#0B0B0E` surface), `HighContrast` (`1.5.dp` crisp borders, solid surfaces with no glass transparency). Optional Android 12+ Material You `dynamicColor` passes through `enforceThemeContrast`.
- **Curated Accent Palette (`FarPalette`):** `Slate #476A94` (default), `Blue #0A84FF`, `Green #2FA858`, `Orange #E68A00`, `Purple #9F5AF2`, `NeonCyan #00E5FF`, `NeonPink #FF2A85`. Studio accents: `CameraYellow #FFD60A`, `RecordRed #FF3B30`.
- **Semantic Colors (`FarSemanticColors`):** `success`, `successContainer`, `warning`, `warningContainer`, `info`, `cardBorder`, `elevatedSurface` adjusted per light/dark/AMOLED/high-contrast.
- **Typography (`FarTypography`):** Bundled local `.ttf` fonts in `app/src/main/res/font/`: `Space Grotesk` (`display*`, `headline*`), `Plus Jakarta Sans` (`title*`, `body*`, `label*`), `JetBrains Mono` (`MonoFont` for sizes, hashes, dates, EXIF, and error codes).
- **Spacing & Shapes:** `FarSpacing` (`screenPadding = 16.dp`, `sectionGap = 12.dp`, `itemGap = 8.dp`, `tightGap = 4.dp`, `minTouch = 48.dp`, `bottomNavHeight = 56.dp`, `bottomDockClearance = 96.dp`); `FarShapes` (`2.dp`, `8.dp`, `14.dp`, `22.dp`, `28.dp`).

### Navigation Model
- Type-safe `@Serializable` `NavHost` (`FarRoutes.kt`, 16 route destinations) across `AppNav.kt`, `LibraryNavGraph.kt`, `StudioNavGraph.kt`, and `UtilityNavGraph.kt`.
- Inside `MainRoute`, `FarTab` (`Photos`, `Files`, `Camera`) switches primary workspaces, and `PhotosSubTab` (`Library`, `Albums`, `Search`) switches gallery views. Secondary/overlay screens wire `BackHandler` appropriately.

### Layout Patterns & Responsiveness Status
- **Phone Compact (`< 600.dp`):** Floating `GlassBottomBar` dock + single-pane gallery (`2..5` pinchable columns) and push-style `FilesScreen` locations view.
- **Medium / Tablet (`>= 600.dp`):** `GlassNavRail` replaces the bottom navigation bar (`MainShellContent.kt:181`).
- **Expanded / Desktop (`>= 840.dp`, inspector default-open `>= 1040.dp`):** `FilesScreen.DesktopLayout` activates 3-pane browsing (Places sidebar + directory table/grid + toggleable `DesktopInspectorPane`).
- **Responsiveness Status:** ✅ Adaptive across compact phones, foldables, and tablets (`WindowWidthSizeClass` / `BoxWithConstraints`).

### Accessibility Notes
- Enforced `48.dp` minimum touch targets (`FarSpacing.minTouch` / `minimumInteractiveComponentSize`), non-null `contentDescription` on icon buttons/images, `HighContrast` theme + `enforceThemeContrast`, `ReduceMotion`, `ReduceTransparency`, `AppLock` `FLAG_SECURE`, and complete **Urdu RTL** localization (`res/values-ur/strings.xml`, `supportsRtl="true"`).

### Animations & Transitions (`FarMotion`)
- Spring physics (`dampingRatio = 0.82f`, `stiffness = 380f`) for spatial movement and `180ms` `FastOutSlowInEasing` tweens for opacity, collapsing to `80ms`/`60ms` when `Settings.Global.ANIMATOR_DURATION_SCALE == 0f` (`rememberSystemReducedMotion`) or `reduceMotion` is toggled.

### Overall Look & Feel
- Editorial darkroom / frosted-glass gallery aesthetic: warm off-white paper or deep obsidian/AMOLED canvases, crisp tabular monospace metadata (`JetBrains Mono`), generous `16.dp` screen margins, hairline card borders, and unobtrusive chrome that recedes behind photos and videos.

---

## 6. Data & State

### Room Database (`FarDatabase` v8 — `core/database/Db.kt`)
Schema exported to `app/schemas/com.example.core.database.FarDatabase/1.json`–`8.json`. Contains **26 `@Entity` classes** (including **3 `@Fts4` virtual tables**) and **18 `@Dao` interfaces**.

| Table Name | Entity Class | Primary Key / Indices | Purpose |
| :--- | :--- | :--- | :--- |
| `album` | `AlbumEntity` | `id` (auto) | User-created albums (`name`, `description`, `pinned`, `coverMediaId`) |
| `album_media` | `AlbumMediaRef` | `(albumId, mediaId)`; idx `mediaId` | Album membership & sort `position` |
| `favorite` | `FavoriteEntity` | `mediaId` | Starred gallery media IDs |
| `tag` / `tag_fts` | `TagEntity` / `TagFtsEntity` | `id` (auto) / `@Fts4` | Custom media tags & FTS4 search |
| `media_tag` | `MediaTagRef` | `(mediaId, tagId)`; idx `tagId` | Tag-to-media attachments |
| `excluded_folder` | `ExcludedFolder` | `relativePath` | Legacy excluded relative paths |
| `recent_view` | `RecentView` | `mediaId` | Recently viewed media timestamps |
| `search_history` | `SearchHistory` | `query` | Recent search strings |
| `saved_search` | `SavedSearch` | `id` (auto) | Named saved filter JSON presets |
| `folder_grant` | `FolderGrant` | `treeUri` | Persisted SAF document tree grants |
| `file_favorite` | `FileFavorite` | `documentUri` | Starred files in Files manager |
| `edit_recipe` | `EditRecipe` | `id` (auto); idx `mediaId` | Non-destructive JSON edit parameters + `outputUri` |
| `ocr_index` / `ocr_fts` | `OcrIndexEntity` / `OcrFtsEntity` | `mediaId` / `@Fts4` | Extracted ML Kit OCR text per image |
| `media_asset` / `media_asset_fts` | `MediaAssetEntity` / `MediaAssetFtsEntity` | `mediaStoreId` / `@Fts4`; idxs `contentUri`, `relativePath`, `sha256`, `(isTrashed, dateTakenMs)` | Reconciled asset metadata, `sha256`, `perceptualHash` (v8), `capturedByFar`, `availability` |
| `selection_session` | `SelectionSessionEntity` | `(sessionId, mediaId)`; idx `sessionId` | Scalable multi-select spillover when >200 items selected |
| `folder_rule` | `FolderRuleEntity` | `relativePath` | Per-folder `hidden`, `excludedFromTimeline`, `excludedFromOcr` |
| `scan_checkpoint` | `ScanCheckpointEntity` | `scope` | Incremental MediaStore/OCR pagination checkpoints |
| `quarantine_item` | `QuarantineItemEntity` | `sourceUri` | Unreadable/malformed items skipped during scans/OCR |
| `operation` | `OperationRecord` | `id` | Operation journal (`Queued`/`Running`/`Paused`/`Completed`/`Partial`/`Failed`/`Interrupted`) |
| `operation_item` | `OperationItemEntity` | `id` (auto); idxs `operationId`, `vaultTransferId` | Per-item SAF & Vault handoff audit (`vaultStatus`, `contentSha256`, `sourceDeleteResult`) |
| `vault_item` | `VaultItemEntity` | `id`; idx `createdAt` | *Dormant* internal AES-GCM encrypted vault media table (`Vault = OFF`) |
| `identity_doc` | `IdentityDocEntity` | `id`; idx `expiryDateMs` | *Dormant* internal encrypted identity documents table (`Vault = OFF`) |
| `error_log` | `ErrorLogEntity` | `id`; idxs `timestampMs`, `status`, `severity`, `cause` | Offline privacy-sanitized error/crash records (auto-trimmed to 500 rows) |

#### Core Room Entity & Domain State Schemas (Field Names & Types)

```kotlin
// Room Entities (app/src/main/java/com/example/core/database/Db.kt)
AlbumEntity(id: Long, name: String, description: String?, createdAt: Long, pinned: Boolean, sortOrder: Int, coverMediaId: Long?)
AlbumMediaRef(albumId: Long, mediaId: Long, position: Int)
FavoriteEntity(mediaId: Long, addedAt: Long)
TagEntity(id: Long, name: String, color: Int)
MediaTagRef(mediaId: Long, tagId: Long)
EditRecipe(id: Long, mediaId: Long, sourceSize: Long, operationsJson: String, outputUri: String?, version: Int, updatedAt: Long)
OcrIndexEntity(mediaId: Long, mediaUri: String, extractedText: String, indexedAt: Long)
MediaAssetEntity(
    mediaStoreId: Long, contentUri: String, displayName: String, relativePath: String, mimeType: String,
    sizeBytes: Long, width: Int, height: Int, durationMs: Long, sha256: String?, capturedByFar: Boolean,
    isTrashed: Boolean, dateTakenMs: Long, dateModifiedSec: Long, lastSeenAt: Long, availability: String, perceptualHash: Long?
)
SelectionSessionEntity(sessionId: String, mediaId: Long, addedAt: Long)
FolderRuleEntity(relativePath: String, hidden: Boolean, excludedFromTimeline: Boolean, excludedFromOcr: Boolean, updatedAt: Long)
ScanCheckpointEntity(scope: String, lastSyncedAt: Long, lastGeneration: Long, lastMediaId: Long, scannedCount: Int)
QuarantineItemEntity(sourceUri: String, displayName: String, reason: String, errorCode: String, createdAt: Long)
OperationRecord(id: String, type: String, status: String, done: Int, total: Int, errorCode: String?, updatedAt: Long)
OperationItemEntity(
    id: Long, operationId: String, sourceUri: String, destUri: String?, status: String, errorCode: String?,
    updatedAt: Long, vaultTransferId: String?, vaultStatus: String?, sourceDeleteResult: String?, contentSha256: String?
)
ErrorLogEntity(
    id: String, timestampMs: Long, appVersion: String, deviceModel: String, osVersion: String, errorCode: String,
    errorMessage: String, stackTrace: String, contextSummary: String, cause: String, severity: String, status: String,
    isFatal: Boolean, stepsToReproduceJson: String
)

// Domain & UI State Models
MediaRow(id: Long, uri: Uri, name: String, mime: String, isVideo: Boolean, sizeBytes: Long, takenMs: Long, durationMs: Long, width: Int, height: Int, relativePath: String?, dateModifiedSec: Long)
ViewerItem(id: Long, uri: String, title: String, subtitle: String?, isVideo: Boolean, isFavorite: Boolean)
EditState(brightness: Float, contrast: Float, saturation: Float, warmth: Float, vignette: Float, rotationQuarter: Int, flipH: Boolean, straightenDeg: Float, cropRatio: Float?, cropLeft: Float, cropTop: Float, cropRight: Float, cropBottom: Float, preset: String, redactions: List<RedactionStroke>)
RedactionStroke(mode: RedactionMode, radiusNorm: Float, points: List<RedactionPoint>) // RedactionPoint(x: Float, y: Float)
CameraCapabilities(lensZoomStops: List<Float>, minZoom: Float, maxZoom: Float, hasFlash: Boolean, exposureRange: ClosedFloatingPointRange<Float>, modes: List<CameraMode>, hasFrontCamera: Boolean, hardwareLevelLabel: String, supportsRaw: Boolean, maxFps: Int, hasOpticalStabilization: Boolean, focalLengthsMm: List<Float>, supportedVideoQualities: List<VideoQualityOption>, supportsAudio: Boolean)
CameraUiState(mode: CameraMode, zoom: Float, flash: FlashMode, recording: Boolean, recordingSeconds: Int, timerSeconds: Int, countdown: Int?, exposureEv: Float, aeAfLocked: Boolean, lastCaptureUri: String?, lastCaptureWasScan: Boolean, gridOn: Boolean, levelEnabled: Boolean, burstMode: Boolean, burstCount: Int?, qrEnabled: Boolean, qrResult: String?, permissionGranted: Boolean, micPermissionGranted: Boolean, error: ErrorInfo?, videoQuality: VideoQualityOption, audioMuted: Boolean, lastCaptureIsVideo: Boolean, scanPages: List<String>, retakeScanIndex: Int?, histogramEnabled: Boolean, lumaBins: List<Float>, aspectWide169: Boolean, pendingScanAdjustUri: String?)
FileEntry(id: String, name: String, isDirectory: Boolean, sizeBytes: Long?, modifiedLabel: String?, typeLabel: String, mime: String?, canRename: Boolean, canDelete: Boolean, canMove: Boolean, isStarred: Boolean, contentUri: String?, subtitlePath: String?)
Place(id: String, label: String, icon: ImageVector, usedFraction: Float?, available: Boolean, isGrant: Boolean, isExposedToPicker: Boolean, subtitle: String?)
FilesUiState(places: List<Place>, selectedPlaceId: String?, crumbs: List<String>, entries: UiState<List<FileEntry>>, view: FilesView, sort: SortColumn, ascending: Boolean, showHidden: Boolean, searchQuery: String, selection: Set<String>, clipboardCount: Int, searchSubfolders: Boolean, searchScanning: Boolean, isCurrentPinned: Boolean, folderSummary: Pair<Int, Long>?, refreshing: Boolean)
```

### State Management Structure & Preferences Stores
- **ViewModels (`AndroidViewModel` + `StateFlow`):**
  - `AppViewModel` (`MainActivity.kt`): App access permission state (`Access`), first-run onboarding state, `FarDatabase`, `SettingsStore`.
  - `GalleryViewModel` (`core/media/MediaRepository.kt`): Paging 3 timeline flow, `libraryRows`, album/collection/memory derivations, search queries, OCR stats, `SelectionStore`.
  - `FilesViewModel` (`feature/files/FilesViewModel.kt`): SAF places, directory stack (`crumbs`), clipboard, recursive search, WorkManager transfer status, `ExposedDocumentsStore`.
  - `CameraViewModel` (`feature/camera/CameraManager.kt`): Camera2 hardware capability probe, `CameraUiState`, countdown/burst/recording timers, multi-page scan queue.
- **Cross-Screen Coordinator:** `FarShellCoordinator` (`app/MediaMutationCoordinator.kt`) holds `viewerList`, `viewerIndex`, confirmation dialog targets, `ActivityResultLauncher` handles, and shared `FarGlassState`.
- **`SettingsStore` (`far_settings` DataStore):** Stores 23 `FarSettings` fields (`theme: ThemeMode`, `accentIndex: Int`, `dynamicColor: Boolean`, `reduceMotion: Boolean`, `reduceTransparency: Boolean`, `haptics: Boolean`, `gridColumns: Int`, `onboardingDone: Boolean`, `trashDays: Int`, `resumeVideo: Boolean`, `stripLocationOnShare: Boolean`, `volumeKeyShutter: Boolean`, `mirrorSelfie: Boolean`, `cameraGrid: Boolean`, `ocrEnabled: Boolean`, `memoriesEnabled: Boolean`, `languageTag: String`, `albumSort: AlbumSort`, `pinnedFolders: List<PinnedFolderShortcut>`, `diskCacheMb: Int`, `appLockEnabled: Boolean`, `appLockTimeoutSec: Int`, `lockHideRecents: Boolean`).
- **`VideoPositionStore` (`far_video_positions` DataStore):** LRU-capped (100 entries) JSON map of `uri -> positionMs`.
- **`TransferJobStore` (`far_transfer_jobs` DataStore):** Serialized `TransferJobSpec` per operation ID for pausing/resuming SAF `FileTransferWorker` jobs.
- **`ExposedDocumentsStore` (`far_exposed_documents` SharedPreferences):** Opt-in list of SAF trees exposed via `FarDocumentsProvider`.
- **`LibraryStatsBridge` (`far_widget_stats` SharedPreferences):** Cached photo/video/favorite counts and bytes for `LibraryStatsWidgetProvider`.

### State & Companion Service Contract
- **No Remote HTTP APIs:** Zero network endpoints.
- **Vault-Secure-App Companion Protocol (`FarGalleryIntegrationContract` v1):**
  - Target package: `com.aistudio.simvault.pzxyvw`.
  - Probes companion install, exported handler, and `com.aistudio.fargallery.PROTOCOL_VERSION` metadata via `SimServiceGatewayImpl`.
  - Launches `ACTION_SEND`/`ACTION_SEND_MULTIPLE` (`MOVE_TO_VAULT`, `DESTINATION_FOLDER = "Far-Gallery"`, `SOURCE_ACTION = "DELETE_AFTER_VERIFIED_IMPORT"`) and parses `RESULT_ITEM_RESULTS` bundles (`STATUS_VERIFIED`, `STATUS_DUPLICATE_REUSED`, etc.) in `FarGalleryTransferUseCase` before requesting `createTrashRequest`/`createDeleteRequest`.

### Permissions Model
- **Media:** `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED` (API 34+), `READ_EXTERNAL_STORAGE` (maxSdk 32), `ACCESS_MEDIA_LOCATION`. Partial-access aware (`Access.Full` / `Access.Selected` / `Access.None`).
- **Hardware / Notifications:** `CAMERA`, `RECORD_AUDIO`, `POST_NOTIFICATIONS` (optional transfer progress).
- **Prohibited / Never Requested:** `INTERNET`, `ACCESS_NETWORK_STATE`, `MANAGE_EXTERNAL_STORAGE`, `QUERY_ALL_PACKAGES`.

---

## 7. How to Run / Build / Test / Deploy

### Prerequisites
- JDK 17+ (configured for Java 11 compile target) & Android SDK (`compileSdk 36.1`, `minSdk 30`, `ANDROID_SDK_ROOT` set).
- Do **not** create `local.properties` in container/CI environments (`README_DEV.md`).
- System `gradle` or `./gradlew` (Gradle 9.3.1 wrapper).

### Install Steps
- Gradle resolves and caches all Maven dependencies automatically on first build from `gradle/libs.versions.toml` (no separate `npm install`-style step; offline/private Maven repositories are configured in `settings.gradle.kts`).
- Install debug APK onto a connected device/emulator (API 30+) via `./gradlew :app:installDebug` (or rebuild via the AI Studio streaming emulator).

### Dev Server Command
- **N/A (Native Android APK):** There is no web/Node dev server. Iterate by rebuilding/installing `:app:assembleDebug` via Android Studio **Run** or `./scripts/build_debug.sh`.

### Build, Lint & Test Commands

```bash
# 1. Verify strict-offline manifest rule & build Debug APK
./scripts/build_debug.sh
# Equivalent:
gradle :app:verifyNoInternetPermission :app:assembleDebug --console=plain

# 2. Run all 24 JVM + Robolectric test suites & manifest offline checks
./scripts/test_all.sh
# Equivalent:
gradle :app:verifyNoInternetPermission :app:testDebugUnitTest --console=plain

# 3. Run Android Lint & Release Kotlin compilation check (no upload keystore needed)
./scripts/lint.sh
# Equivalent:
gradle :app:lintDebug :app:compileReleaseKotlin --console=plain
# Or vitals check from README.md:
gradle :app:compileReleaseKotlin :app:lintVitalRelease --console=plain

# 4. Run instrumented Android tests (requires local workstation + ADB emulator/device API 30+)
gradle :app:connectedDebugAndroidTest --console=plain

# 5. Build minified/shrunk Release APK/AAB (requires release signing env vars)
KEYSTORE_PATH=/path/to/upload.jks STORE_PASSWORD=... KEY_PASSWORD=... \
  gradle :app:assembleRelease --console=plain
```

### Deployment Target & Signing Notes
- **Target:** Android API 30–36 (`minSdk = 30`, `targetSdk = 36`) signed APK (`assembleRelease`) or Android App Bundle (`bundleRelease`).
- **`debug` build:** Signed automatically with `debug.keystore` (`debugConfig` in `app/build.gradle.kts`).
- **`release` build:** Runs R8 (`isMinifyEnabled = true`, `isShrinkResources = true`) with `proguard-rules.pro` and signs via `KEYSTORE_PATH` (fallback `${rootDir}/my-upload-key.jks`), `STORE_PASSWORD`, `KEY_PASSWORD`, and alias `upload`.

---

## 8. Conventions & Code Style

- **Naming Conventions:**
  - Kotlin files/classes/composables use `PascalCase`; functions and properties use `camelCase`; constants use `UPPER_SNAKE_CASE`.
  - Compose interactive test tags use `Modifier.testTag("snake_case")`.
  - XML strings use descriptive `snake_case` keys (`res/values/strings.xml` + `res/values-ur/strings.xml`, verified **788** `<string>` entries each); vector/image assets use `ic_` / `img_` prefixes.
- **Folder Organization Rules:**
  - `com.example` (`MainActivity`, `CameraActivity`, `FarApplication`)
  - `com.example.app.*` (routes, navigation graphs, shell coordinator, intent router, widget/tile)
  - `com.example.core.{common,database,media,storage,integration,vault}` (headless business/data/reliability infrastructure)
  - `com.example.feature.{albums,camera,connections,diagnostics,duplicates,editor,files,gallery,onboarding,operations,recovery,settings,storage,video,viewer}` (screen UI & feature engines)
  - `com.example.ui.{brand,components,feedback,glass,nav,theme}` (pure design system)
  - `com.example.shared.local` (shared MediaStore wrappers & intent safety guards)
- **Formatting & Import Ordering Rules:**
  - Uses Kotlin official code style (`kotlin.code.style=official` in `gradle.properties`) and `android.nonTransitiveRClass=true`.
  - No `.editorconfig`, `ktlint`, or `detekt` configuration files exist in the repository; standard Android Studio Kotlin formatting and Android Lint (`scripts/lint.sh`) apply.
- **Strict Reliability & Privacy Guardrails (`FAR_RULES.md`):**
  - Never use `!!`, never run disk/DB/bitmap decode on the main thread, never call `deleteDatabase("far.db")`, never write non-atomic files (`IS_PENDING` / temp-then-rename), wrap external APIs in `FarResult`/`farCatching`, keep originals safe (`G4`), and honor hidden/excluded folder rules across search/OCR/memories/widgets (`G15`).
- **Schema Governance:** Any `FarDatabase` entity change requires incrementing `CURRENT_VERSION`, adding an explicit `Migration`, exporting the `.json` schema via KSP, and adding a migration test in `DatabaseMigrationAndRecoveryTest.kt`.
- **Commit / Branch Conventions:** `⚠️ UNCLEAR — verify` (no `.git` repository history or `CONTRIBUTING.md` is present in this workspace snapshot).

---

## 9. Known Issues, TODOs & Tech Debt

### TODO / FIXME / HACK Scan
- **Zero** `TODO`, `FIXME`, `HACK`, or `XXX` markers found in `app/src/`, `build.gradle.kts`, `app/build.gradle.kts`, or `gradle/` (verified via `grep`).

### Tech Debt, Incomplete Cleanup & Limitations
1. **Eager In-Memory `libraryRows` Snapshot (`core/media/MediaRepository.kt:498`):**
   While main `GalleryScreen` and `SearchScreen` timelines stream via Paging 3, `GalleryViewModel.libraryRows` still runs `repo.queryAll(...)` to build `rowById`, `albumUis`, `deviceFolders`, `memories`, `StorageAnalyzerScreen`, and `DuplicatesScreen`. Libraries with 50k+ items pay extra RAM and CPU sorting/grouping cost.
2. **Batch Media Mutations Not Backed by WorkManager (`app/MediaMutationCoordinator.kt`):**
   SAF file transfers (`FileTransferWorker`) and OCR (`OcrIndexWorker`) survive process death via WorkManager, whereas `runBatchResize`, `runBatchRename`, `runBatchDateShift`, `runBatchApplyRecipe`, and `runCreation` run inside `FarShellCoordinator`'s coroutine `scope`. Background process termination cancels them (`OperationRecord` stays marked `Interrupted` on next launch without auto-resume).
3. **Remaining Hardcoded English UI Strings in Kotlin:**
   Despite comprehensive `strings.xml` + `values-ur/strings.xml` coverage, scattered `Text("...")` / toast literals remain untranslated in `app/LibraryDetailScreens.kt` (e.g., lines 295, 304, 320, 409, 413, 443, 510, 1152–1177), `feature/duplicates/Duplicates.kt:537`, `feature/settings/SettingsScreen.kt:612`, `feature/camera/CameraScreen.kt:611`, `app/AppNav.kt:378,849`, `app/StudioNavGraph.kt:99`, and `app/MediaMutationCoordinator.kt:231,254,530,566`.
4. **Oversized Feature Source Files (>1,000 LOC):**
   Eleven Kotlin files exceed 1,000 lines (`EditorScreen.kt` 1,846 lines; `CameraScreen.kt` 1,657 lines; `Db.kt` 1,417 lines; `FilesScreen.kt` 1,350 lines; `LibraryDetailScreens.kt` 1,305 lines; `GalleryScreen.kt` 1,257 lines; `LibraryScreens.kt` 1,255 lines; `SettingsScreen.kt` 1,230 lines; `CameraManager.kt` 1,202 lines; `FilesViewModel.kt` 1,150 lines; `Duplicates.kt` 1,138 lines), increasing cognitive load and merge friction.
5. **Dormant Internal Vault Footprint (`core/vault/*`, `Db.kt`):**
   `VaultCrypto.kt`, `VaultRepository.kt`, `VaultItemEntity`, and `IdentityDocEntity` remain in the codebase and Room v8 schema even though internal Vault UI is permanently OFF (`FAR_DECISIONS.md`) in favor of `Vault-Secure-App`.
6. **In-Memory `viewerList` & Non-Serialized Sheet Targets (`MediaMutationCoordinator.kt`):**
   `viewerList` and active batch dialog targets (`batchResizeTargets`, `vaultConfirmTargets`, etc.) reside on `FarShellCoordinator` rather than SavedStateHandle/DB IDs, so Android process death while backgrounded resets the open viewer pager stack.
7. **Isolated Hardcoded `Color(0x...)` Literals in Dark Viewfinders/Viewers:**
   `CameraManager.kt` (`1026, 1075, 1090`), `CameraScreen.kt` (`485, 950`), `CompareScreen.kt` (`382`), and `ViewerScreen.kt` (`359`) use inline `Color(0x...)` values instead of referencing `FarPalette` / `MaterialTheme.colorScheme`.
8. **Transient Settings Companion Status Initializer (`app/UtilityNavGraph.kt:170`):**
   `SettingsRoute` initializes `simSnapshot` with `UnavailableSimServiceGateway.inspectStatus()` for one composition frame before `produceState` reads `shell.simGateway.inspectStatus()`.

---

## 10. Open Areas for Improvement

### 🚀 New Feature Ideas
1. **Saved-Progress Batch Media Worker:** Migrate `BatchMediaOps`, `ExifDateShifter`, and `CollageEngine`/`PdfExporter` into a `MediaBatchWorker` (mirroring `FileTransferWorker` + `OperationItemDao`) so long resize/look/date-shift jobs survive app backgrounding, show a progress notification, and support per-item retry.
2. **Smart On-Device Duplicate Auto-Pick Rules:** Extend `DuplicatesScreen` (`Exact`, `Similar`, `Bursts`, `Blurry`) with deterministic "Keep highest resolution / Keep Far-edited / Keep oldest" quick-selection rules while continuing to lock protected Favorites/Album items.
3. **Interactive EXIF & GPS Strip Inspector Sheet:** Upgrade `QuickSharePresetDialog` (`ShareMetadataDiff`) into a field-by-field preview showing exact EXIF tags (Camera model, GPS coordinates, software, timestamp) that will be preserved vs stripped prior to sharing.
4. **Motion / Video Frame Burst Capture in Editor & Viewer:** Allow exporting a short animated WebP or multi-frame contact grid directly from a `VideoPlayer` range selection (`TrimPanel` + `FrameGrabber`).

### ✨ Existing-Feature Enhancements
5. **Streaming SQLite / Paginated Storage & Duplicate Analysis:** Back `StorageAnalyzerScreen`, `CollectionRoute` counts, and `DuplicatesScreen` candidate discovery via paginated/SQL queries on `media_asset` (`MediaAssetDao`) instead of materializing all `libraryRows` in `GalleryViewModel`.
6. **Hardware RAW (`DNG`) Capture Toggle When Supported:** `CameraCapabilities.supportsRaw` is already detected from Camera2 (`CameraManager.kt`); expose an explicit RAW+JPEG toggle for devices that support `REQUEST_AVAILABLE_CAPABILITIES_RAW`, gated strictly behind `caps.supportsRaw`.
7. **Live Document Boundary Overlay Before Shutter in `Scan` Mode:** Run lightweight edge/quadrilateral detection on `ImageAnalysis` frames during `CameraMode.Scan` so users see the 4-corner quad preview live in the viewfinder before capturing into `DocScanAdjustDialog`.
8. **Saved-State Resilient Viewer Session:** Persist `viewerList` media IDs/URIs + `viewerIndex` in `SelectionSessionDao` (or `SavedStateHandle`) so process death in `ViewerRoute` restores the exact photo position.

### 🎨 UI Polish Opportunities
9. **Complete String Extraction & Urdu RTL Parity:** Move remaining hardcoded strings in `LibraryDetailScreens.kt`, `Duplicates.kt`, `SettingsScreen.kt`, `CameraScreen.kt`, `AppNav.kt`, `StudioNavGraph.kt`, and `MediaMutationCoordinator.kt` into `res/values/strings.xml` + `res/values-ur/strings.xml` (keeping 100% key parity).
10. **Tokenize Remaining Inline Viewfinder/Viewer Colors:** Move inline `Color(0x...)` literals in `CameraManager.kt`, `CameraScreen.kt`, `CompareScreen.kt`, and `ViewerScreen.kt` into `FarPalette` / `FarSemanticColors` in `ui/theme/Theme.kt`.
11. **Split Oversized Feature Files:** Decompose `EditorScreen.kt` (1,846 lines -> engine + canvas + tool panels), `CameraScreen.kt` (1,657 lines -> HUD + scan drawer + doc-adjust dialog), `FilesScreen.kt`, and `LibraryScreens.kt` into <500-line cohesive files for maintainability.

### 🧭 UX Flow Improvements
12. **Eliminate Flash of "Unavailable" on `SettingsRoute` Companion Card:** Cache or synchronously seed the last known `SimServiceStatusSnapshot` in `SettingsRoute` (`UtilityNavGraph.kt:170`) rather than seeding `produceState` with `UnavailableSimServiceGateway.inspectStatus()`.
13. **Direct "Open Folder in Far Files" Action from Album/Media Info:** Let users jump straight from a photo's EXIF/Details sheet (`LibraryDetailScreens.kt`) or `DeviceFolder` view into the matching directory inside `FilesScreen` when a matching `FolderGrant` exists.
14. **Pre-Action Undo Preview for Batch Look & Date Shift:** Show a 1-item live thumbnail/timestamp delta preview inside `BatchDateShiftDialog` and `BatchApplyLook` using actual selected item metadata rather than generic fallback samples.

### 🐛 Likely Bug Fixes
15. **Selection Reconciliation on Background MediaStore Mutations:** Audit `SelectionStore` when external apps delete or trash items currently in a >200 Room-backed `selection_session` so stale IDs cannot propagate into `BatchMediaOps` or Vault handoffs.
16. **Confirm `FileTransferWorker` Cleanup After `Dismiss`/`ClearAll` Edge Cases:** Ensure dismissing an active or paused job in `OperationsScreen` calls `WorkManager.cancelUniqueWork` before clearing `operation` / `operation_item` / `TransferJobStore` rows (`UtilityNavGraph.kt:155,239`).

### ⚡ Performance & Code-Quality Wins
17. **Eliminate Duplicate `MediaScanner` vs `libraryRows` MediaStore Queries:** Consolidate `MediaScanner.syncIncremental` (`MediaAssetDao`) and `GalleryViewModel.libraryRows` so MediaStore is scanned once incrementally and `media_asset` serves albums, memories, folders, and storage breakdown via indexed Room SQL queries.
18. **Background-Thread Perceptual Hash Pre-Warming:** Schedule incremental `PerceptualHashEngine` computation alongside or chained after `MediaScanner` / `OcrIndexWorker` (respecting thermal checks) so opening `Duplicates -> Similar` on 10k+ libraries is near-instant.
19. **Defer `DbRecoveryEngine` Disk Check & Unused `core/vault` Audit:** Audit whether dormant `core/vault/*` classes can be stripped or cleanly isolated, and guard `RecoveringOpenHelper.prepareBeforeFirstOpen()` metrics so startup I/O stays minimal under `StrictModeGuard`.

---

## 11. Quick-Reference Cheat Sheet

| If you want to change… | Look at… |
| :--- | :--- |
| App name, package ID, SDK versions, R8, `verifyNoInternetPermission` | `app/build.gradle.kts`, `metadata.json`, `gradle/libs.versions.toml` |
| App entry points, deep links, intent filters, permissions | `app/src/main/AndroidManifest.xml`, `MainActivity.kt`, `CameraActivity.kt`, `app/IntentRouter.kt` |
| Navigation routes (`@Serializable`) & destination graphs | `app/FarRoutes.kt`, `app/AppNav.kt`, `app/LibraryNavGraph.kt`, `app/StudioNavGraph.kt`, `app/UtilityNavGraph.kt` |
| Shared shell state, trash/delete/write consent launchers, batch runners | `app/MediaMutationCoordinator.kt`, `app/BatchDialogs.kt`, `app/MainShellContent.kt` |
| Theme colors, glassmorphism tokens, typography, spacing, motion | `ui/theme/Theme.kt`, `ui/glass/Glass.kt`, `ui/components/MinimalComponents.kt`, `ui/nav/GlassBottomBar.kt` |
| Timeline grid, Paging 3 queries, MediaStore filters, multi-select | `feature/gallery/GalleryScreen.kt`, `core/media/MediaRepository.kt`, `core/media/MediaDataSource.kt`, `core/media/SelectionStore.kt` |
| Photo viewer, zoom, EXIF/histogram overlay, compare screen | `feature/viewer/ViewerScreen.kt`, `feature/viewer/CompareScreen.kt`, `core/media/HistogramEngine.kt`, `core/media/ExifScrubber.kt` |
| Video playback, PiP, keyframe strip, Media3 trimming | `feature/video/VideoPlayer.kt`, `feature/settings/SettingsScreen.kt` (`VideoPositionStore`) |
| Non-destructive photo editor, redaction, collages, PDF export | `feature/editor/EditorScreen.kt`, `feature/editor/CollageEngine.kt`, `feature/editor/PdfExporter.kt`, `feature/editor/CreationStudioDialog.kt` |
| Camera modes, capabilities, luma histogram, QR, doc perspective warp | `feature/camera/CameraScreen.kt`, `feature/camera/CameraManager.kt`, `feature/camera/DocPerspectiveEngine.kt`, `feature/camera/QrParser.kt` |
| Albums, memories, collections, search parser, offline OCR worker | `feature/albums/LibraryScreens.kt`, `feature/albums/SearchQueryParser.kt`, `app/LibraryDetailScreens.kt`, `core/media/OcrIndexer.kt`, `core/media/OcrWorkManager.kt` |
| Duplicate, perceptual similarity, burst & blur cleanup | `feature/duplicates/Duplicates.kt`, `core/media/PerceptualHashEngine.kt` |
| SAF file manager, previewer, zip, transfers, `DocumentsProvider` | `feature/files/FilesScreen.kt`, `feature/files/FilesViewModel.kt`, `feature/files/FilePreview.kt`, `core/storage/DocumentOps.kt`, `core/storage/FileTransferWorker.kt`, `core/storage/FarDocumentsProvider.kt` |
| App Lock, biometric gate, `FLAG_SECURE` | `core/common/AppLockManager.kt` |
| Companion Vault-Secure-App integration (`com.aistudio.simvault.pzxyvw`) | `core/integration/fargallery/*`, `core/integration/simservice/*`, `feature/connections/*` |
| Room entities, DAOs, migrations, snapshots, corruption recovery | `core/database/Db.kt`, `core/database/DbSnapshotManager.kt`, `core/database/DbRecoveryEngine.kt`, `core/database/MetadataBackup.kt` |
| Settings, error log, diagnostics, home widget, QS tile | `feature/settings/SettingsScreen.kt`, `core/common/ErrorLogEngine.kt`, `feature/diagnostics/ErrorLogScreen.kt`, `app/LibraryStatsBridge.kt` |
| Localization (English + Urdu RTL) & test suites | `app/src/main/res/values/strings.xml`, `app/src/main/res/values-ur/strings.xml`, `app/src/test/java/com/example/` |

---

## How to Use This Document

Read sections 1–6 for context, then jump to section 10 to pick an improvement area.
