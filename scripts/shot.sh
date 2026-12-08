#!/bin/bash
# Usage: scripts/shot.sh out.png — waits until two screencaps match (no animation running), then saves at 1000px tall.
out="$1"; prev=""
for i in $(seq 1 20); do
  adb exec-out screencap -p > "$out.tmp"
  cur=$(md5 -q "$out.tmp")
  [ "$cur" = "$prev" ] && break
  prev="$cur"
done
mv "$out.tmp" "$out" && sips -Z 1000 "$out" >/dev/null
