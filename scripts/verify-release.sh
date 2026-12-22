#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

# Android JVM tests, debug/release builds and optional signed release assets.
bash scripts/verify.sh

# Electron tests and Windows x64 packaging run with Linux tools under WSL/CI.
if [[ -z "${DISPLAY:-}" ]]; then
    (cd desktop && xvfb-run -a npm run validate)
else
    (cd desktop && npm run validate)
fi
