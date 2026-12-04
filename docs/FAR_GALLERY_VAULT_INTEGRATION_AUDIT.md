# FAR Gallery <-> Vault-Secure-App Integration Audit (Far-Gallery side)

**Repository:** `D:\Ai Studio\Far-Gallery-`
**Package ID:** `com.aistudio.fargallery.mnpxqv`
**Namespace:** `com.example`
**Room DB:** v6 (`far.db`), `exportSchema = true`
**Min SDK:** 30 | **Target SDK:** 36

---

## 1. Current State — What Exists (Verified from Source)

### 1.1 Package & Manifest (`AndroidManifest.xml`)
- Package: `com.aistudio.fargallery.mnpxqv`
- Strict offline: `<uses-permission android:name="android.permission.INTERNET" tools:node="remove" />` and `ACCESS_NETWORK_STATE` removed
- `verifyNoInternetPermission` Gradle task enforces no INTERNET at build time
- `ACTION_SEND` / `ACTION_SEND_MULTIPLE` intent filters (Far-Gallery is a share *receiver*, not sender yet)
- `<queries>` for gallery/camera/picker intents — **no `<queries>` for Vault package** (`com.aistudio.simvault.pzxyvw`)
- `FileProvider` authority `${applicationId}.fileprovider`
- `FarDocumentsProvider` authority `${applicationId}.documents` (read-only)

### 1.2 SimServiceGateway (`core/integration/simservice/SimServiceGateway.kt`)
- `SimServiceConnectionState` enum: NotConfigured, CompanionNotInstalled, Unsupported, Ready, Connected, AuthRequired, Unavailable, Error
- `SimServiceGateway` interface: `inspectStatus(): SimServiceStatusSnapshot`, `requestProtectedHandoff(request): SimServiceResult`
- `UnavailableSimServiceGateway` — always returns `NotConfigured` with `REASON_CONTRACT_UNSPECIFIED`
- No companion package probing, no protocol version metadata check

### 1.3 Connections Screen (`feature/connections/ConnectionsScreen.kt`)
- Displays SIM Service status badge, protocol version, security info
- Refresh button re-runs `gateway.inspectStatus()`
- Takes `SimServiceGateway` parameter (defaults to `UnavailableSimServiceGateway`)
- Strings: `connections_sim_service_title` = "SIM Service (Vault-Secure-App)", status strings for all states

### 1.4 IntentRouter (`app/IntentRouter.kt`)
- `IncomingRoute` sealed interface classifies incoming intents
- `ACTION_SEND` / `ACTION_SEND_MULTIPLE` -> `ViewOrReceive(intent, shared = true)`
- `IntentResults` — result helpers for pick/capture/cancel
- `DefaultApps` — default role probing (Gallery, Videos, Camera, Picker, Folders)

### 1.5 Room Database (`core/database/Db.kt`)
- v6, `exportSchema = true`, schemas under `app/schemas/com.example.core.database.FarDatabase/`
- `OperationRecord` / `OperationItemEntity` — operation journal for crash-safe jobs
- `MediaAssetEntity` — `mediaStoreId` PK, `contentUri`, `sha256`, `availability`
- `VaultItemEntity` — dormant in-app vault (OFF per FAR_DECISIONS.md)
- `ErrorLogEntity` — privacy-sanitized error log
- `RecoveringOpenHelperFactory` — non-destructive corruption recovery (no `deleteDatabase`)

### 1.6 Media Repository (`core/media/MediaRepository.kt`)
- `GalleryViewModel` with `SelectionStore` (Room-backed `selection_session`)
- `trashRequest(uris)` — `MediaStore.createTrashRequest()` -> `IntentSender`
- `deleteRequest(uris)` — `MediaStore.createDeleteRequest()` -> `IntentSender`
- `saveIncomingCopy()` — copies shared-in media to `Pictures/Far Gallery` / `Movies/Far Gallery`
- `MediaRow`: `id` (MediaStore _ID), `uri`, `name`, `mime`, `sizeBytes`, `takenMs`, `durationMs`, etc.

### 1.7 Gallery UI (`feature/gallery/GalleryScreen.kt`)
- `GalleryItem.Media`: `id`, `uri`, `description`, `isVideo`, `isFavorite`, `takenMs`
- Multi-selection via `selection: Set<Long>`
- Top bar: clear selection, theme, settings, access chip
- No bottom selection action toolbar visible in screen (likely in parent `AppNav`)
- No "Hide in Vault" action anywhere

### 1.8 Viewer UI (`feature/viewer/ViewerScreen.kt`)
- `ViewerItem`: `id`, `uri`, `title`, `isFavorite`, `isVideo`
- Bottom bar actions: Share, Edit, Compare (photos), Add to Album, Details, Delete
- No "Hide in Vault" action

### 1.9 FarDocumentsProvider (`core/storage/FarDocumentsProvider.kt`)
- Read-only DocumentsProvider
- `openDocument()` throws `SecurityException` if mode != "r"
- No delete support (by design — read-only exposure of user-exposed SAF roots)

---

## 2. Existing Infrastructure Reusable for Integration

| API | File | Reuse Purpose |
|-----|------|---------------|
| `SimServiceGateway` interface | `core/integration/simservice/SimServiceGateway.kt` | Connection discovery + status reporting |
| `ConnectionsScreen` | `feature/connections/ConnectionsScreen.kt` | Connection status UI (reuse, add open-companion/last-transfer) |
| `OperationRecord` / `OperationItemEntity` | `core/database/Db.kt` | Transfer state journaling |
| `MediaRepository.deleteRequest()` | `core/media/MediaRepository.kt` | MediaStore delete consent flow |
| `MediaRepository.trashRequest()` | `core/media/MediaRepository.kt` | MediaStore trash consent flow |
| `GalleryViewModel.selectionStore` | `core/media/MediaRepository.kt` | Multi-selection source for Hide targets |
| `FarDocumentsProvider` | `core/storage/FarDocumentsProvider.kt` | Read-only SAF exposure (not for deletion) |

---

## 3. Schema Changes Needed

**Current version: 6.** Need migration 6→7.

**New tables/columns for transfer tracking:**
- Transfer record table (transferId, sourceItemIds, state, vaultAckReceived, sourceDeleteResult, protocolVersion, timestamp, summary)
- Or extend `OperationRecord`/`OperationItemEntity` to include vault-transfer-specific fields (vaultAck, transferId, sourceUri, resultCode)

**No new tables if reusing OperationRecord/OperationItemEntity:**
- Add columns to `OperationItemEntity`: `vaultTransferId`, `vaultStatus`, `sourceDeleteResult`, `contentSha256`
- Forward-only migration, schema export update, migration test

---

## 4. Risks

1. **No `<queries>` for Vault package** — Package visibility may block `setPackage()` intent resolution on API 30+. Need `<queries>` entry for `com.aistudio.simvault.pzxyvw`.

2. **No sender-side share implementation** — Far-Gallery currently only receives shares; must build sender-side `ACTION_SEND`/`ACTION_SEND_MULTIPLE` with `ClipData` + `FLAG_GRANT_READ_URI_PERMISSION`.

3. **No transfer state tracking** — No existing entity tracks per-item vault import status. Need minimal extension.

4. **Source deletion** — `MediaStore.createDeleteRequest()` requires user confirmation via system dialog. Must handle approved/denied/cancelled results. SAF deletion depends on existing grants.

5. **Schema version** — Plan references v6 but actual is v6 ✓. Migration 6→7 needed for transfer tracking.

6. **No protocol constants** — `com.aistudio.fargallery.extra.*` keys not defined anywhere.

---

## 5. Implementation Sequence (Far-Gallery side)

1. Update `FAR_DECISIONS.md` — approve external companion integration, retain Vault UI = OFF
2. Add protocol contract constants (`com.aistudio.fargallery.extra.*`) matching Vault exactly
3. Add `<queries>` for `com.aistudio.simvault.pzxyvw` in `AndroidManifest.xml`
4. Implement real `SimServiceGateway` (replace `UnavailableSimServiceGateway`) — probe package + protocol metadata
5. Add migration 6→7 for transfer tracking (extend OperationRecord/OperationItemEntity or new table)
6. Add "Hide in Vault" to GalleryScreen multi-selection + ViewerScreen overflow
7. Add confirmation sheet (encryption, verify, delete approval)
8. Build sender intent (`ACTION_SEND`/`ACTION_SEND_MULTIPLE`, ClipData, read grants, protocol extras)
9. Activity Result API to receive Vault per-item result envelope
10. Source deletion only after VERIFIED/DUPLICATE_REUSED acknowledgement
11. Library reconciliation (remove from Paging, Room, caches, search, albums, memories)
12. Transfer status UI + retry paths
13. Tests

---
