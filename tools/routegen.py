#!/usr/bin/env python3
"""OSM .pbf -> route.bin (ana ekran navigasyonu için internetsiz rota ağı).

Kullanım: python3 tools/routegen.py girdi.osm.pbf route.bin [lat lon yarıçap_km]

Araç yolları kavşaklarda bölünür; her kavşak bir düğüm, aradaki yol parçası bir kenar (geometrisiyle).
Biçim (little-endian, int32 dizileri; Java'da MappedByteBuffer ile doğrudan okunur):
  "RXRT1\\0\\0\\0" | N M A G R S rows cols lat0E6 lon0E6 dLatE6 dLonE6 K
  nodeLat[N] nodeLon[N] (E6)
  first[N+1]  (düğümden çıkan yaylar: first[v]..first[v+1])
  arcTo[A] arcEdge[A] (bit31 = kenar ters yönde) arcCost[A] (desisaniye)
  edgeFrom[M] edgeTo[M] edgeGeo[M+1] edgeLen[M] (dm) edgeName[M] edgeInfo[M]
     edgeInfo: bit0-7 sınıf, bit8 döner kavşak, bit9 ileri serbest, bit10 geri serbest
  geoLat[G] geoLon[G] (E6, kenar uçları dahil)
  resVia[R] resFrom[R] resTo[R] resType[R] (0 yasak, 1 zorunlu; via'ya göre sıralı)
  cellFirst[rows*cols+1] cellEdge[K]
  nameOfs[S+1] + UTF-8 baytları
Sınıflar: 1 otoyol 2 otoyol bağlantı 3 ana yol 4 birincil 5 ikincil 6 üçüncül 7 mahalle/sınıfsız 8 yaşam sokağı 9 servis
"""
import math, struct, sys, array
from collections import defaultdict
import osmium

CLS = {'motorway': 1, 'motorway_link': 2, 'trunk': 3, 'trunk_link': 3, 'primary': 4, 'primary_link': 4,
       'secondary': 5, 'secondary_link': 5, 'tertiary': 6, 'tertiary_link': 6, 'unclassified': 7,
       'residential': 7, 'living_street': 8, 'service': 9}
SPEED = {1: 120, 2: 60, 3: 90, 4: 65, 5: 55, 6: 45, 7: 30, 8: 7, 9: 15}
FACTOR = {1: 0.9, 2: 0.8, 3: 0.85, 4: 0.75, 5: 0.75, 6: 0.75, 7: 0.7, 8: 0.7, 9: 0.6}
NOACCESS = {'no', 'private', 'agricultural', 'forestry', 'delivery', 'emergency'}


def maxspeed(v, c):
    if not v: return None
    v = v.strip().lower()
    if v in ('none', 'signals'): return 130 if c <= 3 else None
    if v == 'walk': return 7
    if v.endswith('urban'): return 50
    if v.endswith('rural'): return 100
    if v.endswith('motorway'): return 130
    try:
        n = float(v.split()[0].replace('mph', ''))
        return n * 1.609 if 'mph' in v else n
    except ValueError:
        return None


def hav(la1, lo1, la2, lo2):
    p1, p2 = math.radians(la1), math.radians(la2)
    a = math.sin((p2 - p1) / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(math.radians(lo2 - lo1) / 2) ** 2
    return 2 * 6371008.8 * math.asin(math.sqrt(a))


class Grab(osmium.SimpleHandler):
    def __init__(self, bb):
        super().__init__()
        self.bb = bb
        self.ways = []      # (wid, [nid], [(lat,lon)], cls, oneway, speed, name, roundabout)
        self.rest = []      # (from_way, via_node, to_way, type)

    def way(self, w):
        t = w.tags
        hw = t.get('highway')
        c = CLS.get(hw)
        if not c or t.get('area') == 'yes': return
        if hw == 'service' and t.get('service') in ('driveway', 'emergency_access'): return
        acc = t.get('motor_vehicle') or t.get('motorcar') or t.get('vehicle') or t.get('access')
        if acc in NOACCESS: return
        if t.get('motorcar') == 'no' or t.get('motor_vehicle') == 'no': return
        try:
            ids = [n.ref for n in w.nodes]
            co = [(n.lat, n.lon) for n in w.nodes]
        except osmium.InvalidLocationError:
            return
        if len(ids) < 2: return
        la0, lo0, la1, lo1 = self.bb
        if not any(la0 <= a <= la1 and lo0 <= b <= lo1 for a, b in co[::max(1, len(co) // 6)] + [co[-1]]): return
        ow = t.get('oneway')
        rb = t.get('junction') in ('roundabout', 'circular')
        one = 1 if ow in ('yes', '1', 'true') else -1 if ow in ('-1', 'reverse') else 0
        if ow is None and (rb or c == 1): one = 1
        if ow == 'no': one = 0
        sp = maxspeed(t.get('maxspeed'), c) or SPEED[c]
        sp = max(5.0, min(sp, 130.0)) * FACTOR[c]
        name = t.get('name') or t.get('ref') or ''
        if c in (1, 3) and t.get('ref'): name = t.get('ref') + (' · ' + t.get('name') if t.get('name') and c == 3 else '')
        self.ways.append((w.id, ids, co, c, one, sp, name, rb))

    def relation(self, r):
        t = r.tags
        if t.get('type') != 'restriction': return
        res = t.get('restriction') or t.get('restriction:motorcar')
        if not res or t.get('except', '').find('motorcar') >= 0: return
        typ = 0 if res.startswith('no_') else 1 if res.startswith('only_') else None
        if typ is None: return
        fr = to = via = None
        for m in r.members:
            if m.role == 'from' and m.type == 'w': fr = m.ref
            elif m.role == 'to' and m.type == 'w': to = m.ref
            elif m.role == 'via' and m.type == 'n': via = m.ref
        if fr and to and via: self.rest.append((fr, via, to, typ))


def main():
    src, dst = sys.argv[1], sys.argv[2]
    lat, lon, km = (float(v) for v in sys.argv[3:6]) if len(sys.argv) >= 6 else (48.137, 11.575, 50.0)
    dlat = km / 111.0; dlon = km / (111.0 * math.cos(math.radians(lat)))
    h = Grab((lat - dlat, lon - dlon, lat + dlat, lon + dlon))
    h.apply_file(src, locations=True)
    print('yol', len(h.ways), 'yasak', len(h.rest), file=sys.stderr)

    use = defaultdict(int)
    for _, ids, _, _, _, _, _, _ in h.ways:
        for i, n in enumerate(ids):
            use[n] += 2 if i in (0, len(ids) - 1) else 1
    node_idx, nlat, nlon = {}, [], []

    def nid(n, c):
        if n not in node_idx:
            node_idx[n] = len(nlat); nlat.append(c[0]); nlon.append(c[1])
        return node_idx[n]

    edges = []  # (u, v, [(lat,lon)], len_m, cls, one, sp, name, rb, wid)
    for wid, ids, co, c, one, sp, name, rb in h.ways:
        start = 0
        for i in range(1, len(ids)):
            if use[ids[i]] >= 2 or i == len(ids) - 1:
                seg = co[start:i + 1]
                L = sum(hav(seg[k][0], seg[k][1], seg[k + 1][0], seg[k + 1][1]) for k in range(len(seg) - 1))
                if L > 0.05:
                    edges.append([nid(ids[start], co[start]), nid(ids[i], co[i]), seg, L, c, one, sp, name, rb, wid])
                start = i

    # en büyük bağlı bileşen (kopuk otopark/yol adacıklarına oturmamak için)
    par = list(range(len(nlat)))

    def f(x):
        while par[x] != x:
            par[x] = par[par[x]]; x = par[x]
        return x
    for e in edges:
        a, b = f(e[0]), f(e[1])
        if a != b: par[a] = b
    cnt = defaultdict(int)
    for i in range(len(nlat)): cnt[f(i)] += 1
    big = max(cnt, key=cnt.get)
    keep = [f(i) == big for i in range(len(nlat))]
    remap, k2 = {}, 0
    for i in range(len(nlat)):
        if keep[i]: remap[i] = k2; k2 += 1
    nlat = [nlat[i] for i in range(len(keep)) if keep[i]]
    nlon = [nlon[i] for i in range(len(keep)) if keep[i]]
    edges = [e for e in edges if keep[e[0]]]
    for e in edges: e[0] = remap[e[0]]; e[1] = remap[e[1]]
    N, M = len(nlat), len(edges)
    print('düğüm', N, 'kenar', M, file=sys.stderr)

    names, nmap = [''], {'': 0}
    for e in edges:
        if e[7] not in nmap: nmap[e[7]] = len(names); names.append(e[7])

    out = defaultdict(list)
    for ei, e in enumerate(edges):
        u, v, seg, L, c, one, sp, name, rb, wid = e
        cost = max(1, int(round(L / (sp / 3.6) * 10)))
        if one >= 0: out[u].append((v, ei, cost))
        if one <= 0: out[v].append((u, ei | 0x80000000, cost))
    first = array.array('i', [0]); arcTo = array.array('i'); arcE = array.array('I'); arcC = array.array('i')
    for v in range(N):
        for (t, e, c) in out[v]:
            arcTo.append(t); arcE.append(e); arcC.append(c)
        first.append(len(arcTo))
    A = len(arcTo)

    eFrom = array.array('i'); eTo = array.array('i'); eGeo = array.array('i', [0]); eLen = array.array('i')
    eName = array.array('i'); eInfo = array.array('i'); gLat = array.array('i'); gLon = array.array('i')
    for e in edges:
        u, v, seg, L, c, one, sp, name, rb, wid = e
        eFrom.append(u); eTo.append(v)
        for la, lo in seg:
            gLat.append(int(round(la * 1e6))); gLon.append(int(round(lo * 1e6)))
        eGeo.append(len(gLat)); eLen.append(int(round(L * 10))); eName.append(nmap[name])
        eInfo.append(c | (256 if rb else 0) | (512 if one >= 0 else 0) | (1024 if one <= 0 else 0))
    G = len(gLat)

    # dönüş yasakları -> kenar numaraları
    way_edges = defaultdict(list)
    for ei, e in enumerate(edges): way_edges[e[9]].append(ei)
    rv, rf, rt, ry = [], [], [], []
    for fw, via, tw, typ in h.rest:
        if via not in node_idx or not keep[node_idx[via]]: continue
        vv = remap[node_idx[via]]
        fes = [ei for ei in way_edges.get(fw, []) if vv in (edges[ei][0], edges[ei][1])]
        tes = [ei for ei in way_edges.get(tw, []) if vv in (edges[ei][0], edges[ei][1])]
        for a in fes:
            for b in tes:
                rv.append(vv); rf.append(a); rt.append(b); ry.append(typ)
    order = sorted(range(len(rv)), key=lambda i: rv[i])
    rv = [rv[i] for i in order]; rf = [rf[i] for i in order]; rt = [rt[i] for i in order]; ry = [ry[i] for i in order]
    R = len(rv)

    # ızgara dizini
    la0 = min(nlat) - 0.01; lo0 = min(nlon) - 0.01
    dLa, dLo = 0.01, 0.015
    rows = int((max(nlat) + 0.01 - la0) / dLa) + 1; cols = int((max(nlon) + 0.01 - lo0) / dLo) + 1
    cells = defaultdict(list)
    for ei in range(M):
        a, b = eGeo[ei], eGeo[ei + 1]
        las = gLat[a:b]; los = gLon[a:b]
        r0 = int((min(las) / 1e6 - la0) / dLa); r1 = int((max(las) / 1e6 - la0) / dLa)
        c0 = int((min(los) / 1e6 - lo0) / dLo); c1 = int((max(los) / 1e6 - lo0) / dLo)
        for r in range(r0, r1 + 1):
            for c in range(c0, c1 + 1): cells[r * cols + c].append(ei)
    cf = array.array('i', [0]); ce = array.array('i')
    for i in range(rows * cols):
        ce.extend(cells.get(i, [])); cf.append(len(ce))
    K = len(ce)

    nb = [s.encode('utf-8') for s in names]
    nofs = array.array('i', [0])
    for b in nb: nofs.append(nofs[-1] + len(b))
    S = len(names)

    with open(dst, 'wb') as fo:
        fo.write(b'RXRT1\0\0\0')
        fo.write(struct.pack('<13i', N, M, A, G, R, S, rows, cols, int(la0 * 1e6), int(lo0 * 1e6), int(dLa * 1e6), int(dLo * 1e6), K))
        for arr in (array.array('i', [int(round(x * 1e6)) for x in nlat]), array.array('i', [int(round(x * 1e6)) for x in nlon]),
                    first, arcTo, arcE, arcC, eFrom, eTo, eGeo, eLen, eName, eInfo, gLat, gLon,
                    array.array('i', rv), array.array('i', rf), array.array('i', rt), array.array('i', ry), cf, ce, nofs):
            if sys.byteorder != 'little': arr.byteswap()
            fo.write(arr.tobytes())
        for b in nb: fo.write(b)
    import os
    print('N=%d M=%d A=%d G=%d R=%d K=%d  %.1f MB' % (N, M, A, G, R, K, os.path.getsize(dst) / 1e6), file=sys.stderr)


if __name__ == '__main__':
    main()
