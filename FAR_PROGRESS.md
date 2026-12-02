# FAR Gallery — Progress Tracker

Main pack: `FAR_GALLERY_ULTIMATE_MASTER_PROMPT_PACK_V3.md` (P00–P60).

## How to use
- This file is the long-term memory for the agent. Each prompt updates one row.
- Columns: Prompt | Phase | Status | Commit | Notes | Open issues.

## Phase 0 — Truth & foundation
| Prompt | Status | Commit | Notes | Open issues |
|---|---|---|---|---|
| P00 | DONE | _TBD_ | Repo audit + Phase 0 cleanup completed; repaired `MediaStoreReadWrapper`, `IncomingMediaResolver`, `SharedInboxTest`, and consolidated duplicate navigation contract tests. | Update commit once committed. |
| P01 | DONE | _TBD_ | Full 12-deliverable blueprint written in `docs/ARCHITECTURE_PROPOSAL.md` alongside `P01_ARCHITECTURE_MIGRATION_IMPLEMENTATION_PROPOSAL.md`; approved by owner (`Proceed`). Vault UI decommissioned (`P37 = OFF`). | — |
| P02 | DONE | _TBD_ | Reproducible `verifyNoInternetPermission` Gradle check (configuration-cache clean), `scripts/{build_debug,test_all,lint}.sh`, `README_DEV.md`, `docs/LICENSES.md`, and ProGuard rules verified via `:app:verifyNoInternetPermission`, `:app:assembleDebug`, `:app:compileReleaseKotlin`, and all 13 test suites. | Release R8 `isMinifyEnabled` remains `false` until upload keystore/R8 release verification runs. |
| P03 | DONE | _TBD_ | Added `FarError.Conflict`, `RecoveryAction`/`isRetryable`, fixed `TimeoutCancellationException` in `farCatching`, added `SafeCalls.kt` (8 domain wrappers + `batch()` isolation), 200-breadcrumb logger + `CrashLoopTracker`, debug `StrictMode`/`LeakCanary` 2.14, hid raw error codes on `ErrorCard` + toasts, added `InlineErrorText` + `ErrorKindShowcase`, and hardened `MediaRepository`/`MediaScanner`/`OcrIndexer`/`BatchMediaOps`/`SettingsStore`/`VideoPositionStore`. | Verified via `:app:verifyNoInternetPermission`, `:app:compileReleaseKotlin`, `compile_applet`, and all 13 test suites; device/emulator screenshots & Android Lint remain unexecuted here. |
| P04 | DONE | _TBD_ | Non-destructive DB recovery (`DbRecoveryEngine`, `DbSnapshotManager`, `DbRecoveryScreen`), schema v4 (`MIGRATION_3_4`, `ALL_MIGRATIONS`, `MediaAssetEntity.availability`, `RecoveringOpenHelperFactory` with `onCorruption` + pre-open header/downgrade guards), versioned JSON `MetadataBackup` v2 (fallback key relink, orphan `MISSING` preservation), and `SettingsScreen` report/export entrypoints verified via `compileReleaseKotlin`, `verifyNoInternetPermission`, and all 13 unit/Robolectric test suites. | Live device/emulator screenshots & `lint_applet` unexecuted in container (Robolectric UI test verified summary/details card). |
| P05 | PENDING | — | Large-library test fixtures and performance guardrails. | Depends on P03/P04. |

## Phase 1 — Data & operations
| Prompt | Status | Commit | Notes | Open issues |
|---|---|---|---|---|
| P06 | PENDING | — | Canonical asset identity and Room data model. | |
| P07 | PENDING | — | Incremental media scanner and folder indexing controls. | |
| P08 | PENDING | — | Background indexing, OCR scheduling and Activity integration. | |
| P09 | PARTIAL | _TBD_ | Defect #4 fixed & hardened (`IncomingMediaResolver.canRead`, single-open `inspect`, zero-byte rejection, `sanitizeDisplayName`, sanitized toast in `AppNav`). | Remaining P09 items: 500-URI intent stress test & `IntentResults` permission edge-case tests. |
| P10 | PENDING | — | Atomic file operations and operation journal. | |
| P60 | PENDING | — | Media format support & decode honesty. | |

## Phase 2 — Design & shell
| Prompt | Status | Commit | Notes | Open issues |
|---|---|---|---|---|
| P11 | PENDING | — | | |
| P12 | PENDING | — | | |
| P53 | PENDING | — | | |
| P54 | PENDING | — | | |
| P55 | PENDING | — | | |
| P56 | PENDING | — | | |
| P13 | PENDING | — | | |
| P14 | PENDING | — | | |

## Phase 3 — Photos core
| Prompt | Status | Commit | Notes | Open issues |
|---|---|---|---|---|
| P15 | PENDING | — | | |
| P16 | PENDING | — | | |
| P17 | PENDING | — | | |
| P18 | PENDING | — | | |
| P19 | PENDING | — | | |
| P20 | PENDING | — | | |
| P21 | PENDING | — | | |

## Phase 4 — Intelligence
| Prompt | Status | Commit | Notes | Open issues |
|---|---|---|---|---|
| P22 | PENDING | — | | |
| P23 | PENDING | — | | |
| P24 | PENDING | — | | |
| P25 | PENDING | — | | |
| P26 | PENDING | — | | |

## Phase 5 — Editing & creations
| Prompt | Status | Commit | Notes | Open issues |
|---|---|---|---|---|
| P28 | PENDING | — | | |
| P29 | PENDING | — | | |
| P31 | PENDING | — | | |
| P27 | PENDING | — | | |
| P58 | PENDING | — | | |
| P30 | PENDING | — | Gated. | |

## Phase 6 — Files
| Prompt | Status | Commit | Notes | Open issues |
|---|---|---|---|---|
| P32 | PENDING | — | | |
| P33 | PENDING | — | | |
| P34 | PENDING | — | | |
| P35 | PENDING | — | | |
| P36 | PENDING | — | | |
| P59 | PENDING | — | | |

## Phase 7 — Camera
| Prompt | Status | Commit | Notes | Open issues |
|---|---|---|---|---|
| P39 | PENDING | — | | |
| P40 | PENDING | — | | |
| P41 | PENDING | — | | |
| P43 | PENDING | — | | |
| P42 | PENDING | — | | |

## Phase 8 — System, privacy & backup
| Prompt | Status | Commit | Notes | Open issues |
|---|---|---|---|---|
| P44 | PENDING | — | | |
| P45 | PENDING | — | | |
| P46 | PENDING | — | | |
| P37 | PENDING | — | Optional gate. Vault OFF by default unless `FAR_DECISIONS.md` says `approved: Vault`. | |
| P38 | PENDING | — | | |
| P57 | PENDING | — | | |

## Phase 9 — Ops, polish & release
| Prompt | Status | Commit | Notes | Open issues |
|---|---|---|---|---|
| P47 | PENDING | — | | |
| P48 | PENDING | — | | |
| P49 | PENDING | — | | |
| P50 | PENDING | — | | |
| P51 | PENDING | — | | |
| P52 | PENDING | — | | |

## Current session notes
- This turn built the first P00 context files (`FAR_RULES.md`, `FAR_PROGRESS.md`, `FAR_DECISIONS.md`) from the master pack.
- Prior session evidence still applies: manifest removes `INTERNET`/`ACCESS_NETWORK_STATE`; DB recovery path is backup/salvage/restore; defect #4 clearer rejection already applied in `AppErrors.kt`; diagnostics export prefix was made deterministic; project `test` task passed.
- **Product Plan Phases 1–7 Completed:**
  - **Phase 1 (Data Safety & App Lock):** Added schema `4.json` + migration continuity tests, whole-app `Biometric` / device-credential App Lock + `FLAG_SECURE`, WorkManager-backed `FileTransferWorker` with pause/resume/cancel/retry + `TransferJobStore`, Gallery favorite/media sync hooks, and stale Vault copy cleanup while keeping Room `vault_item`/`identity_doc` tables intact.
  - **Phase 2 (Gallery & Media):** Orientation/size/provenance search + interactive removable chips, persisted duplicate SHA-256 & blur score caching with size/modified invalidation, non-destructive Editor recipe reload/baseline/reset + `MediaScanner.notifyMediaChanged`, and bounded thumbnail decoding.
  - **Phase 3 (File Manager):** SAF grant health/re-grant/remove, two-pass conflict-aware `BulkRenamePlanner` + dry-run modal, self-move/copy guards, 256 KB bounded text preview with truncation safeguard, 4 KB paged hex viewer, PDF LRU cache + 2× zoom toggle, and ZIP 500-entry truncation banner.
  - **Phase 4 (Camera):** Capability-gated video quality pills (`Recorder.getVideoCapabilities`), mic mute toggle, safe camera-flip zoom/EV reset, adaptive Square viewfinder, accurate `lastCaptureIsVideo` video review routing, QR unencrypted `http://` warning, and multi-page Scan-to-PDF stack (reorder/edit/retake/remove/clear/export).
  - **Phase 5 (Connected Extras & SIM Service):** Typed `SimServiceGateway` + `UnavailableSimServiceGateway` (`Not Configured` / no guessed package IDs/actions), `ConnectionsScreen`, filterable unified `OperationsScreen`, Privacy Summary dashboard card, and SHA-256-verified SAF `MediaBackup`.
  - **Phase 6 (Glass Design & Accessibility):** Unified user + system reduced-motion evaluation, cached glass gradient brushes, crisp `1.5.dp` high-contrast borders, and 48 dp touch targets across `PhotosSubNavBar`, `GlassBottomBar`, and `GlassNavRail`.
  - **Phase 7 (Release Readiness):** 100% EN/UR string parity (617 keys), minSdk-30-safe bounded stream reader (`readAtMostBytes`), lowercase `fargallery` manifest scheme, `compile_applet`, `lint_applet` (0 errors), `:app:compileReleaseKotlin`, `:app:verifyNoInternetPermission`, and all 20 unit/Robolectric/Compose test suites (135 tests) passing.
  - **Documented Hardware/Environment Limits:** Live CameraX hardware capture/codecs, hardware Media3 playback, biometric hardware prompts, and physical USB/SD OTG SAF document providers require physical Android device testing outside the no-emulator cloud container.

