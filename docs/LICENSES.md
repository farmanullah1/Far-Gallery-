# Third-Party Licenses & Open-Source Attribution (`Far Gallery`)

All libraries and bundled font assets used by **Far Gallery** (`com.example`) are listed below with their verified licenses from `gradle/libs.versions.toml` and bundled `app/src/main/res/font/`. Zero network-dependent SDKs, ad SDKs, analytics, or proprietary icon sets are included.

| Library / Asset | Version / Source | License | Purpose |
|---|---|---|---|
| **AndroidX Core KTX / AppCompat / Splashscreen / Biometric / DocumentFile** | `1.18.0` / `1.7.0` / `1.2.0` / `1.1.0` / `1.1.0` | Apache-2.0 | Core Android compatibility, locales, splash, biometric App Lock, SAF document trees |
| **Jetpack Compose BOM + Material3 + Material Icons + Activity/Navigation/Lifecycle** | BOM `2024.09.00`, Nav `2.8.9`, Activity `1.10.1`, Lifecycle `2.8.7` | Apache-2.0 | Declarative Compose UI, adaptive layouts, M3 tokens, single-activity navigation |
| **AndroidX Room + KSP + SQLite FTS4** | Room `2.7.0`, KSP `2.3.5` | Apache-2.0 | Local `far.db` metadata persistence, full-text OCR search, schema export & migrations |
| **AndroidX Paging + DataStore + WorkManager** | Paging `3.3.6`, DataStore `1.1.7`, Work `2.10.0` | Apache-2.0 | Paged media timeline, settings persistence, battery/thermal-aware background workers |
| **AndroidX CameraX** (`core`, `camera2`, `lifecycle`, `view`, `video`) | `1.5.0` | Apache-2.0 | Hardware-probed Photo, Video, Square, and Scan camera capture |
| **AndroidX Media3** (`exoplayer`, `ui`, `transformer`) | `1.5.1` | Apache-2.0 | Local video playback, PiP controls, and offline video trimming |
| **KotlinX Coroutines** (`core`, `android`, `test`) | `1.10.2` | Apache-2.0 | Structured concurrency across repositories and UI state flows |
| **Coil** (`coil-compose`, `coil-video`) | `2.7.0` | Apache-2.0 | Bounded thumbnail & video frame decoding with LRU disk/memory caches |
| **Google ML Kit** (`text-recognition`, `barcode-scanning`) | `16.0.1` / `17.3.0` | Android SDK Terms / Apache-2.0 | Bundled offline OCR & barcode/QR scanning (DataTransport telemetry components stripped in manifest) |
| **JUnit4 / AndroidX Test / Robolectric** (test scope only) | JUnit `4.13.2`, Test Ext `1.3.0`, Robolectric `4.16.1` | EPL-1.0 / Apache-2.0 / MIT | Fast local JVM & Compose UI verification without emulator dependency |
| **LeakCanary** (`debugImplementation` only; excluded from release APK) | `2.14` | Apache-2.0 | Debug-only memory leak detection (`0 B` release APK impact) |
| **Space Grotesk** (`res/font/space_grotesk.ttf`) | Google Fonts (Bundled) | SIL Open Font License (OFL) 1.1 | Display & screen header typography |
| **Plus Jakarta Sans** (`res/font/plus_jakarta_sans.ttf`) | Google Fonts (Bundled) | SIL Open Font License (OFL) 1.1 | Body & UI control typography |
| **JetBrains Mono** (`res/font/jetbrains_mono.ttf`) | Google Fonts (Bundled) | SIL Open Font License (OFL) 1.1 | Monospace typography for EXIF values, hashes, EV/timer readouts |
