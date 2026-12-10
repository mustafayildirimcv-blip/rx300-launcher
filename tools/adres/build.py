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
# 4) POI'ler (restoran, market, benzinlik, otel, hastane, vb.)
seen_poi=collections.defaultdict(list)
for nm,city,pc,la,lo in d.get('pois',()):
    c_nm = city or nearest(la,lo)
    k = (nm.lower(), c_nm.lower())
    if any(abs(a-la)<0.002 and abs(b-lo)<0.003 for a,b in seen_poi[k]): continue
    seen_poi[k].append((la,lo))
    entries.append([2,nm,c_nm,pc,la,lo,[]])
entries.sort(key=lambda e:(e[1].lower(),e[2]))
# yaz (RXA2): normalize edilmiş arama anahtarları önceden hesaplanır, Java tarafında dize üretimi yok
MAP={'ß':'ss','ä':'a','á':'a','à':'a','â':'a','ö':'o','ó':'o','ò':'o','ô':'o','ü':'u','ú':'u','ù':'u','û':'u','é':'e','è':'e','ê':'e','ı':'i','í':'i','î':'i','ş':'s','ç':'c','ğ':'g'}
def norm(s):
    # AddressIndex.norm ile birebir aynı olmalı (testte karşılaştırılıyor)
    out=[]; sp=True
    for ch in s:
        c=ch.lower() if len(ch.lower())==1 else ch
        if 'a'<=c<='z' or '0'<=c<='9': out.append(c); sp=False
        elif c in MAP:
            r=MAP[c]
            out.append(r); sp=False
        else:
            if not sp: out.append(' ')
            sp=True
    o=''.join(out).strip()
    o=o.replace('ae','a').replace('oe','o').replace('ue','u')
    while 'ss' in o: o=o.replace('ss','s')
    while 'strase' in o: o=o.replace('strase','str',1)
    return o
n=len(entries)
typ=bytearray(); la=[];lo=[];ho=[];hc=[];ko=[];do=[]
keys=bytearray(); disp=bytearray(); hn=bytearray()
def U(s):
    b=s.encode('utf-8')[:65000]; return struct.pack('>H',len(b))+b
for t,nm,city,pc,a,b,hl in entries:
    typ.append(t); la.append(round(a*1e6)); lo.append(round(b*1e6)); ho.append(len(hn)); hc.append(min(len(hl),65535))
    ko.append(len(keys)); keys+=(' %s | %s %s \n'%(norm(nm),norm(city),pc)).encode('ascii')
    do.append(len(disp)); disp+=(nm+'\0'+city+'\0'+pc+'\0').encode('utf-8')
    for h,(x,y) in hl[:65535]:
        hn+=U(h)+struct.pack('>ii',round(x*1e6),round(y*1e6))
ko.append(len(keys))
hdr=b'RXA2'+struct.pack('>iiii',n,len(keys),len(disp),len(hn))
body=bytes(typ)+struct.pack('>%di'%n,*la)+struct.pack('>%di'%n,*lo)+struct.pack('>%di'%n,*ho)+struct.pack('>%dH'%n,*hc)+struct.pack('>%di'%(n+1),*ko)+struct.pack('>%di'%n,*do)
f=hdr+body+bytes(keys)+bytes(disp)+bytes(hn)
open(sys.argv[1],'wb').write(f)
print('kayıt',n,'boyut MB',round(len(f)/1e6,1),'anahtar MB',round(len(keys)/1e6,1))
