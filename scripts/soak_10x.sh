#!/usr/bin/env bash
# scripts/soak_10x.sh  (SOAK-01; debug build; app logs "LOOP_DONE <n>" under tag SparshSoak after PDF write)
set -euo pipefail

PKG="com.sparsh.app"
LOOPS="${1:-10}"
OUT="soak_$(date +%Y%m%d_%H%M%S).csv"
echo "loop,pss_kb,result" > "$OUT"
adb logcat -c

for i in $(seq 1 "$LOOPS"); do
  adb shell am force-stop "$PKG"
  adb shell am start -W -n "$PKG/.MainActivity" --ez soakAutoRun true --ei soakLoop "$i" >/dev/null
  RESULT=TIMEOUT
  for _ in $(seq 1 90); do
    sleep 2
    if adb logcat -d -s SparshSoak:I | grep -qw "LOOP_DONE $i"; then
      RESULT=OK
      break
    fi
  done
  PSS="$(adb shell dumpsys meminfo "$PKG" | awk '/^ *TOTAL / {print $2; exit}')"
  echo "$i,${PSS:-unknown},$RESULT" | tee -a "$OUT"
  if [ "$RESULT" != "OK" ]; then
    echo "FAIL: loop $i did not finish"
    exit 1
  fi
done

if adb logcat -d | grep -v "I EmojiCompatManager: java.lang.IllegalStateException: EmojiCompat is not initialized" | grep -E "FATAL EXCEPTION|ANR in $PKG|IllegalStateException|lowmemorykiller.*$PKG|E SparshSoak:"; then
  echo "FAIL: crash, ANR or kill found"
  exit 1
fi

echo "PASS: $LOOPS/$LOOPS soak loops completed; see $OUT"
