# Far Gallery — Developer Build & Verification Guide

## Toolchain Requirements
- **Android Gradle Plugin:** `9.1.1`
- **Kotlin:** `2.2.10` (`KSP 2.3.5`)
- **SDK Levels:** `minSdk = 30`, `targetSdk = 36`, `compileSdk = 36.1`
- **System Gradle:** Run `gradle <task>` (recommended in Linux container builds where `ANDROID_SDK_ROOT` is configured). Do not commit a `local.properties` file.

## Build, Test & Strict-Offline Scripts
- `./scripts/build_debug.sh` — Runs `verifyNoInternetPermission` and assembles the debug APK (`:app:assembleDebug`).
- `./scripts/test_all.sh` — Runs all JVM unit & Robolectric tests (`:app:testDebugUnitTest --console=plain`) and manifest offline checks.
- `./scripts/lint.sh` — Runs Android Lint (`:app:lintDebug :app:lintVitalRelease`) and release Kotlin compilation check.

## Instrumented Tests (Local Emulator / Physical Device Only)
When running on a local workstation with ADB & an Android 11+ device/emulator connected:
```bash
gradle :app:connectedDebugAndroidTest --console=plain
```

## Database & Migrations
- Room schemas are exported to `app/schemas/com.example.core.database.FarDatabase/`.
- Every schema version change requires an explicit `Migration(n, n+1)`, a pre-migration snapshot via `RecoveringOpenHelper`, and a `DatabaseMigrationAndRecoveryTest` / `MigrationTestHelper` case. Never use `deleteDatabase("far.db")` or `fallbackToDestructiveMigration()`.
