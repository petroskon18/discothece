#!/bin/bash
# Usage: scripts/a11y.sh [label] -> lists clickable nodes under 48dp or without any text/description.
adb shell uiautomator dump /sdcard/ui.xml >/dev/null && adb pull -q /sdcard/ui.xml /tmp/crate-a11y.xml
density=$(adb shell wm density | tail -1 | awk '{print $NF}')
python3 - "$density" "${1:-screen}" <<'PY'
import re,sys,xml.etree.ElementTree as ET
dens=int(sys.argv[1])/160; label=sys.argv[2]
root=ET.parse('/tmp/crate-a11y.xml').getroot()
def name(n):
    t=(n.get('text') or '')+(n.get('content-desc') or '')
    for c in n.iter():
        t+= (c.get('text') or '')+(c.get('content-desc') or '')
    return t.strip()
issues=0
for n in root.iter('node'):
    if n.get('package')!='app.crate.scanner.debug' or n.get('clickable')!='true': continue
    x1,y1,x2,y2=map(int,re.findall(r'\d+',n.get('bounds')))
    w,h=(x2-x1)/dens,(y2-y1)/dens
    nm=name(n)
    probs=[]
    if (w<47.5 or h<47.5) and y1>0 and y2<int(2424): probs.append(f"{w:.0f}x{h:.0f}dp")
    if not nm: probs.append("no name")
    if probs: issues+=1; print(f"[{label}] {nm[:40]!r:44} {' '.join(probs)} @ {n.get('bounds')}")
print(f"[{label}] {issues} issue(s)")
PY
