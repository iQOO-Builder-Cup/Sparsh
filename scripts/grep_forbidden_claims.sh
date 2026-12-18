#!/usr/bin/env bash
# scripts/grep_forbidden_claims.sh  (SAF-01; matches ForbiddenClaims.kt patterns)
set -euo pipefail

ROOT="${1:-.}"
ALLOW="$(dirname "$0")/forbidden_claims_allowlist.txt"
PATTERN='(detects?|diagnos(es|ing)) (diabetes|neuropathy)|clinically validated VPT|AI doctor|AI diagnosis|bloodless glucose|camera HbA1c|mg/dL|HbA1c[^.]{0,12}%|StO2|SpO2|°C'

HITS="$(grep -rnEi "$PATTERN" "$ROOT/android-app" "$ROOT/README.md" \
  --include='*.kt' --include='*.xml' --include='*.md' \
  --exclude-dir='.git' --exclude-dir='build' --exclude-dir='test' --exclude-dir='androidTest' \
  | grep -vFf "$ALLOW" || true)"

if [ -n "$HITS" ]; then
  echo "FAIL: forbidden clinical claims found:"
  echo "$HITS"
  exit 1
fi

echo "PASS: no forbidden clinical claim"
