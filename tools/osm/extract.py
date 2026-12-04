import osmium, sys, json, pickle, time
HW={'motorway':1,'motorway_link':2,'trunk':3,'trunk_link':4,'primary':5,'primary_link':6,'secondary':7,'secondary_link':8,
    'tertiary':9,'tertiary_link':10,'unclassified':11,'residential':12,'living_street':13,'road':14,'service':15}
def speed(v):
    if v is None: return 0
    v=v.strip().lower()
    table={'none':255,'de:motorway':255,'de:urban':50,'de:rural':100,'de:living_street':7,'walk':7,'de:bicycle_road':30,'de:zone30':30,'de:zone:30':30,'de:zone20':20}
    if v in table: return table[v]
    num=''
    for ch in v:
        if ch.isdigit(): num+=ch
        elif num: break
    if not num: return 0
    n=int(num)
    if 'mph' in v: n=round(n*1.609)
    return max(1,min(254,n))
class H(osmium.SimpleHandler):
    def __init__(s):
        super().__init__(); s.ways=[]; s.cams=[]
    def node(s,n):
        if n.tags.get('highway')=='speed_camera':
            s.cams.append((n.location.lat,n.location.lon,speed(n.tags.get('maxspeed')),n.tags.get('direction','')))
    def way(s,w):
        hw=w.tags.get('highway')
        if hw not in HW: return
        if hw=='service' and w.tags.get('service') in ('parking_aisle','driveway','drive-through','emergency_access'): return
        if w.tags.get('access') in ('no','private') and hw=='service': return
        try:
            pts=[(n.location.lat,n.location.lon) for n in w.nodes]
        except osmium.InvalidLocationError:
            return
        if len(pts)<2: return
        t=w.tags
        ms=speed(t.get('maxspeed')); fw=speed(t.get('maxspeed:forward')) or ms; bw=speed(t.get('maxspeed:backward')) or ms
        if t.get('maxspeed:type') and not ms:
            fw=bw=speed(t.get('maxspeed:type'))
        if not ms and t.get('zone:maxspeed'): fw=bw=speed(t.get('zone:maxspeed'))
        oneway=1 if t.get('oneway') in ('yes','1','true') or hw in ('motorway','motorway_link') or t.get('junction')=='roundabout' else (2 if t.get('oneway')=='-1' else 0)
        tunnel=1 if t.get('tunnel') in ('yes','building_passage') else 0
        cond=t.get('maxspeed:conditional') or t.get('maxspeed:forward:conditional') or ''
        s.ways.append((HW[hw],fw,bw,oneway,tunnel,t.get('ref',''),t.get('name',''),cond,pts))
t0=time.time()
h=H(); h.apply_file(sys.argv[1],locations=True,idx='flex_mem')
print('ways',len(h.ways),'cams',len(h.cams),'nodes',sum(len(w[8]) for w in h.ways),'sec',int(time.time()-t0))
pickle.dump((h.ways,h.cams),open('roads.pkl','wb'))
