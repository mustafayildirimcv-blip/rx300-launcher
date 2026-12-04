#!/usr/bin/env python3
"""OSM .pbf -> harita.bin (ana ekran haritası için kompakt karo dosyası).

Kullanım: python3 tools/mapgen.py girdi.osm.pbf harita.bin [lat lon yarıçap_km]

Biçim (büyük-endian):
  "RXMAP1" | int karo_sayısı | karo_sayısı × (byte z, int x, int y, int ofs, int len) | karo verileri
  Karo verisi zlib ile sıkıştırılmış:
    varint ad_sayısı, adlar (varint uzunluk + UTF-8)
    varint öğe_sayısı; her öğe: byte sınıf, varint ad+1 (0 = adsız), varint parça_sayısı,
      her parça: varint nokta_sayısı, noktalar (zigzag varint delta, 4096 birimlik karo, tampon taşabilir)
Sınıflar: 0 su(alan) 1 park/çim 2 orman 3 yerleşim 4 nehir(çizgi) 5 demiryolu
          10 otoyol 11 ana yol(trunk) 12 birincil 13 ikincil 14 üçüncül 15 mahalle yolu
  +64 = tünel (soluk çizilir)
"""
import math, struct, sys, zlib
import osmium

EXT = 4096
BUF = 256          # karo dışına taşma payı (kenarda çizgi kopmasın)
DETAIL_Z, LOW_Z = 14, 10

ROAD = {'motorway': 10, 'motorway_link': 10, 'trunk': 11, 'trunk_link': 11,
        'primary': 12, 'primary_link': 12, 'secondary': 13, 'secondary_link': 13,
        'tertiary': 14, 'tertiary_link': 14, 'residential': 15, 'unclassified': 15,
        'living_street': 15, 'pedestrian': 15}
LOW_ROADS = {10, 11, 12, 13}


def merc(lon, lat):
    x = (lon + 180.0) / 360.0
    s = math.sin(math.radians(lat))
    y = 0.5 - math.log((1 + s) / (1 - s)) / (4 * math.pi)
    return x, y


def dp(pts, tol):
    """Douglas-Peucker (yinelemesiz)."""
    if len(pts) < 3:
        return pts
    keep = [False] * len(pts)
    keep[0] = keep[-1] = True
    st = [(0, len(pts) - 1)]
    t2 = tol * tol
    while st:
        a, b = st.pop()
        ax, ay = pts[a]; bx, by = pts[b]
        dx, dy = bx - ax, by - ay
        L = dx * dx + dy * dy
        best, bi = -1.0, -1
        for i in range(a + 1, b):
            px, py = pts[i]
            if L == 0:
                d = (px - ax) ** 2 + (py - ay) ** 2
            else:
                t = ((px - ax) * dx + (py - ay) * dy) / L
                t = 0 if t < 0 else 1 if t > 1 else t
                d = (px - ax - t * dx) ** 2 + (py - ay - t * dy) ** 2
            if d > best:
                best, bi = d, i
        if best > t2:
            keep[bi] = True
            st.append((a, bi)); st.append((bi, b))
    return [p for p, k in zip(pts, keep) if k]


def clip_line(pts, x0, y0, x1, y1):
    """Çizgiyi dikdörtgene kırp (Liang-Barsky); parçalar listesi döner."""
    out, cur = [], []
    for i in range(len(pts) - 1):
        ax, ay = pts[i]; bx, by = pts[i + 1]
        dx, dy = bx - ax, by - ay
        t0, t1, ok = 0.0, 1.0, True
        for p, q in ((-dx, ax - x0), (dx, x1 - ax), (-dy, ay - y0), (dy, y1 - ay)):
            if p == 0:
                if q < 0: ok = False; break
            else:
                r = q / p
                if p < 0:
                    if r > t1: ok = False; break
                    if r > t0: t0 = r
                else:
                    if r < t0: ok = False; break
                    if r < t1: t1 = r
        if not ok:
            if len(cur) > 1: out.append(cur)
            cur = []
            continue
        s = (ax + t0 * dx, ay + t0 * dy); e = (ax + t1 * dx, ay + t1 * dy)
        if not cur:
            cur = [s]
        elif cur[-1] != s:
            if len(cur) > 1: out.append(cur)
            cur = [s]
        cur.append(e)
        if t1 < 1.0:
            if len(cur) > 1: out.append(cur)
            cur = []
    if len(cur) > 1: out.append(cur)
    return out


def clip_poly(pts, x0, y0, x1, y1):
    """Sutherland-Hodgman."""
    def cl(pts, inside, inter):
        res = []
        n = len(pts)
        for i in range(n):
            c, p = pts[i], pts[i - 1]
            ci, pi = inside(c), inside(p)
            if ci:
                if not pi: res.append(inter(p, c))
                res.append(c)
            elif pi:
                res.append(inter(p, c))
        return res

    def ix(v):
        return lambda p, c: (v, p[1] + (c[1] - p[1]) * (v - p[0]) / (c[0] - p[0]))

    def iy(v):
        return lambda p, c: (p[0] + (c[0] - p[0]) * (v - p[1]) / (c[1] - p[1]), v)
    for inside, inter in ((lambda p: p[0] >= x0, ix(x0)), (lambda p: p[0] <= x1, ix(x1)),
                          (lambda p: p[1] >= y0, iy(y0)), (lambda p: p[1] <= y1, iy(y1))):
        pts = cl(pts, inside, inter)
        if len(pts) < 3:
            return []
    return pts


def area(pts):
    s = 0.0
    for i in range(len(pts)):
        x0, y0 = pts[i - 1]; x1, y1 = pts[i]
        s += x0 * y1 - x1 * y0
    return abs(s) / 2


class Grab(osmium.SimpleHandler):
    def __init__(self, bb):
        super().__init__()
        self.bb = bb
        self.lines = []   # (sınıf, ad, [(x,y)...])
        self.polys = []   # (sınıf, [halka...])

    def inbb(self, pts):
        x0, y0, x1, y1 = self.bb
        return any(x0 <= x <= x1 and y0 <= y <= y1 for x, y in pts[::max(1, len(pts) // 8)] + [pts[-1]])

    def way(self, w):
        t = w.tags
        c = None
        hw = t.get('highway')
        if hw in ROAD:
            if t.get('area') == 'yes': return
            c = ROAD[hw]
            if t.get('tunnel') in ('yes', 'building_passage'): c += 64
        elif t.get('waterway') == 'river':
            c = 4
        elif t.get('railway') == 'rail' and not t.get('service'):
            c = 5 + (64 if t.get('tunnel') == 'yes' else 0)
        if c is None: return
        try:
            pts = [merc(n.lon, n.lat) for n in w.nodes]
        except osmium.InvalidLocationError:
            return
        if len(pts) < 2 or not self.inbb(pts): return
        self.lines.append((c, t.get('name') if c % 64 >= 10 else None, pts))

    def area(self, a):
        t = a.tags
        c = None
        if t.get('natural') == 'water' or t.get('waterway') == 'riverbank' or t.get('landuse') in ('reservoir', 'basin'):
            c = 0
        elif t.get('leisure') in ('park', 'garden') or t.get('landuse') in ('grass', 'meadow', 'recreation_ground', 'village_green', 'cemetery'):
            c = 1
        elif t.get('landuse') == 'forest' or t.get('natural') == 'wood':
            c = 2
        elif t.get('landuse') in ('residential', 'commercial', 'retail', 'industrial'):
            c = 3
        if c is None: return
        try:
            for outer in a.outer_rings():
                rings = [[merc(n.lon, n.lat) for n in outer]]
                for inner in a.inner_rings(outer):
                    rings.append([merc(n.lon, n.lat) for n in inner])
                if len(rings[0]) >= 4 and self.inbb(rings[0]):
                    self.polys.append((c, rings))
        except Exception:
            return


def zz(v):
    return (v << 1) ^ (v >> 31)


def varint(b, v):
    while v >= 0x80:
        b.append((v & 0x7F) | 0x80); v >>= 7
    b.append(v)


def build(lines, polys, z, keep_line, keep_poly, tol_px, min_area_px):
    n = 1 << z
    unit = 1.0 / n / EXT                     # dünya birimi / karo birimi
    tol = tol_px * unit
    tiles = {}

    def add(key, item):
        tiles.setdefault(key, []).append(item)

    def tilerange(pts):
        xs = [p[0] for p in pts]; ys = [p[1] for p in pts]
        pad = BUF * unit
        return (int((min(xs) - pad) * n), int((max(xs) + pad) * n), int((min(ys) - pad) * n), int((max(ys) + pad) * n))

    for c, rings in polys:
        if not keep_poly(c): continue
        if area(rings[0]) / (unit * unit) < min_area_px: continue
        rs = [dp(r, tol) for r in rings]
        rs = [r for r in rs if len(r) >= 3]
        if not rs: continue
        tx0, tx1, ty0, ty1 = tilerange(rs[0])
        for tx in range(tx0, tx1 + 1):
            for ty in range(ty0, ty1 + 1):
                bx0, by0 = tx / n, ty / n
                parts = []
                for r in rs:
                    loc = [((x - bx0) / unit, (y - by0) / unit) for x, y in r]
                    cp = clip_poly(loc, -BUF, -BUF, EXT + BUF, EXT + BUF)
                    if len(cp) >= 3: parts.append(cp)
                if parts and len(parts[0]) >= 3:
                    add((tx, ty), (c, None, parts))
    for c, name, pts in lines:
        if not keep_line(c): continue
        s = dp(pts, tol)
        tx0, tx1, ty0, ty1 = tilerange(s)
        for tx in range(tx0, tx1 + 1):
            for ty in range(ty0, ty1 + 1):
                bx0, by0 = tx / n, ty / n
                loc = [((x - bx0) / unit, (y - by0) / unit) for x, y in s]
                parts = clip_line(loc, -BUF, -BUF, EXT + BUF, EXT + BUF)
                if parts: add((tx, ty), (c, name, parts))
    out = {}
    for key, items in tiles.items():
        names, nidx = [], {}
        body = bytearray()
        # çizim sırası: alanlar, nehir/demiryolu, küçükten büyüğe yollar
        items.sort(key=lambda it: (it[0] % 64 >= 10, it[0] % 64))
        varint(body, len(items))
        for c, name, parts in items:
            body.append(c)
            if name:
                if name not in nidx:
                    nidx[name] = len(names); names.append(name)
                varint(body, nidx[name] + 1)
            else:
                varint(body, 0)
            varint(body, len(parts))
            for p in parts:
                q = []
                for x, y in p:
                    ip = (int(round(x)), int(round(y)))
                    if not q or q[-1] != ip: q.append(ip)
                varint(body, len(q))
                px = py = 0
                for x, y in q:
                    varint(body, zz(x - px)); varint(body, zz(y - py)); px, py = x, y
        head = bytearray()
        varint(head, len(names))
        for nm in names:
            e = nm.encode('utf-8'); varint(head, len(e)); head += e
        out[(z,) + key] = zlib.compress(bytes(head + body), 9)
    return out


def main():
    src, dst = sys.argv[1], sys.argv[2]
    lat, lon, km = (float(v) for v in sys.argv[3:6]) if len(sys.argv) >= 6 else (48.137, 11.575, 50.0)
    dlat = km / 111.0; dlon = km / (111.0 * math.cos(math.radians(lat)))
    x0, y1 = merc(lon - dlon, lat - dlat); x1, y0 = merc(lon + dlon, lat + dlat)
    h = Grab((x0, y0, x1, y1))
    h.apply_file(src, locations=True)
    print('çizgi', len(h.lines), 'alan', len(h.polys), file=sys.stderr)
    tiles = {}
    tiles.update(build(h.lines, h.polys, DETAIL_Z, lambda c: True, lambda c: True, 1.0, 64))
    tiles.update(build(h.lines, h.polys, LOW_Z,
                       lambda c: c % 64 in LOW_ROADS or c % 64 in (4, 5),
                       lambda c: True, 1.0, 16))
    keys = sorted(tiles)
    hdr = bytearray(b'RXMAP1') + struct.pack('>i', len(keys))
    ofs = len(hdr) + len(keys) * 17
    idx = bytearray(); data = bytearray()
    for k in keys:
        b = tiles[k]
        idx += struct.pack('>biiii', k[0], k[1], k[2], ofs + len(data), len(b))
        data += b
    with open(dst, 'wb') as f:
        f.write(hdr + idx + data)
    zs = {}
    for k in keys: zs[k[0]] = zs.get(k[0], 0) + len(tiles[k])
    print('karo', len(keys), {z: '%.1f MB' % (v / 1e6) for z, v in zs.items()}, file=sys.stderr)


if __name__ == '__main__':
    main()
