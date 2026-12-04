# FAR Gallery — Owner Decision Log

This file is the record of owner decisions and approvals. The agent does not invent approvals.

## How to use
- Every approval is written here as plain text, for example:
  - `approved: Vault`
  - `approved: schema v12 migration`
  - `approved: Phosphor icons`
  - `approved: stable Room upgrade to 2.x`
  - `approved: Local network flavour`
- If it is not in this file, the agent does not proceed through the relevant approval gate.

## Owner conflicts to resolve early (pack §A7)

### Vault
- Note from 2026-11-04: "remove the private vault and its screen entirely".
- P37 is an optional gate and is OFF by default.
- Build only App Lock and Hidden albums unless this file says `approved: Vault`.
- Nothing else in the pack depends on the Vault.

Status: **vault = OFF confirmed** (owner instructed: keep Vault off and remove Vault UI; App Lock and Hidden folders retained).

### Look
- UI should resemble Apple Photos / Google Photos; Camera should resemble the iPhone Camera; Files should resemble Apple Files + Ubuntu Files (Nautilus).
- This is a style interpretation with original assets, never copied artwork, names or fonts.

Status: **staged asset plan approved** (Phase 0–1 retains existing `Space Grotesk` + `Plus Jakarta Sans` + `JetBrains Mono` + Material Icons; Phase 2 `P11`/`P12` aligns to bundled `Inter` OFL + unified `FarIcons`).

### Formats
- Android + iPhone media formats are supported as far as the device can decode.
- Where a format cannot be decoded, the app must say so; never show a blank tile.

Status: **accepted as a product rule; no format-list approval needed yet**.

## Approvals

### Approved by Owner
- `approved: P01` — P01 Architecture Proposal (`docs/ARCHITECTURE_PROPOSAL.md` + `P01_ARCHITECTURE_MIGRATION_IMPLEMENTATION_PROPOSAL.md`) approved via Plan Approval (`Proceed`).
- `confirmed: Vault = OFF` — P37 remains disabled; `VaultScreen`, `"vault"` route, `SystemCollection.Vault`, and Settings Vault triggers removed while retaining App Lock and Hidden folders.
- `approved: Phase 0 workspace fixes + P02 + Defect #4 sequence` — repair `MediaStoreReadWrapper`, `IncomingMediaResolver`, `SharedInboxTest`, consolidate duplicate navigation tests, stabilize reproducible build (`P02`), and harden incoming URI resolution (`Defect #4`).

### Already applied in this repo (recorded)
- `P00 context files created (FAR_RULES.md, FAR_PROGRESS.md, FAR_DECISIONS.md)`
- `diagnostics export prefix made deterministic (far_diagnostics_)`

### New approvals
- `approved: Far-Gallery <-> Vault-Secure-App external companion integration (protocol v1)` — Far-Gallery sends selected media to Vault-Secure-App (`com.aistudio.simvault.pzxyvw`) via package-scoped `ACTION_SEND`/`ACTION_SEND_MULTIPLE` with `content://` URI grants. Vault encrypts via `MasterVaultCipher`, verifies, stores under exact destination `Far-Gallery`, then Far-Gallery removes the original only after verified acknowledgement.
- `confirmed: Vault UI = OFF retained` — Far-Gallery's own dormant `core/vault` UI remains disabled. No reactivation of `VaultScreen`, `"vault"` route, `SystemCollection.Vault`, or Settings Vault triggers. Integration is exclusively with the separate Vault-Secure-App APK.
- `confirmed: Strict offline retained` — No `INTERNET`/`ACCESS_NETWORK_STATE` permission added. `verifyNoInternetPermission` must continue to pass. No `MANAGE_EXTERNAL_STORAGE` or `QUERY_ALL_PACKAGES`.

## Decision rules
- Do not rename the app, package or applicationId.
- Do not add network features, replace the database, add a model-download mechanism, or make major dependency changes without an approval recorded here.
- Do not change the strict-offline posture without an approval recorded here.
