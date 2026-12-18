#!/usr/bin/env bash
set -euo pipefail

ROOT="${1:-.}"
ALLOWLIST="$(dirname "$0")/forbidden_claims_allowlist.txt"

PATTERNS=(
  "diagnoses diabetes"
  "diagnoses neuropathy"
  "clinically validated VPT"
  "AI doctor"
  "AI diagnosis"
  "bloodless glucose"
  "camera HbA1c"
  "SpO2"
  "StO2"
)

FAILED=0

for pattern in "${PATTERNS[@]}"; do
  while IFS= read -r match; do
    [ -z "$match" ] && continue
    if grep -qFf "$ALLOWLIST" <<< "$match"; then
      continue
    fi
    echo "FORBIDDEN CLAIM MATCH: $match"
    FAILED=1
  done < <(grep -rnI --include="*.kt" --include="*.xml" --include="*.md" \
    --exclude-dir=".git" --exclude-dir="build" --exclude-dir="docs" \
    -F "$pattern" "$ROOT" || true)
done

if [ "$FAILED" -ne 0 ]; then
  echo "FAIL: forbidden clinical claim(s) detected."
  exit 1
fi

echo "PASS: no forbidden clinical claim"
