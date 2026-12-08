#!/bin/bash
# Usage: scripts/tap.sh "Exact text" [index]  -> taps the centre of the matching node (text or content-desc).
adb shell uiautomator dump /sdcard/ui.xml >/dev/null && adb pull -q /sdcard/ui.xml /tmp/crate-ui.xml
xy=$(python3 - "$1" "${2:-0}" <<'PY'
import re,sys
s=open('/tmp/crate-ui.xml').read(); want=sys.argv[1]; idx=int(sys.argv[2])
hits=[m for m in re.finditer(r'<node [^>]*>',s) if f'text="{want}"' in m.group(0) or f'content-desc="{want}"' in m.group(0)]
if len(hits)<=idx: sys.exit(1)
x1,y1,x2,y2=map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',hits[idx].group(0)).groups())
print((x1+x2)//2,(y1+y2)//2)
PY
) || { echo "not found: $1"; exit 1; }
adb shell input tap $xy && echo "tapped $1 at $xy"
