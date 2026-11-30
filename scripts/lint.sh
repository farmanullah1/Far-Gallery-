#!/usr/bin/env bash
set -euo pipefail

GRADLE_CMD="${GRADLE_CMD:-gradle}"
"$GRADLE_CMD" :app:lintDebug :app:compileReleaseKotlin --console=plain
