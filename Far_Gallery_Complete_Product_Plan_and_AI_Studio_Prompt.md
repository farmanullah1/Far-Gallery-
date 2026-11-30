# Far Gallery — Complete Product Plan & Google AI Studio Master Prompt

**Document purpose:** Product requirements, implementation roadmap, integration plan, design direction, acceptance criteria, and a ready-to-use coding prompt for the existing Far Gallery Android project.

**Product direction:** A polished, privacy-first Android media workspace with three first-class experiences—**Photos & Videos Gallery, File Manager, and Camera**—plus connected editing, search, cleanup, document tools, and an optional integration with **SIM Service (Vault-Secure-App)**.

**Source baseline:** The recommendations below use the supplied Far Gallery architecture reference (`agent.md`). It describes an existing Kotlin + Jetpack Compose Android application with MediaStore, SAF, Room, CameraX, Media3, ML Kit, WorkManager, offline search/OCR, and a custom glass design system. The implementation agent must inspect the actual repository before assuming that any listed component, dependency, route, or issue is still present.

---

# Part I — Product plan

## 1. Product vision

Far Gallery should feel like a complete, dependable Android media environment—not just a photo grid with several tools attached.

The application must provide:

1. **A proper Photos & Videos Gallery** for discovering, viewing, organizing, editing, and sharing local media.
2. **A proper File Manager** for browsing user-authorized device and external-storage locations, previewing files, and safely copying, moving, renaming, compressing, and deleting them.
3. **A proper Camera** for dependable photo, video, square, and document/QR scan capture, with controls that reflect actual device capabilities.
4. **Connected extra tools** such as search, OCR, albums, favorites, editor, video trimming, PDF creation, storage analysis, duplicates, backup, and a unified operation manager.
5. **A carefully scoped SIM Service (Vault-Secure-App) connection** that uses the real, documented integration contract of that companion app or SIM middleware. Do not invent its package name, SDK, actions, endpoints, permissions, or capabilities.

The user should be able to move naturally between these areas. A photo captured by Far Camera should appear in the Gallery; an item selected in the Gallery should be editable, shareable, or transferable through the File Manager; a file selected in Far Files should be previewable by the Gallery where supported; and a supported secure handoff should open the companion Vault-Secure-App without copying private data unnecessarily.

## 2. Product principles and non-negotiable constraints

- **Local-first and privacy-first:** retain the current strict-offline contract unless the product owner explicitly approves a change. Do not add internet permissions, network clients, Firebase, analytics, remote AI, or model downloaders as a side effect of this work.
- **No fabricated SIM integration:** first discover whether Vault-Secure-App is a separately installed Android app, an SDK/AAR, a bound service, a ContentProvider, an intent/deep-link contract, an OMAPI/SIM secure-element integration, or a remote API. Implement only the option supported by its actual documentation and installed app.
- **Keep Far Gallery's Vault UI disabled:** the supplied project decisions state that Private Vault UI is off. Connecting to an external Vault-Secure-App does not authorize rebuilding Far Gallery's own Private Vault. Keep Far Gallery's App Lock and Hidden Albums concept separate from encrypted Vault storage.
- **Do not overclaim Android storage access:** use MediaStore for shared media and SAF for user-granted folders and external storage. Do not promise unrestricted access to every app's private files, Android/data, or other protected locations.
- **Preserve identity:** do not change the current namespace (`com.example`) or application ID (`com.aistudio.fargallery.mnpxqv`) unless the owner explicitly authorizes it.
- **Preserve honest camera modes:** retain the four documented modes—Video, Photo, Square, and Scan. Do not show unsupported Portrait or Slow Motion modes or silently fall back to another mode.
- **Protect user data:** no destructive Room migrations, no `deleteDatabase()`, no `fallbackToDestructiveMigration()`, no silent overwrite of original photos/videos, and no permanent deletion without explicit confirmation.
- **Capability-driven UI:** show a feature only when the OS, device, file provider, camera, codec, or companion service supports it. Explain unavailable capabilities clearly.
- **Accessible glass UI:** the iOS-inspired glass treatment must not reduce legibility, accessibility, responsiveness, or performance. Provide solid fallbacks for Reduce Transparency, High Contrast, and Android versions that cannot provide blur.
- **Incremental implementation:** inspect, plan, implement, test, and report in small coherent phases. Do not rewrite the entire codebase in one uncontrolled operation.

## 3. Existing baseline from the supplied reference

The architecture reference describes these existing capabilities. Verify every item in source before modifying it:

### Gallery and library
- MediaStore-backed paginated photo/video timeline.
- Photos, videos, albums, favorites, tags, memories, and system collections.
- Grid density controls, date grouping, sort/filter options, and multi-selection.
- Full-screen viewer with zoom, EXIF/details, histogram, slideshow, OCR, and comparison.
- Non-destructive editor, edit recipes, collage and PDF creation.
- Offline natural-language search and on-device OCR.
- Duplicate, burst, and blur review tools.
- Trash and storage analysis.

### Camera
- CameraX-based capture with Photo, Video, Square, and Scan modes.
- Flash, torch, zoom, exposure, tap-to-focus, grid, level, timer, burst, front/back switching, and QR/barcode analysis.
- Camera2 capability inspection and scan-to-PDF flow.

### File Manager
- SAF folder grants and external folder browsing.
- File/folder creation, rename, copy, move, delete, favorites, pinned folders, sorting, grid/list modes, search, ZIP create/extract, and file properties.
- PDF, text/code, binary/hex, and ZIP previewers.
- Optional read-only DocumentsProvider exposure.

### Platform and architecture
- Kotlin, Jetpack Compose, Room, DataStore, Paging, MediaStore, SAF, CameraX, Media3, ML Kit, WorkManager, and Coil.
- Three primary destinations: Photos, Camera, and Files.
- Existing custom glass design system, responsive tablet behavior, English/Urdu localization, diagnostics, database recovery, and offline manifest verification.

### Known gaps explicitly recorded in the supplied reference
Treat these as **reported issues to verify**, not as proof that the current repository still has the same defects:
- Missing exported Room schema snapshot `4.json` despite migrations 3→4 and 4→5.
- Stale Private Vault copy/resources and orphaned Vault implementation pieces after Vault UI decommissioning.
- App Lock UI/gate not implemented despite being identified as a future decision.
- `FileTransferWorker` exists but is reportedly not connected to `FilesViewModel`; current transfers may be tied to `viewModelScope` and interrupted by process death.
- `AppNav.kt` is reportedly a large coordinator with string-based routes.
- Gallery favorite state is reportedly mapped with an empty favorite set in one Paging conversion path.
- SHA-256 cache column is reportedly not populated/used by duplicate detection.
- Eager loading of all library rows may hurt large-library performance.
- Release minification is reportedly disabled; scripts and README task descriptions drift.
- Urdu strings are reportedly incomplete.
- Live hardware camera/video, real SAF handoffs, and large real-device library paths are not fully verified in the container.

---

# 4. First-class product area: Photos & Videos Gallery

## 4.1 Gallery home and library timeline

Build the Gallery as a complete media library with clear separation between photos and videos while keeping a unified timeline available.

### Required capabilities
- Dedicated **Photos**, **Videos**, and **All Media** views or equivalent clear filters.
- Chronological timeline grouped by year/month/day, with sticky or context-aware date labels where practical.
- Fast, paginated loading using MediaStore and Paging; never load the complete media library into memory just to render a grid.
- Grid density and thumbnail sizing controls, with smooth pinch-to-adjust behavior where accessible.
- Sorting by capture date, added date, modified date, name, size, and duration where relevant.
- Filters for favorites, screenshots, camera media, file type, date, size, folder, and supported metadata.
- Pull-to-refresh or an equivalent refresh affordance, plus incremental refresh after capture/export/import.
- Permission-aware states for full access, selected-photo access, and no access. Never imply that an empty grid means the device has no media when permission is limited.
- Clear loading, empty, denied-permission, partially accessible, unsupported-format, and error states.
- Long-press and multi-select with select all, deselect, range/date-group selection where feasible, and contextual batch actions.
- Restore scroll position, active filter, sort order, and selected context when returning from Viewer or Editor.

### Photo and video organization
- Favorites and recently viewed.
- User-created virtual albums that reference MediaStore items without duplicating source files.
- Pinned albums and custom covers.
- Recently Added, Recently Edited, Screenshots, Camera, Videos, Large Videos, and other useful smart collections based on real metadata.
- Hidden/excluded folder rules with explicit explanation that hiding is not encryption.
- Memories such as On This Day and Recent Highlights, with a setting to disable them and rules to exclude folders.
- Album import/export metadata backup with safe relinking and conflict handling.

## 4.2 Full-screen media viewer

- Edge-to-edge image/video viewing with controls that appear on tap and auto-hide when appropriate.
- Photo paging with reliable zoom, pan, double-tap zoom, and a predictable dismiss gesture.
- Video playback through Media3 with scrubber, play/pause, seek, playback speed, audio track selection when supported, and remembered position.
- Picture-in-Picture only when the OS and activity configuration support it.
- Favorite, tag, album, share, edit, details, delete/trash, and compare actions.
- Details sheet for dimensions, file size, MIME type, duration, date taken, date modified, folder/path when available, and camera EXIF.
- Offline GPS display only when GPS metadata exists; never upload coordinates.
- Histogram and clipping indicators as optional analysis overlays.
- Robust unsupported/corrupt-media cards with the reason and an available fallback action; never leave blank tiles or blank viewers.
- Slideshow with pause, resume, interval, and screen behavior preferences.

## 4.3 Photo editing

- Keep edits non-destructive. Original media must remain untouched.
- Provide crop, aspect ratios, rotate, straighten, flip, brightness, contrast, saturation, warmth, vignette, and a manageable set of filter presets.
- Preview changes without repeatedly decoding full-resolution originals.
- Undo/redo and before/after comparison.
- Persist edit recipes and reload them when the same source is edited again.
- Provide Reset to Original and Reset Current Adjustment separately.
- Export as a new copy with resolution, quality, format, and metadata options that the encoder truly supports.
- Explain output destination and expected file size where it can be estimated.
- Handle OOM and insufficient storage with recoverable errors.

## 4.4 Video editing

- Trim start/end with an accurate timeline and preview frames.
- Show timecode and duration for the selected clip.
- Mute audio only when the user selects it.
- Export to a new file; do not overwrite the source.
- Offer only supported codec, resolution, and frame-rate controls based on actual device and Media3 Transformer capabilities.
- Display progress, cancellation, failure, and output location.
- Verify the output can be reopened before reporting success.
- Test actual device encoders/decoders; JVM tests alone are not enough.

## 4.5 Gallery search and on-device intelligence

- Search filenames, folder paths, tags, supported EXIF metadata, date ranges, media type, size, dimensions, duration, and OCR text.
- Expand the query parser only where the underlying metadata exists and can be indexed consistently.
- Suggested examples: `videos last week`, `screenshots 2025`, `larger than 100 MB`, `portrait this month`, `camera:pixel` (only if reliable EXIF fields are indexed), `#work`, and quoted exact phrases.
- Show parsed filters as editable chips so users can understand what the query means.
- Support saved searches, recent searches, and clearing search history.
- Run OCR on-device; expose progress, pause/disable settings, retry, and excluded-folder controls.
- Be honest about script/language support of the bundled recognition model.
- Keep OCR and duplicate analysis work cancellable and background-friendly.

---

# 5. First-class product area: Far Files (File Manager)

## 5.1 File Manager home

Build Far Files as a genuine file-management experience, not merely a SAF folder picker.

### Home locations
- Recent files.
- Starred files and folders.
- Internal shared storage locations that Android makes accessible through supported APIs or user-granted SAF access.
- User-added folders.
- Downloads/Documents/Pictures/Movies/Music categories where accessible through the applicable Android API and permission model.
- SD card and USB storage locations when the user grants access and the device/provider exposes them.
- Optional Far Gallery app-created export folders.

### Browse and navigation
- Clear folder hierarchy and breadcrumbs.
- Grid and list views.
- Separate folder/file sorting where useful.
- Sort by name, size, type, and modified date.
- Hidden-file toggle for dot-files where the document provider exposes them.
- Search in the current folder and optional recursive search, with cancellation and progress.
- Multi-select, select all, range selection where feasible, and contextual actions.
- Preserve current folder, scroll position, sorting, and view mode after preview/operation return.
- Handle revoked SAF grants, detached media, unavailable providers, and renamed/moved folders gracefully.

## 5.2 Real file operations

- Create folder.
- Rename file/folder.
- Copy and move one or many files.
- Cut/copy clipboard state with clear expiry/reset behavior.
- Paste into destination with free-space checks when the provider supports reliable capacity reporting.
- Delete with confirmation and provider-aware behavior.
- Share through Android's system Sharesheet using temporary URI grants.
- Star/unstar and pin/unpin folders.
- File properties: name, type, size, MIME type, modified time, location, and checksum where possible.
- Bulk rename with preview and collision detection.
- Batch ZIP creation and safe ZIP extraction.
- Conflict options: Replace, Keep Both/Rename, Skip, Apply to All, Cancel.
- Do not claim cross-provider atomic moves. Treat cross-volume moves as copy → verify → delete source only after successful verification and explicit expected semantics.

## 5.3 Persistent Transfer Manager

This is a release-critical capability for a proper file manager.

- Route suitable durable transfers through WorkManager rather than keeping all work in an Activity/ViewModel coroutine.
- Persist operation and per-item state in Room.
- Display queued, running, paused, completed, failed, cancelled, and interrupted states.
- Provide pause/resume/cancel/retry only where the worker and provider can safely support them.
- Recover after app process death and device restart according to WorkManager constraints.
- Handle removable SD/USB storage disconnects and SAF permission revocation.
- Track byte progress when available; otherwise show item-count progress and an honest indeterminate state.
- Validate copied files (at minimum size where available; optional checksum for integrity-sensitive operations).
- Never delete source data before verified copy completion in a cross-volume move.
- Surface partial success and failed items; do not report a multi-item operation as entirely successful when some items failed.
- Add notifications only as allowed by Android version/notification permission and foreground-work restrictions.
- Provide a unified Activity/Operations screen that also includes Gallery exports, batch rename/resize, OCR scans, duplicate scans, and other long-running operations.

## 5.4 Built-in previewers

- Images: use the Gallery viewer where a supported URI can be opened safely.
- Videos: use the video player where the URI and codec are supported.
- PDF: page navigation, zoom, page count, and text search only when reliable text extraction exists.
- Text/code: encoding-safe read-only preview by default; explicit edit mode with save/cancel and backup/atomicity safeguards.
- ZIP: archive contents, size information, safe extraction preview.
- Binary: read-only hex preview and detected file signature where possible.
- Audio: basic playback and metadata only if supported by the current dependencies and product scope.
- Unsupported types: show MIME/type details and Open With / Share actions rather than a broken preview.

## 5.5 Storage and cleanup

- Storage overview for accessible shared media and user-authorized folders.
- Show photos, videos, documents, archives, and other supported categories.
- Large-file browser with sort/filter and multi-select.
- Duplicate review with exact duplicate detection separated from visual similarity.
- Cleanup suggestions must be explainable and reversible where possible.
- Show projected reclaimable size and actual result after completion.
- Do not pretend Android grants access to other apps' private caches or protected directories.

---

# 6. First-class product area: Far Camera

## 6.1 Camera experience

- Full-screen, responsive viewfinder.
- Four supported modes only: **Photo, Video, Square, Scan** (mode ordering may follow current app UX, but names and behavior must be explicit).
- Large, dependable shutter/record button.
- Quick-access controls for front/back camera, flash/torch, zoom, timer, and mode selection.
- Advanced controls in a compact expandable panel.
- Camera capability inspection at runtime; never expose controls that the selected camera does not support.
- Clear permission states for camera and microphone. Request microphone only for video with audio when necessary.
- Orientation-aware capture, safe camera lifecycle handling, and graceful cleanup on background/permission loss.

## 6.2 Photo mode

- Still capture into MediaStore with a valid pending/commit flow.
- Front/back switching and lens switching only when supported.
- Tap-to-focus and AE/AF lock when supported.
- Pinch/tap zoom bounded to actual min/max zoom.
- Flash Auto/On/Off when available.
- Exposure compensation only within the camera's supported range.
- Grid and horizon level toggles.
- Timer and burst capture.
- Optional selfie mirror setting.
- Resolution/aspect choices only when supported by CameraX/Camera2 and the device.
- Optional RAW/DNG only when the hardware pipeline genuinely supports it and export behavior is implemented/tested.

## 6.3 Video mode

- Start/stop recording with obvious recording state and duration.
- Show supported quality/resolution/frame-rate options only.
- Manage audio permission and mute behavior correctly.
- Handle storage exhaustion, camera disconnect, app backgrounding, screen rotation, and interrupted recording.
- Commit recording output correctly and make it visible in Gallery promptly.
- Test actual hardware encoding and playback.

## 6.4 Scan mode

- Document capture with edge detection/crop/rotate where implemented reliably.
- Multi-page scan to PDF with page reorder, remove, retake, and preview.
- QR/barcode scan with type-aware result presentation.
- Do not automatically open untrusted URLs. Show the decoded destination and ask for confirmation.
- Handle Wi-Fi/contact/text payloads without leaking them to logs.

## 6.5 Camera-to-Gallery connection

- Captured photo/video appears in the Gallery without requiring manual refresh.
- Show a thumbnail/review affordance after capture.
- Provide Open, Edit, Share, Retake (photo), and View in Gallery actions as appropriate.
- Keep camera performance isolated from expensive background OCR/duplicate scans.
- Record capture metadata only when provided by the camera/OS.

---

# 7. Connected extra functions and shared workflows

## 7.1 One media model and consistent actions

- Reuse a stable media identity/URI abstraction where appropriate; distinguish MediaStore IDs, content URIs, and SAF document URIs rather than treating them as interchangeable.
- Share common operations through repositories/use cases: metadata lookup, thumbnail loading, trash/delete requests, favorites/tags where applicable, export, and error handling.
- Do not duplicate source media merely to make it appear in multiple app sections.
- Keep Gallery media and Far Files documents distinct when Android providers impose different rules, while presenting a coherent navigation experience.

## 7.2 Cross-feature actions

- Gallery → Viewer → Editor → Export → return to the same Gallery position.
- Camera → capture → review → Gallery → edit/share.
- Files → preview image/video/PDF → Open in the appropriate viewer → return to the same folder.
- Gallery → select media → send to Far Files export location or supported Vault-Secure-App action.
- Files → select documents → share or secure handoff where the companion integration supports it.
- All long-running actions → Unified Operations screen.
- All destructive operations → one consistent confirmation and result model.

## 7.3 App Lock and Hidden content

- Implement App Lock as a gate for Far Gallery screens using AndroidX BiometricPrompt/device credential where supported.
- Add configurable relock policy and lifecycle-safe lock state.
- Hidden folders/albums should be hidden from the normal timeline but not described as encrypted.
- Keep external Vault-Secure-App integration separate from local App Lock.
- Do not display legacy claims that Far Gallery itself currently offers an encrypted Private Vault.

## 7.4 Backup and recovery

- Keep metadata backup distinct from media backup.
- Metadata backup may include albums, tags, favorites, folder rules, saved searches, edit recipes, and relevant settings.
- Media backup should copy actual user-selected files to a user-authorized destination and verify completion.
- Provide preview, conflict handling, progress, retry, and restore report.
- Keep Room snapshots/recovery and diagnostics local; sanitize URIs, names, GPS, OCR text, and other sensitive payloads from logs.

---

# 8. SIM Service (Vault-Secure-App) integration plan

## 8.1 Important integration status

The supplied Far Gallery project reference does **not** describe SIM Service or Vault-Secure-App, and it provides no package name, SDK, AAR, API specification, intent action, service component, ContentProvider authority, URI scheme, permission, authentication contract, or sample code. Therefore the companion integration is currently **unspecified and unverified**.

The implementation agent must not guess these values or claim that SIM connectivity works without a real integration contract and device test.

First determine which of these applies:

1. **A separately installed Android app** named SIM Service / Vault-Secure-App, with a documented intent/deep-link or Android app-to-app contract.
2. **An Android SDK/AAR** supplied by the Vault-Secure-App owner.
3. **A bound service/AIDL interface** exported by the companion app with documented permissions and methods.
4. **A ContentProvider or document-provider contract** that exposes approved secure items through content URIs.
5. **A SIM/UICC/eSIM secure-element integration** using OMAPI or a vendor/carrier SDK and applet/access rules.
6. **A remote API/service.** This conflicts with Far Gallery's strict-offline guarantee unless the owner explicitly approves a product-policy change. Do not add networking by default.

## 8.2 Required discovery before coding

Inspect repository files and any supplied companion project/SDK documentation for:

- Exact app display name and Android package name.
- Minimum/target Android versions.
- Official SDK artifact and version, if any.
- Supported public intent actions, URI schemes, deep links, and extras.
- Bound service component names, AIDL interface, exported state, and permission requirements.
- ContentProvider authority, supported MIME types, and URI-grant behavior.
- Authentication and authorization sequence.
- How the companion app verifies the caller.
- Supported operations: open, import, export, encrypt, decrypt, sign, verify, authenticate, list secure items, or other explicitly documented capabilities.
- Whether operations are on-device and offline or require a network.
- Supported SIM vendors/devices, OMAPI availability, required applets, access rules, and OEM/carrier restrictions.
- Error codes, callback/result formats, cancellation, and lifecycle requirements.
- Official signing-certificate expectations, if the integration requires app identity verification.

If this material is missing, implement the adapter boundary and a disabled/unavailable state only. Ask for the real SDK/API contract in the project report; do not fabricate a working integration.

## 8.3 Recommended user experience

Add a section under **Settings → Connections → SIM Service (Vault-Secure-App)**:

- Connection status: Not configured, Companion app not installed, Unsupported device, Ready to connect, Connected, Authentication required, Temporarily unavailable, or Error.
- Connect / Reconnect / Disconnect buttons based on actual supported contract.
- Open Vault-Secure-App button only when a resolvable documented launcher/deep link is available.
- Display only safe metadata such as companion app version and supported capability labels, if those are explicitly available.
- Provide a short explanation of what data will be shared for each operation.
- Ask for confirmation before sending any photo, video, or document to another app.
- Provide a per-operation success/failure result and a way to return to Far Gallery.
- Keep a local connection status; do not log secrets or private media content.

## 8.4 Safe integration architecture

Create a boundary such as:

- `SimServiceGateway` — domain-facing interface for documented companion capabilities.
- `SimServiceCapability` — typed list of capabilities returned by the companion integration; never infer unsupported capabilities.
- `SimServiceConnectionState` — typed connection/authentication/availability state.
- `SimServiceRequest` / `SimServiceResult` — validated request/result models with versioning where appropriate.
- `SimServiceIntegrationRepository` — orchestration, capability discovery, request validation, and mapping to app-level `FarResult`/`FarError`.
- `UnavailableSimServiceGateway` — production-safe unavailable implementation when no real contract exists.
- `FakeSimServiceGateway` — deterministic test implementation.
- A concrete adapter (`IntentSimServiceGateway`, `BoundServiceSimServiceGateway`, `ProviderSimServiceGateway`, or SDK adapter) only after the matching documented contract is verified.

Keep companion-specific code outside Gallery, Files, and Camera ViewModels. Feature screens should depend on the domain interface, not raw Android IPC or vendor SDK classes.

## 8.5 Secure handoff rules

- Prefer Android's documented inter-app mechanisms and the companion app's official contract.
- For file handoff, share only the user-selected item(s), use `content://` URIs and temporary read grants where supported, specify correct MIME types, and do not expose whole storage trees.
- Validate returned URIs, MIME types, file sizes, result codes, and caller identity according to the companion's documented trust model.
- If a bound service is used, require an explicit component and documented signature-level or otherwise appropriately strong access control; never bind to an arbitrary implicit service intent.
- If a custom intent is used, use a documented action namespaced by the owning package, resolve it safely, validate the target package/signature where the vendor contract requires it, and handle the app-not-installed case.
- Do not put PINs, passwords, OTPs, SIM PIN/PUK, IMSI, ICCID, private keys, raw APDUs, or authentication tokens in logs, analytics, clipboard, plain-text preferences, or unprotected intent extras.
- Never extract secrets from the SIM or attempt to bypass carrier, OEM, Android, applet, or access-rule protections.
- Do not claim direct SIM access is universally available. OMAPI/secure-element access depends on device support, SIM/eSIM configuration, applet availability, and access rules.
- Never silently send media or metadata to a remote server. If the documented companion feature requires network access, stop and flag the strict-offline product conflict for explicit owner approval.

## 8.6 Suggested integration use cases (only if supported by the real contract)

- **Secure handoff:** from Gallery or Files, explicitly send selected items to the companion app.
- **Open secure item:** the companion app may return a temporary content URI or invoke a documented callback to display an authorized item in Far Gallery.
- **Authentication-assisted action:** request authentication through the companion's official mechanism before a protected action, without Far Gallery handling the companion's secrets.
- **Integrity/signature verification:** display a verification result only if the companion service actually provides a documented signature-verification capability.
- **SIM secure-element operation:** expose only the cryptographic operations documented by the SIM middleware and supported by the current device/SIM. Do not implement generic SIM-management controls without explicit support and authorization.

Do not build an internal fake Vault screen in Far Gallery. The companion Vault-Secure-App remains the authority for its own secure storage and credentials.

## 8.7 Integration acceptance tests

- Companion app absent → Far Gallery remains fully usable; show a clear Not Installed state.
- Companion app present but unsupported version → show version/support issue, no crash.
- Supported companion app → connection flow uses documented API only.
- Authentication cancelled/failed → no media transfer and no false success.
- User denies file-sharing consent → no data is shared.
- Invalid URI/result/MIME type → reject safely.
- Companion app process dies during operation → recover to an honest interrupted state.
- SIM/eSIM/OMAPI unavailable → explain unsupported/not available without blocking core app.
- Revoked authorization → reconnect or request authorization; do not retry endlessly.
- If an online dependency is identified → fail the offline-policy gate and request explicit approval before any network code/permission is added.

---

# 9. UI/UX design direction — Apple-inspired glass, adapted for Android

Use an **iOS-inspired Liquid Glass / frosted-glass aesthetic** as a design reference, not as a claim that the app is an iOS application or an exact copy of proprietary Apple UI. The final result must still feel native and usable on Android.

## 9.1 Visual language

- Media-first edge-to-edge canvases.
- Floating translucent navigation and toolbars.
- Subtle background blur, layered tint, fine translucent border, and restrained inner highlight.
- Neutral surfaces for content-heavy areas.
- Large editorial screen headings, concise labels, and clear metadata hierarchy.
- Consistent icon family and visual weights.
- Subtle spring transitions and haptics where supported.
- Avoid excessive glass cards, neon gradients, thick shadows, and blur behind every row.

## 9.2 Navigation model

Keep the three primary destinations:

- **Photos** — Library, Albums, Search, Collections, Viewer, Editor, Creation Studio, Storage/Cleanup.
- **Camera** — standalone and embedded camera experience, with the documented four modes.
- **Files** — file browser, locations, previewers, transfer queue, and storage tools.

Use a floating translucent bottom dock on compact widths and an adaptive navigation rail on wider layouts. Preserve the current tablet/desktop multi-pane File Manager layout where it works well.

## 9.3 Screen-specific design

### Gallery
- Large Photos heading; compact search/action controls.
- Clean photo/video grid with consistent aspect ratio and stable thumbnail placeholders.
- Date grouping and clear Photos/Videos filters.
- Floating selection toolbar with batch actions.
- Empty/permission/loading states designed as first-class screens.

### Albums
- Photographic album cover cards with name/count.
- Pinned and custom albums separated from smart collections.
- Memories carousel only when enabled and populated.
- Simple Create Album action.

### Viewer
- Full-screen media canvas; controls revealed on tap.
- Floating bottom action bar for favorite, edit, share, and more.
- Readable details sheet and clear video controls.

### Editor
- Maximum canvas area.
- Floating category dock and adjustment panel.
- Preset filmstrip, before/after hold, undo/redo, reset, and Save Copy.
- Clear unsaved-change warning.

### Camera
- Full-screen viewfinder.
- Solid, prominent shutter button; glass for secondary controls.
- Mode selector and capability-aware zoom/flash/exposure controls.
- No clutter over the viewfinder.

### File Manager
- Finder-inspired desktop/tablet two-pane layout.
- Clear breadcrumbs, location sidebar, file type icons, readable list/grid, and contextual actions.
- Persistent operation/transfer panel.
- File preview that visually belongs to the same design system.

### Settings and Connections
- Grouped rounded sections with consistent icons and short explanations.
- Dedicated Privacy and Connections sections.
- SIM Service (Vault-Secure-App) connection state shown accurately.
- Keep advanced diagnostics separate from common settings.

## 9.4 Accessibility, rendering, and performance

- Respect 48dp minimum touch targets and system font scaling.
- Full TalkBack descriptions and correct selected/disabled/progress semantics.
- High Contrast mode and Reduce Transparency fallback.
- API 30 fallback without relying on newer blur APIs.
- Do not place dense text over highly variable photo backgrounds.
- Limit RenderEffect blur layers and recompose only what changes.
- Respect system reduced-motion setting.
- Test low-memory devices, large media libraries, and 60/90/120 Hz displays where available.

---

# 10. Architecture and implementation rules

## 10.1 Suggested separation

Keep the existing package layout where it makes sense, but progressively isolate feature responsibilities:

- `feature/gallery` — timeline, albums entry, collection grids, gallery selection.
- `feature/viewer` — photo/video viewer and comparison.
- `feature/editor` — photo editing and recipes.
- `feature/video` — playback, trimming, export.
- `feature/camera` — camera UI and camera controller.
- `feature/files` — file browser, previews, operation queue UI.
- `feature/storage` — analyzer, cleanup, trash.
- `feature/search` or current search package — query parser and search UI.
- `feature/connections` — companion connection screen and integration state.
- `core/media` — MediaStore, thumbnail, metadata, scan, media operations.
- `core/storage` — SAF, document operations, transfer worker, ZIP safety.
- `core/database` — Room entities, DAOs, migrations, snapshots.
- `core/common` — result/error abstractions, permission helpers, logging sanitation.
- `core/integration/simservice` — the SIM Service boundary and concrete adapter.
- `ui` — shared theme, glass components, navigation chrome, feedback components.

Do not create packages only for cosmetic architecture. Keep actual dependencies one-directional: UI → ViewModel/use cases → repositories/interfaces → platform/data providers.

## 10.2 State, concurrency, and operations

- Use immutable UI state and unidirectional data flow.
- Keep IO, database, hashing, OCR, thumbnail, and media transformations off the main thread.
- Use WorkManager for suitable durable work; use immediate coroutines only for short screen-bound work.
- Make every operation cancellable when cancellation is safe.
- Model partial success and per-item failure.
- Avoid unstructured global coroutine scopes.
- Ensure `CancellationException` is not swallowed by generic error wrappers.
- Avoid keeping Activity, View, Camera, or Player instances beyond their lifecycle.

## 10.3 Database and persistence

- Inspect the live Room schema before making changes.
- Any schema change requires an explicit non-destructive migration, exported schema update, migration tests, and recovery compatibility review.
- Reconstruct missing historical schema snapshots from the correct historical schema/source; never fabricate a schema JSON from the current database.
- Add indexes only based on real query patterns and verify them.
- Cache derived values such as SHA-256/blur scores with invalidation rules tied to source size/modified time/version.
- Keep large result sets paginated or aggregated in SQL.

## 10.4 Permissions and Android platform behavior

- Inspect and retain scoped media permissions and selected-photo access behavior.
- Request only permissions tied to a user-visible feature and at the point of need.
- Use SAF for user-authorized directory trees and persist grants correctly.
- Handle runtime permission revocation and selected-item changes after app resume.
- Do not add broad package visibility or storage permissions without a documented requirement.
- Use Android system trash/delete confirmation flows where required.
- Review target-SDK behavior and foreground-work restrictions on actual API levels in scope.

## 10.5 Errors and diagnostics

- Use the existing typed `FarResult`/`FarError` approach if it is still present and sound.
- Translate technical failures into actionable user messages.
- Keep internal error codes out of normal user-facing copy.
- Sanitize logs: no file content, sensitive URI tokens, private names, GPS, OCR text, biometric material, SIM identifiers, PINs, PUKs, OTPs, or keys.
- Every failure state should explain what happened, whether the source was changed, and what the user can do next.

---

# 11. Prioritized implementation roadmap

## Phase 0 — Repository discovery and baseline (mandatory)

- Read `agent.md`, `FAR_RULES.md`, `FAR_DECISIONS.md`, `CAMPAIGN_AUTHORITY.md`, `FAR_PROGRESS.md`, current README files, Gradle version catalog, manifest, Room schema exports, and all relevant source files.
- Verify actual package/application ID, SDK levels, dependencies, routes, permission behavior, and tests.
- Search source for TODO/FIXME/HACK, stale Vault references, duplicate feature implementations, hardcoded strings, and unused classes/dependencies.
- Build and test the untouched baseline. Record exact command, result, and environment limitations.
- Produce a source-to-requirements matrix showing implemented, partial, missing, broken, or unverified states.
- Discover the actual Vault-Secure-App integration contract. If not supplied, mark it as blocked/unspecified and do not invent an integration.

**Exit criteria:** A verified baseline report, no speculative file edits, known build status, and a safe ordered work plan.

## Phase 1 — Critical correctness and data safety (P0)

- Repair/verify Room schema snapshot history and migration tests.
- Fix Gallery favorite synchronization if still present.
- Make Gallery→Viewer→Editor return state reliable.
- Ensure new Camera/Editor/Video export outputs appear in the Gallery without manual refresh.
- Wire durable file transfer to WorkManager if still missing.
- Recover interrupted operations and prevent unsafe source deletion on partial moves.
- Remove inaccurate Vault UI/copy references while preserving migration safety.
- Add actionable errors and partial-batch results.

**Exit criteria:** Existing data remains intact; migrations pass; file transfers recover safely; media workflows preserve state.

## Phase 2 — Proper Gallery and media experience (P1)

- Verify dedicated photo/video/all-media timeline flows.
- Refine media viewer and video player.
- Complete edit recipe reload/undo/reset/export.
- Improve search filters and parsed query chips.
- Improve album/memory/favorites behavior.
- Optimize thumbnail loading, paging, database aggregation, and cache limits.
- Cache duplicate hashes and blur scores with invalidation.

**Exit criteria:** Smooth, correct operation on representative 1k/10k/50k/100k libraries using real devices or representative instrumented fixtures.

## Phase 3 — Proper File Manager (P1)

- Make locations and folder navigation coherent.
- Complete reliable copy/move/rename/delete/bulk operations.
- Implement persistent transfer manager, conflict handling, resume/retry, verification, and operation history.
- Improve PDF/image/video/text/code/ZIP/hex previewers.
- Improve removable-storage and SAF grant recovery.
- Add safe bulk rename and archive workflows.

**Exit criteria:** Multi-file and large-file operations behave predictably through process death, provider failure, and storage disconnection tests.

## Phase 4 — Proper Camera (P1)

- Verify CameraX lifecycle, permissions, capture/recording, MediaStore output, and mode switching.
- Add only device-supported resolution/fps/lens controls.
- Refine focus/exposure/zoom/flash/timer/burst controls.
- Improve Scan mode and multi-page PDF workflow.
- Test actual hardware capture, codecs, orientation, and interruptions.

**Exit criteria:** Physical/emulated device test matrix passes for supported features; unavailable features are clearly hidden/disabled with explanations.

## Phase 5 — Connected extras and SIM Service (P2)

- Implement unified Operations screen.
- Finish privacy dashboard and App Lock, keeping it separate from Vault.
- Improve storage cleanup, backup, export, and OCR workflows.
- Implement SIM Service adapter only after the real contract is verified.
- Add integration tests against the actual companion app/SDK and failure cases.

**Exit criteria:** Companion integration is genuinely interoperable and secure, or explicitly shown as Not Configured/Unsupported without breaking Far Gallery.

## Phase 6 — Apple-inspired glass design system (P2/P3)

- Audit the existing glass modifier/components and identify performance/recomposition issues.
- Define a coherent set of tokens for blur, tint, border, elevation, shapes, typography, motion, and spacing.
- Redesign Gallery, Viewer, Editor, Camera, Files, Settings, and Connections consistently.
- Ensure solid/low-transparency fallback and tablet/RTL support.
- Add screenshot/UI tests for key screen states.

**Exit criteria:** Consistent premium experience without regressions in readability, accessibility, performance, or API 30 compatibility.

## Phase 7 — Release readiness (P0 release gate)

- Run unit, Robolectric, Compose UI, migration, and instrumented tests.
- Test camera/video/SAF/USB/SD/large-library workflows on real devices.
- Test English and Urdu/RTL.
- Validate app lock and companion integration security.
- Test R8/minified release only after full rules and runtime verification.
- Run lint, release compile, release package verification, and no-internet manifest guard.
- Update documentation and known limitations.

**Exit criteria:** No known release-blocking data-loss, security, crash, or critical workflow defects; build outputs and test report attached.

---

# 12. Acceptance criteria / definition of done

## Gallery
- [ ] User can browse accessible photos and videos with correct permission-aware behavior.
- [ ] Grid uses paging and does not eagerly load all media.
- [ ] Photo and video filters, sorting, albums, favorites, and selection work consistently.
- [ ] Viewer supports supported media and displays helpful errors for unsupported/corrupt items.
- [ ] Editor never modifies source originals.
- [ ] Saved edit recipes reload correctly.
- [ ] Camera and export outputs appear without manual refresh.
- [ ] Search filters are understandable, accurate, and cancellable.

## File Manager
- [ ] User can grant and revoke folders safely.
- [ ] User can browse, search, preview, create, rename, copy, move, delete, share, and archive supported files.
- [ ] Multi-file conflict handling includes Apply to All.
- [ ] Large transfers persist across process death where WorkManager/provider constraints allow.
- [ ] Cross-volume move never deletes source before successful destination verification.
- [ ] Partial success is reported per item.

## Camera
- [ ] Four declared camera modes are honest and functional.
- [ ] All settings reflect selected camera capabilities.
- [ ] Capture outputs are committed and visible in Gallery.
- [ ] Video recording handles lifecycle, permissions, and storage failures.
- [ ] Scan mode clearly distinguishes QR/barcode from document scanning.

## SIM Service
- [ ] Exact package/SDK/contract is documented and versioned, or integration is clearly marked not configured.
- [ ] No guessed action names, endpoints, service components, permissions, keys, or package IDs exist.
- [ ] User consent is required for every sensitive file handoff.
- [ ] No secrets or SIM identifiers are logged.
- [ ] Companion app absence or failure does not break core features.
- [ ] Any online requirement is blocked pending explicit approval to change the offline policy.

## UI/UX
- [ ] Screens share a consistent glass design language.
- [ ] Content remains readable on all backgrounds and themes.
- [ ] Reduce Transparency and High Contrast work.
- [ ] Touch targets, TalkBack labels, text scaling, RTL, and tablet layouts work.
- [ ] Motion is smooth and respects reduced-motion settings.
- [ ] Heavy blur does not cause scroll jank or excessive GPU/memory use.

## Engineering and release
- [ ] All Room schema changes have explicit migrations and tests.
- [ ] No destructive migration fallback or database deletion is introduced.
- [ ] No internet/network permissions are added without explicit owner approval.
- [ ] Existing app identity and campaign guardrails are preserved.
- [ ] Release build and tests complete with documented environment limits.

---

# Part II — Google AI Studio master prompt

Copy the prompt below into Google AI Studio with the Far Gallery project/codebase available. It is deliberately strict: it requires repository inspection, staged changes, truthful reporting, and a real SIM Service contract before integration code is enabled.

---

## MASTER PROMPT — Upgrade Far Gallery into a complete Gallery, File Manager, Camera, and connected media workspace

You are a senior Android product architect, Kotlin engineer, Jetpack Compose specialist, media pipeline engineer, Android storage/SAF expert, CameraX/Media3 engineer, application security engineer, and product UI/UX designer.

You are working on the existing **Far Gallery** Android codebase. Your task is to evolve it into a polished, production-minded Android application with three first-class products:

1. **Far Gallery — Photos & Videos Gallery**
2. **Far Files — Full File Manager**
3. **Far Camera — Proper Camera and Scan Experience**

Add connected productivity tools and a carefully verified integration with **SIM Service (Vault-Secure-App)** where a real supported interface exists.

The visual direction is a premium **iOS-inspired glass / Liquid Glass aesthetic adapted to Android**, with floating translucent navigation and controls, restrained blur, subtle borders/highlights, refined typography, smooth motion, and excellent accessibility.

### A. Mandatory first step: inspect before editing

Do not immediately rewrite files or generate replacement architecture from assumptions.

1. Inspect the complete repository and read the project authority and engineering documents, including `agent.md`, `FAR_RULES.md`, `FAR_DECISIONS.md`, `CAMPAIGN_AUTHORITY.md`, `FAR_PROGRESS.md`, README files, Gradle files, manifest, source tree, Room schemas, tests, and scripts.
2. Verify the actual implementation of every feature described in the documentation. The documentation may be stale.
3. Identify the real module/package structure, app ID, SDK levels, dependencies, navigation routes, permissions, database version, migrations, design tokens, and test commands.
4. Search for TODO/FIXME/HACK, stale Vault text, hardcoded strings, duplicate logic, unused dependencies, broken flows, and incomplete integrations.
5. Build and run the current available tests before changing code. Record exact results and any unavailable emulator/device tasks.
6. Produce a concise audit table: Feature / Current state / Evidence (file and symbol) / Problem / Proposed fix / Risk / Test.
7. Create a phased implementation plan ordered by data safety and release risk.
8. Do not ask the user to repeat information already present in this project. If an essential external integration contract is not in the repository, record it as a blocker and implement only a safe adapter boundary and unavailable/mock state.

### B. Non-negotiable project rules

- Preserve `namespace = com.example` and `applicationId = com.aistudio.fargallery.mnpxqv` unless the owner explicitly approves a change.
- Preserve the strict-offline design. Do not add `INTERNET`, `ACCESS_NETWORK_STATE`, HTTP clients, Firebase, analytics, telemetry, remote AI, online model downloads, or other network code unless the owner explicitly approves a change to the product's offline policy.
- Never call `deleteDatabase()` and never use `fallbackToDestructiveMigration()`.
- Every Room schema change requires explicit non-destructive migrations, exported schema snapshots, migration tests, and review of the database recovery path.
- Do not reintroduce Far Gallery's disabled Private Vault UI. The external Vault-Secure-App connection is a separate companion integration. Far Gallery App Lock and Hidden Albums are not an encrypted vault.
- Do not claim hidden folders are encrypted.
- Use MediaStore for shared media and SAF for user-authorized directories. Do not claim unrestricted access to Android/data, other apps' private files, or arbitrary external paths.
- Keep the four documented camera modes: Photo, Video, Square, and Scan. Do not invent Portrait/Slow Motion modes or display controls that silently fall back.
- Do not overwrite original media for editing/trimming. Export new files unless a documented safe OS/provider operation requires a different explicit flow.
- Do not silently delete source files, send user media to another app, or share whole folders.
- Preserve Urdu RTL, accessibility, reduced-motion, reduced-transparency, high-contrast, and API 30 fallback behavior.
- Follow existing Kotlin style and reuse current dependencies/components unless inspection proves they are unsuitable. Do not upgrade all dependencies as a side project.

### C. Product 1 — Build a proper Photos & Videos Gallery

The Gallery must feel like a complete photo/video library, not a simple grid.

Implement or harden:

- A unified chronological timeline and clear Photos, Videos, and All Media views/filters.
- MediaStore + Paging-based loading; do not eagerly materialize the whole library for the gallery.
- Date grouping by year/month/day, efficient thumbnail loading, stable keys, and loading/error placeholders.
- Sort by capture date, added date, modified date, name, size, and video duration as appropriate.
- Filters for media type, favorites, screenshots, camera folder, date, size, and supported metadata.
- Albums, pinned albums, custom covers, favorites, tags, recently viewed, recent media, smart collections, and user-controlled Memories.
- Multi-select and batch actions with a clear floating selection toolbar.
- Permission-aware onboarding and empty states for full, selected, partial, and denied media access.
- Full-screen photo viewer with zoom/pan, double-tap, slideshow, details, EXIF, histogram, tags, OCR, favorite, share, edit, compare, and trash.
- Media3 video player with seek, playback speed, audio track selection when supported, playback-position restoration, and Picture-in-Picture where configured/supported.
- Non-destructive photo editing with crop, rotate, straighten, flip, adjustment sliders, presets, undo/redo, before/after, recipe persistence/reload, reset to original, and export copy.
- Video trimming to a new output with preview timeline, start/end time, optional mute, progress, cancel, and output verification.
- Offline natural-language search over indexed filenames, paths, tags, supported EXIF fields, date/size/type/dimensions/duration, and OCR text.
- OCR progress, pause/disable, retries, folder exclusions, and honest model/language limitations.
- Duplicate, burst, and blur review with safe suggestions. Never auto-delete based on similarity or blur.
- Collage and PDF creation with image ordering, page-size controls, and output preview.
- Storage analysis and trash/restore actions using correct Android system APIs.

Ensure Gallery actions connect naturally to Viewer, Editor, Camera output, Files, sharing, and the unified Operations screen. Preserve gallery scroll/filter state when returning from secondary screens.

### D. Product 2 — Build a proper Far Files File Manager

Far Files must be a genuine file manager within Android's scoped-storage model.

Implement or harden:

- A home/locations screen with Recent, Starred, user-added folders, supported shared storage categories, and authorized SD/USB folders.
- Breadcrumb navigation, folder hierarchy, grid/list layouts, sorting, hidden dot-file toggle where supported, and recursive search with progress/cancel.
- Multi-select, select all, copy/cut/paste, create folder, rename, copy, move, delete, share, star, pin, properties, bulk rename, ZIP creation, and safe ZIP extraction.
- Previewers for images, videos, PDF, text/code, ZIP, and read-only hex/binary where supported. Reuse the Gallery viewer for media when possible.
- Conflict-resolution sheet with Replace, Keep Both/Rename, Skip, Apply to All, and Cancel; show source/destination metadata before destructive replacement.
- SAF grant persistence and revalidation, revoked-grant recovery, removable storage disconnect handling, and provider capability detection.
- A persistent transfer queue backed by WorkManager and Room for suitable long-running work. Support queued/running/paused/completed/failed/cancelled/interrupted, progress, retry/resume when safe, and process-death recovery.
- Use a copy→verify→delete sequence for cross-volume moves. Never delete the source after a partial/failed copy.
- Verify outputs and report per-item partial success.
- A unified Operations screen that also tracks Gallery batch resize/rename/export, PDF creation, scans, and indexing jobs.

Do not claim access to protected system directories or other apps' private data. Use only user-granted SAF roots and supported Android APIs.

### E. Product 3 — Build a proper Far Camera

Use CameraX and Camera2 capabilities already present where suitable.

Implement or harden:

- A full-screen responsive camera preview with four modes only: Photo, Video, Square, Scan.
- A strong shutter/record button; refined floating glass controls for secondary settings.
- Front/back switching and additional lens switching only when supported.
- Tap-to-focus, exposure compensation, zoom, flash/torch, timer, burst, grid, horizon level, and selfie mirror only where supported.
- Resolution, quality, and frame-rate options based on actual camera capabilities.
- Optional RAW/DNG only if the complete capture/save/preview path is supported and tested.
- Video recording with correct microphone permission flow, recording duration, storage handling, lifecycle stop/recovery, and MediaStore commit.
- Scan mode for QR/barcodes and document capture; decode results safely and never auto-open untrusted URLs.
- Multi-page scan-to-PDF with review, reorder, remove, retake, crop, rotate, and export.
- A capture review/thumbnail flow with Open, Edit, Share, Retake (photo), and View in Gallery as applicable.
- Immediate Gallery refresh after successful capture/export without manual pull-to-refresh.

Do not display unsupported controls. Test with real camera hardware/emulators and actual hardware encoders/decoders; report what cannot be verified.

### F. Product integration — SIM Service (Vault-Secure-App)

This integration is important, but the current Far Gallery documentation contains no SIM Service/Vault-Secure-App contract. You must discover the actual companion project/documentation/SDK first.

Determine whether it is:
- a separately installed Android app with documented intents/deep links;
- an Android SDK/AAR;
- an explicitly exported bound service/AIDL interface;
- a ContentProvider/document-provider contract;
- a SIM/UICC/eSIM secure-element integration using OMAPI/vendor middleware; or
- a remote API.

Search available project files, local docs, SDK files, manifest metadata, and supplied integration examples for its exact package name, SDK/version, component names, URI authority/scheme, intent actions/extras, permissions, supported operations, authentication, callbacks/results, signing-certificate expectations, device/SIM requirements, and network dependency.

**Do not invent any missing value.** Do not guess package name, service class, action string, URI, API endpoint, permission, authentication method, or key.

Create a `SimServiceGateway` domain interface and typed connection/capability/result models. If the contract is unavailable, include an `UnavailableSimServiceGateway` plus a fake for tests, and show a Settings → Connections screen that accurately says Not Configured / Companion App Not Installed / Unsupported / Ready / Connected as the available facts support. Keep all core Far Gallery features working without the companion.

Once the real contract is verified, implement only supported operations. Potential UX—only if supported—includes:
- Explicitly send user-selected photos/videos/documents to Vault-Secure-App.
- Open a secure item through a returned, authorized content URI or documented activity result.
- Request an authentication-assisted operation through the companion's official API.
- Show a cryptographic integrity/signature result only if the service actually provides it.

Security requirements:
- Require explicit per-operation user consent before media handoff.
- Share only selected items, using content URIs and temporary grants where possible; never expose whole folders.
- Validate returned URI/MIME/result and the companion identity according to its official contract.
- Use explicit service binding and strong documented access control for bound services.
- Do not log/store SIM PIN/PUK, OTP, IMSI, ICCID, private keys, APDUs, tokens, passwords, or media content.
- Do not bypass Android, carrier, OEM, applet, SIM, or access-rule restrictions.
- Do not assume OMAPI/SIM access is universally available; device, SIM/eSIM, applet, and access rules vary.
- If the companion requires internet, stop before adding network code and report that it conflicts with the strict-offline policy. Ask for/await explicit product-owner authorization in the project workflow; do not silently weaken offline guarantees.
- Do not rebuild Far Gallery's own Private Vault as part of this integration.

### G. Shared extra features

- App Lock with BiometricPrompt/device credentials and configurable lock timeout, separate from Vault.
- Hidden Albums/folder rules with honest non-encryption messaging.
- Privacy Dashboard for local OCR/search/indexing, metadata stripping, and permissions.
- Unified Operations/Transfer Manager.
- Metadata backup/restore separate from actual media backup.
- User-directed media backup to SAF destinations with copy verification.
- Improved duplicate hash caching, blur score caching, and large-library SQL aggregates.
- Smart search and useful collections based only on available metadata.
- Consistent batch operations, trash, error feedback, and progress dialogs.

### H. Design system — premium Android glass UI

Create a coherent iOS-inspired glass language while keeping Android usability and accessibility.

- Edge-to-edge media surfaces.
- Floating translucent bottom navigation for compact layouts; adaptive navigation rail for larger screens.
- Three primary destinations: Photos, Camera, Files.
- Photos sub-navigation: Library, Albums, Search.
- Use blur/tint/fine border/highlight sparingly on floating bars, chips, menus, and sheets.
- Use readable opaque surfaces for dense text, settings, and file lists.
- Refine spacing, typography, icon consistency, shape system, elevation, and semantic colors.
- Gallery: large heading, clean timeline grid, compact filters, floating selection actions.
- Albums: photographic cover cards, pinned and smart collection sections.
- Viewer: minimal controls revealed on tap, floating action bar, polished metadata sheet.
- Editor: spacious canvas, bottom tool dock, adjustment panel, preset filmstrip, before/after.
- Camera: uncluttered full-screen preview, solid shutter button, glass secondary controls.
- Files: Finder-inspired sidebar/two-pane tablet layout, clear breadcrumbs, contextual toolbar, persistent operation surface.
- Settings: grouped sections and dedicated Privacy/Connections pages.
- Smooth but restrained spring animations, subtle haptics, system reduced-motion support.
- Maintain minimum 48dp touch targets, TalkBack semantics, text scaling, High Contrast, Reduce Transparency, full Urdu RTL, and API 30 non-blur fallback.
- Limit expensive blur layers and test scroll/thumbnail performance on low-end devices.
- Do not use proprietary Apple logos/assets or claim this is official Apple UI.

### I. Architecture and code quality

- Preserve the existing architecture where sound; refactor incrementally.
- Separate screens/navigation from business logic and I/O.
- Split the large central navigation coordinator into focused feature graphs if confirmed necessary.
- Prefer type-safe navigation where compatible with the actual navigation dependency and migration cost.
- Use repositories/use cases, immutable UI state, StateFlow, structured concurrency, and typed errors.
- Keep Room/MediaStore/SAF/CameraX/Media3 and companion SDK details behind appropriate boundaries.
- Run hashing, OCR, file operations, image transformations, and heavy queries off main thread.
- Use Paging/SQL aggregate queries for large libraries.
- Add caching with explicit invalidation.
- Keep logs sanitized.
- Add R8/minification only after release-specific runtime verification and keep rules are tested.
- Complete English/Urdu string parity and remove hardcoded UI copy.

### J. Testing strategy

Add/update tests for:
- Room migrations across every historical version and recovery.
- Favorites, albums, tags, saved searches, edit recipes, and metadata backup/restore.
- Permission states including selected media access and permission revocation.
- Gallery Paging, filters, sort, scroll restoration, and large fixture libraries.
- Editor non-destructive behavior and video trim output validation.
- File copy/move conflicts, cross-volume move safety, SAF grant revocation, removable-storage disconnect, transfer process death, retry/resume, and partial success.
- Camera mode/capability mapping, capture/recording lifecycle, permissions, and output visibility.
- SIM companion absent, unsupported, connected, denied, cancelled, malformed result/URI, lost authorization, unavailable secure element, and online-dependency gate.
- Accessibility, RTL, high contrast, reduced transparency, reduced motion, tablets, and different screen sizes.
- Strict-offline manifest verification.

Run all available Gradle test/lint/build scripts. Use real devices/emulators for CameraX, Media3 codecs, SAF handoffs, and SIM/OMAPI integration. Explicitly report test paths not executed due to missing hardware.

### K. Required workflow for every implementation phase

For each phase:

1. State the phase goal and exact source files to inspect.
2. Identify confirmed current behavior and evidence.
3. List the proposed changes and risks.
4. Make the smallest coherent code changes.
5. Add/update tests in the same phase.
6. Run relevant Gradle tasks.
7. Review the diff for accidental permission changes, data loss, stale strings, dead code, and architecture regressions.
8. Report files changed, behavior implemented, tests run, build output, known limitations, and next phase.

Do not claim a feature is implemented merely because a screen, button, placeholder, or mock exists. A feature is complete only when its full data/platform workflow works and is tested to the extent possible.

### L. Required final deliverables

Produce:

1. **Verified audit report** — current state, issues, evidence, severity, and fixes.
2. **Implementation plan** — phases, dependencies, risks, and acceptance criteria.
3. **Code changes** — in small, reviewable commits/patches or coherent edits.
4. **Tests** — new/updated automated tests and real-device test checklist.
5. **SIM Service integration report** — exact real contract discovered, implemented actions, security model, test results, and remaining blockers. If unavailable, clearly mark Not Configured and list the exact docs/SDK/package information required.
6. **UI/UX summary** — screens/components/tokens updated and accessibility/performance fallbacks.
7. **Release report** — build/lint/test commands, results, APK/AAB status, offline manifest check, and known limitations.

Begin with Phase 0 repository discovery. Do not start a broad redesign or rewrite until the audit and baseline are complete.

---

# Part III — Integration documentation checklist for the companion app owner

To complete the SIM Service (Vault-Secure-App) connection, obtain these exact items from its developer or project:

- [ ] Android package name and app/version compatibility.
- [ ] Source repository or official SDK/AAR and version.
- [ ] Integration guide and sample Kotlin code.
- [ ] Supported intent actions, URI schemes, and extras—or service/AIDL contract.
- [ ] ContentProvider authority and allowed MIME types, if applicable.
- [ ] Required permissions and whether they are signature-level.
- [ ] Authentication and caller-verification requirements.
- [ ] Signing-certificate verification requirements.
- [ ] Supported actions and their request/result schemas.
- [ ] Whether each action is on-device/offline or network-dependent.
- [ ] Supported SIM/eSIM providers, OMAPI support, applet/access rules, and tested devices if secure-element access is involved.
- [ ] Error codes, cancellation, timeout, and lifecycle behavior.
- [ ] Test app/device or test credentials that do not expose production secrets.

Until these are supplied, Far Gallery can safely build the integration settings screen and adapter interface, but it cannot honestly claim a working Vault-Secure-App/SIM connection.

---

# Part IV — Technical reference links

Use official Android documentation and the actual companion-app contract as primary references. Check the current documentation before implementation because Android versions and platform restrictions evolve.

- [Android intents and intent filters](https://developer.android.com/guide/components/intents-filters)
- [Common Android intents](https://developer.android.com/guide/components/intents-common)
- [Android Content Providers](https://developer.android.com/guide/topics/providers/content-provider-creating)
- [Android runtime permissions](https://developer.android.com/training/permissions/requesting)
- [Android Open Mobile API (OMAPI) — AOSP security documentation](https://source.android.com/docs/security/features/open-mobile-api)

**Technical interpretation:** Android intents and content providers are documented inter-app communication mechanisms; OMAPI is a secure-element interface, but its presence does not prove that a particular SIM, applet, carrier, device, or companion app is accessible. Verify device support and the vendor's access contract before using it.

---

**End of document.**
