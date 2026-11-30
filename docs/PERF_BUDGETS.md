# Far Gallery Performance Budgets & Measurement Protocol (P05)

Far Gallery targets deterministic performance for **100,000 photos + 5,000 videos + 50,000-entry SAF/local file trees** under strict-offline (`G2`), non-blocking main-thread (`G11`), and bounded memory/cache guardrails (`FarCacheManager`, `FarImageSampling`, `SelectionStore`, `ChunkedMediaIterator`).

---

## 1. Device Tier Budgets

| Metric | Low-tier (2–3 GB RAM, eMMC, 4xA53) | Mid-tier (4–6 GB RAM, UFS 2.x, 60–90 Hz) | High-tier (8+ GB RAM, UFS 3/4, 120 Hz) | Enforcement / Implementation |
|---|---|---|---|---|
| **Cold Start to Interactive Activity** | `<= 1,400 ms` | `<= 850 ms` | `<= 550 ms` | Heavy init dispatched on `FarApplication.appScope` (`Dispatchers.IO`); `baseline-prof.txt` precompiles hot startup paths |
| **First Grid Frame (100k+5k timeline)** | `<= 1,200 ms` | **`<= 800 ms`** | `<= 500 ms` | Paging 3 (`MediaPagingSource` via `MediaDataSource`), offset slices (`pageSize = 90`, `prefetchDistance = 45`), zero full-list eager load on launch |
| **100k Scroll Jank (% missed frames)** | `<= 8%` | **`<= 5%`** | `<= 2%` | Stable item `key`s, Coil memory LRU (`15%` heap), `FarImageSampling.calculateInSampleSize`, transform/alpha-only animations (`G19`) |
| **Search / Filter Latency (105k assets)** | `<= 220 ms` | `<= 100 ms` | `<= 45 ms` | SQLite FTS4 (`media_asset_fts`, `tag_fts`, `ocr_fts`) replacing broad `LIKE '%…%'` full-table scans; 500-arg chunked `IN (...)` |
| **Thumbnail Memory Peak (Coil LRU + Decoder caches)** | `<= 15%` app heap (`<= 48 MB` typical) | `<= 15%` app heap (`<= 96 MB` typical) | `<= 15%` app heap (`<= 128 MB` typical) | `FarCacheManager.MEMORY_CACHE_HEAP_PERCENT = 0.15`; `FarImageSampling` caps decoded bitmap bytes `<= 16 MB`; `onTrimMemory` flushes Coil/Histogram/EXIF caches |
| **Thumbnail Disk Cache Cap** | `256 MB` / `512 MB` (default `512 MB`) | `512 MB` default (`256 / 512 / 1024 MB`) | `512 MB` default (`256 / 512 / 1024 MB`) | User-configurable in **Settings -> Diagnostics -> Thumbnail disk cache limit** (`SettingsStore.diskCacheMb`) |
| **Peak Viewer Memory (single full-res photo)** | `<= 64 MB` | `<= 96 MB` | `<= 128 MB` | Hardware/sampled decode bounded by `FarImageSampling.calculateInSampleSize`, preventing OOM on hostile `20000x20000` PNG headers |
| **Bulk 5,000+ Item Selection & Action** | `<= 1,800 ms` | `<= 900 ms` | `<= 450 ms` | `SelectionStore` keeps `<= 5,000` IDs in memory, spills `> 5,000` to Room `selection_session`, chunks Room writes/deletes in `<= 500`-arg batches |
| **Background Index / Checkpoint Chunk Throughput** | `>= 1,000 rows/s` | `>= 2,500 rows/s` | `>= 5,000 rows/s` | `ChunkedMediaIterator` (`500..2,000` rows/chunk) + `ScanCheckpointEntity` (`scan_checkpoint`), resumable after process death without skips/duplicates |

---

## 2. Hostile Input & Fault Resilience Guardrails

* **Provider failures (`UnreliableMediaDataSource`)**: Null cursor, `SecurityException`, `25s+` hang (`safeMediaStore` timeout), and mid-read vanish are wrapped in `FarResult.Err` and never crash the pager or scanner.
* **Hostile files (`LargeLibraryFixtures.generateHostileCorpus`)**:
  * Zero-byte & truncated JPEG files fail safely without crashes or uncaught exceptions.
  * `20000x20000` PNG (`1.6 GB` raw ARGB) downsamples deterministically via `FarImageSampling.calculateInSampleSize` to stay strictly under `16 MB`.
  * Malformed EXIF APP1 segments scrub/inspect safely.
  * ZIP with `100,000` entries and `../../` zip-slip paths: `SafeZip.extract` rejects traversal names immediately; `SafeZip.inspect` bounds memory via entry inspection cap.
  * `1 GB` sparse file and emoji / RTL / `215+`-char filenames do not trigger OOM or path/buffer overflows.

---

## 3. Measurement Status

* **Host JVM / Robolectric Suite (`LargeLibraryScaleAndPerfTest`)**: Executed against deterministic `FakeMediaDataSource(seed = 42, 100_000 photos, 5_000 videos)` + in-memory/SQLite Room + `SelectionStore` + `ChunkedMediaIterator` + FTS4 + hostile corpus. Actual measured timings are recorded in the P05 Standard Report.
* **On-Device Macrobenchmark & FrameTiming (`LargeLibraryInstrumentedTest` / physical device)**: **UNTESTED in container** (no Android emulator or ADB device is attached in the cloud build container). All `androidTest` sources are compile-verified via `:app:compileDebugAndroidTestKotlin`.
