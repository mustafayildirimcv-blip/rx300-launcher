import osmium, sys, json, collections
class H(osmium.SimpleHandler):
    def __init__(s):
        super().__init__(); s.addr=[]; s.streets=collections.defaultdict(list); s.places=[]
    def _addr(s, tags, lat, lon):
        hn=tags.get('addr:housenumber'); st=tags.get('addr:street') or tags.get('addr:place')
        if hn and st:
            s.addr.append((st, hn, tags.get('addr:postcode',''), tags.get('addr:city',''), lat, lon))
    def node(s, n):
        t=n.tags
        if not n.location.valid(): return
        if 'addr:housenumber' in t: s._addr(t, n.location.lat, n.location.lon)
        p=t.get('place')
        if p in ('city','town','village','suburb','hamlet') and 'name' in t:
            s.places.append((t['name'], p, t.get('postal_code',''), n.location.lat, n.location.lon))
    def way(s, w):
        t=w.tags
        hw=t.get('highway'); hn='addr:housenumber' in t
        if not hw and not hn: return
        try:
            pts=[(nd.lat, nd.lon) for nd in w.nodes if nd.location.valid()]
        except Exception: return
        if not pts: return
        lat=sum(p[0] for p in pts)/len(pts); lon=sum(p[1] for p in pts)/len(pts)
        if hn: s._addr(t, lat, lon)
        if hw in ('motorway','trunk','primary','secondary','tertiary','unclassified','residential','living_street','pedestrian','service','road') and 'name' in t:
            m=pts[len(pts)//2]
            s.streets[t['name']].append((m[0], m[1]))
h=H()
h.apply_file(sys.argv[1], locations=True, idx='flex_mem')
json.dump({'addr':h.addr,'streets':{k:v for k,v in h.streets.items()},'places':h.places}, open(sys.argv[2],'w'))
print(len(h.addr), len(h.streets), len(h.places))
