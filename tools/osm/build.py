import pickle, struct, math
ways,cams=pickle.load(open('roads.pkl','rb'))
def dp(pts,tol):
    if len(pts)<3: return pts
    lat0=math.radians(pts[0][0]); kx=111320*math.cos(lat0); ky=110540
    xy=[(p[1]*kx,p[0]*ky) for p in pts]
    keep=[False]*len(pts); keep[0]=keep[-1]=True
    st=[(0,len(pts)-1)]
    while st:
        a,b=st.pop(); ax,ay=xy[a]; bx,by=xy[b]; dx,dy=bx-ax,by-ay; L=dx*dx+dy*dy
        md=-1; mi=-1
        for i in range(a+1,b):
            px,py=xy[i]
            if L==0: dd=math.hypot(px-ax,py-ay)
            else:
                u=max(0,min(1,((px-ax)*dx+(py-ay)*dy)/L)); dd=math.hypot(px-(ax+u*dx),py-(ay+u*dy))
            if dd>md: md,mi=dd,i
        if md>tol:
            keep[mi]=True; st.append((a,mi)); st.append((mi,b))
    return [p for p,k in zip(pts,keep) if k]
strings={}; slist=[]
def sid(s):
    if not s: return -1
    if s not in strings: strings[s]=len(slist); slist.append(s)
    return strings[s]
W=[]; nodes=[]; chunks=[]
CH=16
for (t,fw,bw,ow,tun,ref,name,cond,pts) in ways:
    p=dp(pts,4.0)
    wi=len(W); W.append(struct.pack('<BBBBiii',t,fw,bw,(ow&3)|(tun<<2),sid(ref),sid(name),sid(cond)))
    start=len(nodes)
    for la,lo in p: nodes.append((round(la*1e6),round(lo*1e6)))
    i=0
    while i<len(p)-1:
        n=min(CH,len(p)-i)
        chunks.append((wi,start+i,n)); i+=n-1
minLat=min(n[0] for n in nodes)/1e6-0.01; minLon=min(n[1] for n in nodes)/1e6-0.01
maxLat=max(n[0] for n in nodes)/1e6+0.01; maxLon=max(n[1] for n in nodes)/1e6+0.01
CL,CO=0.01,0.015
R=int((maxLat-minLat)/CL)+1; C=int((maxLon-minLon)/CO)+1
cells=[[] for _ in range(R*C)]
for ci,(wi,s,n) in enumerate(chunks):
    la=[nodes[s+k][0]/1e6 for k in range(n)]; lo=[nodes[s+k][1]/1e6 for k in range(n)]
    r0=int((min(la)-minLat)/CL); r1=int((max(la)-minLat)/CL); c0=int((min(lo)-minLon)/CO); c1=int((max(lo)-minLon)/CO)
    for r in range(r0,r1+1):
        for c in range(c0,c1+1): cells[r*C+c].append(ci)
def dirval(d):
    d=d.strip().lower()
    if d in ('forward',): return -2
    if d in ('backward',): return -3
    try: return int(float(d))%360
    except: return -1
blob=b''; soff=[0]
for s in slist:
    b=s.encode('utf-8'); blob+=b; soff.append(len(blob))
sec={}
body=bytearray()
def add(name,data):
    sec[name]=len(body); body.extend(data)
add('ways',b''.join(W))
add('nodes',b''.join(struct.pack('<ii',a,b) for a,b in nodes))
add('chunks',b''.join(struct.pack('<iiH2x',*c) for c in chunks))
off=[0]
for c in cells: off.append(off[-1]+len(c))
add('celloff',b''.join(struct.pack('<i',o) for o in off))
add('celllist',b''.join(struct.pack('<i',x) for c in cells for x in c))
add('stroff',b''.join(struct.pack('<i',o) for o in soff))
add('strblob',blob)
add('cams',b''.join(struct.pack('<iiBxh',round(a*1e6),round(b*1e6),sp,dirval(dr)) for a,b,sp,dr in cams))
names=['ways','nodes','chunks','celloff','celllist','stroff','strblob','cams']
HDR=4+4+16+8+20+4*len(names)
hdr=b'RXR1'+struct.pack('<i',1)+struct.pack('<ffff',minLat,minLon,CL,CO)+struct.pack('<ii',R,C)+struct.pack('<iiiii',len(W),len(nodes),len(chunks),len(slist),len(cams))+b''.join(struct.pack('<i',HDR+sec[n]) for n in names)
assert len(hdr)==HDR
open('/tmp/osm/roads_oberbayern.bin','wb').write(hdr+body)
print('ways',len(W),'nodes',len(nodes),'chunks',len(chunks),'cells',R,C,'strings',len(slist),'size MB',round((len(hdr)+len(body))/1e6,1))
