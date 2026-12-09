"""Prints the centre of the first on-screen node whose text or description matches."""
import re
import sys
import xml.etree.ElementTree as ET

path, target = sys.argv[1], sys.argv[2]
contains = len(sys.argv) > 3 and sys.argv[3] == 'contains'
root = ET.parse(path).getroot()
for n in root.iter('node'):
    t = n.get('text') or ''
    d = n.get('content-desc') or ''
    hit = (target in t or target in d) if contains else (t == target or d == target)
    if not hit:
        continue
    x1, y1, x2, y2 = map(int, re.findall(r'-?\d+', n.get('bounds', '')))
    if x2 > x1 and y2 > y1:
        print((x1 + x2) // 2, (y1 + y2) // 2)
        sys.exit(0)
sys.exit(1)
