#!/usr/bin/env bash
set -euo pipefail
PROJECT_DIR="VG-AI-Studio"
OUT_ZIP="VG-AI-Studio-Complete.zip"
rm -f "$OUT_ZIP"
zip -r "$OUT_ZIP" "$PROJECT_DIR" -x "*/.gradle/*" "*/build/*" "*/local.properties"
echo "Created $OUT_ZIP successfully!"
