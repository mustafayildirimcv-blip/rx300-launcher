import osmium, sys, json, collections
AMENITIES={'restaurant','fast_food','cafe','fuel','parking','hospital','pharmacy','bank','cinema','charging_station','car_wash','biergarten'}
SHOPS={'supermarket','mall','convenience','bakery','department_store','hardware','doityourself','chemist'}
TOURISM={'hotel','attraction','museum','viewpoint','theme_park'}
LEISURE={'park','fitness_centre','sports_centre','swimming_pool'}
class H(osmium.SimpleHandler):
    def __init__(s):
        super().__init__(); s.addr=[]; s.streets=collections.defaultdict(list); s.places=[]; s.pois=[]
    def _addr(s, tags, lat, lon):
        hn=tags.get('addr:housenumber'); st=tags.get('addr:street') or tags.get('addr:place')
        if hn and st:
            s.addr.append((st, hn, tags.get('addr:postcode',''), tags.get('addr:city',''), lat, lon))
    def _poi(s, t, lat, lon):
        nm=t.get('name')
        if not nm: return
        if (t.get('amenity') in AMENITIES or t.get('shop') in SHOPS or
            t.get('tourism') in TOURISM or t.get('leisure') in LEISURE):
            s.pois.append((nm, t.get('addr:city',''), t.get('addr:postcode',''), lat, lon))
    def node(s, n):
        t=n.tags
        if not n.location.valid(): return
        if 'addr:housenumber' in t: s._addr(t, n.location.lat, n.location.lon)
        s._poi(t, n.location.lat, n.location.lon)
        p=t.get('place')
        if p in ('city','town','village','suburb','hamlet') and 'name' in t:
            s.places.append((t['name'], p, t.get('postal_code',''), n.location.lat, n.location.lon))
    def way(s, w):
        t=w.tags
        hw=t.get('highway'); hn='addr:housenumber' in t
        is_poi = bool(t.get('name') and (t.get('amenity') in AMENITIES or t.get('shop') in SHOPS or t.get('tourism') in TOURISM or t.get('leisure') in LEISURE))
        if not hw and not hn and not is_poi: return
        try:
            pts=[(nd.lat, nd.lon) for nd in w.nodes if nd.location.valid()]
        except Exception: return
        if not pts: return
        lat=sum(p[0] for p in pts)/len(pts); lon=sum(p[1] for p in pts)/len(pts)
        if hn: s._addr(t, lat, lon)
        if is_poi: s._poi(t, lat, lon)
        if hw in ('motorway','trunk','primary','secondary','tertiary','unclassified','residential','living_street','pedestrian','service','road') and 'name' in t:
            m=pts[len(pts)//2]
            s.streets[t['name']].append((m[0], m[1]))
h=H()
h.apply_file(sys.argv[1], locations=True, idx='flex_mem')
json.dump({'addr':h.addr,'streets':{k:v for k,v in h.streets.items()},'places':h.places,'pois':h.pois}, open(sys.argv[2],'w'))
print(len(h.addr), len(h.streets), len(h.places), len(h.pois))
