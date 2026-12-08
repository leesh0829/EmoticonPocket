#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
python3 -m unittest discover -s scripts/tests
bash ./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
if [[ -n "${ANDROID_RELEASE_KEYSTORE:-}" ]]; then
    python3 scripts/release_assets.py
fi
