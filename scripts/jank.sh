#!/bin/bash
# Usage: scripts/jank.sh <package> <label>  — resets frame stats, runs a fixed set of gestures, prints jank summary.
pkg="$1"; label="$2"
adb shell dumpsys gfxinfo "$pkg" reset >/dev/null
for i in 1 2 3; do
  adb shell input swipe 900 1550 150 1550 250   # shelf: fling left
  adb shell input swipe 150 1550 900 1550 250   # shelf: fling right
done
adb shell dumpsys gfxinfo "$pkg" | grep -E "Total frames rendered|Janky frames|50th|90th|95th|99th|Number Slow UI|Number Slow bitmap|Number Frame deadline" | sed "s/^/[$label] /"
