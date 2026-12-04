import json, struct, math, collections, re, sys
d=json.load(open('raw.json'))
places=d['places']; addr=d['addr']; streets=d['streets']
# yer adı ızgarası (en yakın yer bulmak için), mahalleleri (suburb) ayrı tut
G=0.05
grid=collections.defaultdict(list)
for nm,typ,pc,la,lo in places:
    if typ in ('city','town','village'):
        grid[(int(la/G),int(lo/G))].append((nm,la,lo))
def nearest(la,lo):
    best=None;bd=1e9
    gi,gj=int(la/G),int(lo/G)
    for r in range(0,4):
        for i in range(gi-r,gi+r+1):
            for j in range(gj-r,gj+r+1):
                for nm,a,b in grid.get((i,j),()):
                    dd=(a-la)**2+((b-lo)*0.66)**2
                    if dd<bd: bd=dd;best=nm
        if best and r>=1: break
    return best or ''
# 1) adreslerden sokak grupları
grp=collections.defaultdict(list)
for st,hn,pc,city,la,lo in addr:
    key=(st, pc or city)
    grp[key].append((hn,pc,city,la,lo))
entries=[]
byname=collections.defaultdict(list)
for (st,k),L in grp.items():
    la=sum(x[3] for x in L)/len(L); lo=sum(x[4] for x in L)/len(L)
    pcs=collections.Counter(x[1] for x in L if x[1]); cities=collections.Counter(x[2] for x in L if x[2])
    pc=pcs.most_common(1)[0][0] if pcs else ''
    city=cities.most_common(1)[0][0] if cities else nearest(la,lo)
    hns={}
    for hn,_,_,a,b in L: hns.setdefault(hn,(a,b))
    def hk(h):
        m=re.match(r'(\d+)(.*)',h); return (int(m.group(1)) if m else 99999, h)
    hl=sorted(hns.items(), key=lambda kv: hk(kv[0]))
    entries.append([0,st,city,pc,la,lo,hl])
    byname[st].append((la,lo))
# 2) adressiz sokaklar: aynı adlı parçaları 1,5 km içinde kümele
n2=0
for nm,segs in streets.items():
    clusters=[]
    for la,lo in segs:
        for c in clusters:
            if abs(c[0]-la)<0.014 and abs(c[1]-lo)<0.02:
                c[2].append((la,lo)); break
        else: clusters.append([la,lo,[(la,lo)]])
    for c in clusters:
        la=sum(p[0] for p in c[2])/len(c[2]); lo=sum(p[1] for p in c[2])/len(c[2])
        if any(abs(a-la)<0.014 and abs(b-lo)<0.02 for a,b in byname.get(nm,())): continue
        entries.append([1,nm,nearest(la,lo),'',la,lo,[]]); n2+=1
# 3) yer adları
for nm,typ,pc,la,lo in places:
    entries.append([2,nm,'' if typ!='suburb' else nearest(la,lo),pc,la,lo,[]])
entries.sort(key=lambda e:(e[1].lower(),e[2]))
# yaz
out=bytearray(); hn=bytearray()
def U(s):
    b=s.encode('utf-8')[:65000]; return struct.pack('>H',len(b))+b
body=bytearray()
for t,nm,city,pc,la,lo,hl in entries:
    body+=struct.pack('>B',t)+U(nm)+U(city)+U(pc)+struct.pack('>iiiH',round(la*1e6),round(lo*1e6),len(hn),min(len(hl),65535))
    for h,(a,b) in hl[:65535]:
        hn+=U(h)+struct.pack('>ii',round(a*1e6),round(b*1e6))
f=b'RXA1'+struct.pack('>ii',len(entries),len(body))+bytes(body)+bytes(hn)
open(sys.argv[1],'wb').write(f)
print('kayıt',len(entries),'adressiz sokak',n2,'numara',sum(len(e[6]) for e in entries),'boyut MB',round(len(f)/1e6,1))
