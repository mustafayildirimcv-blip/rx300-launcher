#!/usr/bin/env python3
"""OSM .pbf -> app/res/raw/fuel_osm.txt (benzin istasyonları, Münih 50 km).

Satır: ad \t marka \t adres \t 24saat(0/1) \t lat \t lon
"""
import math, sys
import osmium

LAT, LON, KM = 48.137, 11.575, 50.0


class H(osmium.SimpleHandler):
    def __init__(self):
        super().__init__()
        self.rows = []

    def add(self, t, lat, lon):
        if t.get('amenity') != 'fuel': return
        if t.get('access') in ('private', 'no') or t.get('disused') == 'yes': return
        if t.get('fuel:diesel') == 'no' and t.get('fuel:octane_95') == 'no' and t.get('fuel:e10') == 'no': return  # sadece LPG/CNG/şarj
        if t.get('motorcar') == 'no': return
        d = math.hypot((lat - LAT) * 111.0, (lon - LON) * 111.0 * math.cos(math.radians(LAT)))
        if d > KM: return
        brand = t.get('brand') or t.get('operator') or ''
        name = t.get('name') or brand or 'Tankstelle'
        street = ' '.join(x for x in (t.get('addr:street'), t.get('addr:housenumber')) if x)
        city = t.get('addr:city') or ''
        addr = ', '.join(x for x in (street, city) if x)
        h24 = 1 if (t.get('opening_hours') or '').strip() == '24/7' else 0
        clean = lambda s: s.replace('\t', ' ').replace('\n', ' ').strip()
        self.rows.append((clean(name), clean(brand), clean(addr), h24, round(lat, 6), round(lon, 6)))

    def node(self, n):
        if 'amenity' in n.tags:
            self.add(n.tags, n.location.lat, n.location.lon)

    def area(self, a):
        if a.tags.get('amenity') != 'fuel': return
        try:
            pts = [(n.lat, n.lon) for r in a.outer_rings() for n in r]
        except Exception:
            return
        if pts:
            self.add(a.tags, sum(p[0] for p in pts) / len(pts), sum(p[1] for p in pts) / len(pts))


def main():
    h = H()
    h.apply_file(sys.argv[1], locations=True)
    # aynı istasyon hem nokta hem alan olarak girilmişse birini at (60 m)
    out = []
    for r in sorted(h.rows, key=lambda r: (-len(r[2]), r[0])):
        if any(abs(r[4] - o[4]) < 0.0006 and abs(r[5] - o[5]) < 0.0009 for o in out): continue
        out.append(r)
    out.sort(key=lambda r: (r[4], r[5]))
    with open(sys.argv[2], 'w', encoding='utf-8') as f:
        f.write('# Benzin istasyonları, OSM (© OpenStreetMap katkıcıları, ODbL). ad\tmarka\tadres\t24saat\tlat\tlon\n')
        for r in out:
            f.write('%s\t%s\t%s\t%d\t%.6f\t%.6f\n' % r)
    print(len(h.rows), '->', len(out), file=sys.stderr)


if __name__ == '__main__':
    main()
