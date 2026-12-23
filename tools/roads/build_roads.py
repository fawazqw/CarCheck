#!/usr/bin/env python3
"""
Builds the tiled roads file used by the cameras app (format "HRD1", read by Roads.java)
from `osmium export -f geojsonseq` output of OpenStreetMap roads.

Two levels: an overview (big tiles, main roads, simplified) for the zoomed-out map, and the
detail level (small tiles, all drivable roads) for the zoomed-in map and for knowing which
road the car is on.

Usage: build_roads.py roads.geojsonseq out.bin [minLng,minLat,maxLng,maxLat]
"""
import json
import math
import struct
import sys

CLASS = {
    'motorway': 0, 'motorway_link': 0,
    'trunk': 1, 'trunk_link': 1,
    'primary': 2, 'primary_link': 2,
    'secondary': 3, 'secondary_link': 3,
    'tertiary': 4, 'tertiary_link': 4,
    'unclassified': 5, 'road': 5,
    'residential': 6, 'living_street': 6,
    'service': 7,
}
# Parts of a parking lot or a house's drive: not roads a car is followed on.
NOT_ROADS = ('parking_aisle', 'driveway', 'drive-through', 'emergency_access', 'alley')
ONEWAY, ONEWAY_BACK, LINK, ROUNDABOUT = 1, 2, 4, 8


def load(src):
    names, name_list, ways = {}, [], []
    with open(src, 'rb') as f:
        for raw in f:
            line = raw.strip().lstrip(b'\x1e').strip()
            if not line:
                continue
            try:
                feat = json.loads(line)
            except ValueError:
                continue
            geom = feat.get('geometry') or {}
            if geom.get('type') != 'LineString':
                continue
            props = feat.get('properties') or {}
            hw = props.get('highway')
            if hw not in CLASS:
                continue
            if hw == 'service' and (props.get('service') in NOT_ROADS or props.get('access') in ('private', 'no')):
                continue
            coords = geom.get('coordinates') or []
            pts = []
            for c in coords:
                p = (int(round(c[1] * 1e6)), int(round(c[0] * 1e6)))
                if not pts or pts[-1] != p:
                    pts.append(p)
            if len(pts) < 2:
                continue
            fid = str(feat.get('id') or props.get('@id') or '')
            digits = ''.join(ch for ch in fid if ch.isdigit())
            wid = int(digits) if digits else 0
            label = (props.get('name:ar') or props.get('name') or props.get('ref') or '').strip()
            if label:
                label = label[:200]
                idx = names.get(label)
                if idx is None:
                    idx = len(name_list)
                    names[label] = idx
                    name_list.append(label)
            else:
                idx = -1
            flags = 0
            ow = str(props.get('oneway') or '').lower()
            if ow in ('yes', 'true', '1'):
                flags |= ONEWAY
            elif ow == '-1':
                flags |= ONEWAY_BACK
            elif ow != 'no' and (hw in ('motorway', 'motorway_link') or props.get('junction') == 'roundabout'):
                flags |= ONEWAY
            if hw.endswith('_link'):
                flags |= LINK
            if props.get('junction') in ('roundabout', 'circular'):
                flags |= ROUNDABOUT
            ways.append((wid, idx, CLASS[hw], flags, pts))
    return name_list, ways


def simplify(pts, tol):
    """Douglas-Peucker on lat/lng x1e6, with longitude scaled for the latitude."""
    if len(pts) <= 2:
        return pts
    k = math.cos(math.radians(pts[0][0] / 1e6))
    keep = [False] * len(pts)
    keep[0] = keep[-1] = True
    stack = [(0, len(pts) - 1)]
    while stack:
        a, b = stack.pop()
        ay, ax = pts[a][0], pts[a][1] * k
        by, bx = pts[b][0], pts[b][1] * k
        dx, dy = bx - ax, by - ay
        den = math.hypot(dx, dy)
        best, bi = -1.0, -1
        for i in range(a + 1, b):
            py, px = pts[i][0], pts[i][1] * k
            if den == 0:
                d = math.hypot(px - ax, py - ay)
            else:
                d = abs(dy * px - dx * py + bx * ay - by * ax) / den
            if d > best:
                best, bi = d, i
        if best > tol and bi > 0:
            keep[bi] = True
            stack.append((a, bi))
            stack.append((bi, b))
    return [p for p, kk in zip(pts, keep) if kk]


def cells_on_segment(a, b, min_lat, min_lng, tile, rows, cols):
    """Grid cells (row, col) crossed by the segment a-b, walked cell by cell."""
    x0 = (a[1] - min_lng) / float(tile)
    y0 = (a[0] - min_lat) / float(tile)
    x1 = (b[1] - min_lng) / float(tile)
    y1 = (b[0] - min_lat) / float(tile)
    cx, cy = int(math.floor(x0)), int(math.floor(y0))
    ex, ey = int(math.floor(x1)), int(math.floor(y1))
    dx, dy = x1 - x0, y1 - y0
    sx = 1 if dx > 0 else -1
    sy = 1 if dy > 0 else -1
    inf = float('inf')
    tmx = ((cx + (1 if sx > 0 else 0)) - x0) / dx if dx != 0 else inf
    tmy = ((cy + (1 if sy > 0 else 0)) - y0) / dy if dy != 0 else inf
    tdx = abs(1.0 / dx) if dx != 0 else inf
    tdy = abs(1.0 / dy) if dy != 0 else inf
    out = []
    n = abs(ex - cx) + abs(ey - cy)
    for i in range(n + 1):
        if 0 <= cy < rows and 0 <= cx < cols:
            out.append((cy, cx))
        if i == n:
            break
        if tmx < tmy:
            cx += sx
            tmx += tdx
        else:
            cy += sy
            tmy += tdy
    return out


def tile_ways(ways, min_lat, min_lng, tile, rows, cols):
    tiles = {}
    for wid, idx, cls, flags, pts in ways:
        pieces = {}
        for a, b in zip(pts, pts[1:]):
            # Only the tiles the segment really passes through (long straight desert
            # segments would otherwise land in every tile of their bounding box).
            for key in cells_on_segment(a, b, min_lat, min_lng, tile, rows, cols):
                pl = pieces.setdefault(key, [])
                if pl and pl[-1][-1] == a:
                    pl[-1].append(b)
                else:
                    pl.append([a, b])
        for key, pls in pieces.items():
            out = tiles.setdefault(key, [])
            for pl in pls:
                i = 0
                while i < len(pl) - 1:
                    chunk = pl[i:i + 60000]
                    out.append((wid, idx, cls, flags, chunk))
                    i += 59999
    return tiles


def write(dst, names, levels):
    head = bytearray(b'HRD1')
    head += struct.pack('<iii', 1, len(levels), len(names))
    names_off_pos = len(head)
    head += struct.pack('<q', 0)
    level_pos = []
    for (min_lat, min_lng, tile, rows, cols, _tiles) in levels:
        level_pos.append(len(head))
        head += struct.pack('<iiiiiq', min_lat, min_lng, tile, rows, cols, 0)
    out = bytearray(head)
    struct.pack_into('<q', out, names_off_pos, len(out))
    for n in names:
        b = n.encode('utf-8')[:65535]
        out += struct.pack('<H', len(b)) + b
    for li, (min_lat, min_lng, tile, rows, cols, tiles) in enumerate(levels):
        index_off = len(out)
        struct.pack_into('<q', out, level_pos[li] + 20, index_off)
        n = rows * cols
        out += b'\0' * ((n + 1) * 8)
        for i in range(n):
            struct.pack_into('<q', out, index_off + i * 8, len(out))
            items = tiles.get((i // cols, i % cols))
            if not items:
                continue
            out += struct.pack('<i', len(items))
            for wid, idx, cls, flags, pts in items:
                out += struct.pack('<qiBBH', wid, idx, cls, flags, len(pts))
                out += b''.join(struct.pack('<ii', p[0], p[1]) for p in pts)
        struct.pack_into('<q', out, index_off + n * 8, len(out))
    with open(dst, 'wb') as f:
        f.write(out)
    return len(out)


def main():
    src, dst = sys.argv[1], sys.argv[2]
    box = sys.argv[3] if len(sys.argv) > 3 else '39.3,25.3,44.6,29.3'
    min_lng, min_lat, max_lng, max_lat = [float(v) for v in box.split(',')]
    names, ways = load(src)
    if not ways:
        print('no roads found', file=sys.stderr)
        sys.exit(1)
    lat0, lng0 = int(round(min_lat * 1e6)), int(round(min_lng * 1e6))

    detail_tile = 50000  # 0.05 degree
    d_rows = int(math.ceil((max_lat - min_lat) * 1e6 / detail_tile))
    d_cols = int(math.ceil((max_lng - min_lng) * 1e6 / detail_tile))
    detail = tile_ways(ways, lat0, lng0, detail_tile, d_rows, d_cols)

    over_tile = 500000  # 0.5 degree
    o_rows = int(math.ceil((max_lat - min_lat) * 1e6 / over_tile))
    o_cols = int(math.ceil((max_lng - min_lng) * 1e6 / over_tile))
    main_roads = [(w, i, c, f, simplify(p, 360)) for (w, i, c, f, p) in ways if c <= 3 and not (f & LINK)]
    overview = tile_ways(main_roads, lat0, lng0, over_tile, o_rows, o_cols)

    size = write(dst, names, [
        (lat0, lng0, over_tile, o_rows, o_cols, overview),
        (lat0, lng0, detail_tile, d_rows, d_cols, detail),
    ])
    count = {}
    for w in ways:
        count[w[2]] = count.get(w[2], 0) + 1
    print('by class:', dict(sorted(count.items())))
    print('roads: %d ways, %d names, %d detail tiles, %.1f MB' % (len(ways), len(names), len(detail), size / 1e6))


if __name__ == '__main__':
    main()
