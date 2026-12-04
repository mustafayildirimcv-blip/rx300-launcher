import struct, math, mmap
f=open('roads_oberbayern.bin','rb'); m=mmap.mmap(f.fileno(),0,access=mmap.ACCESS_READ)
minLat,minLon,CL,CO=struct.unpack_from('<ffff',m,8); R,C=struct.unpack_from('<ii',m,24)
nW,nN,nC,nS,nCam=struct.unpack_from('<iiiii',m,32)
offs=struct.unpack_from('<8i',m,52); O=dict(zip(['ways','nodes','chunks','celloff','celllist','stroff','strblob','cams'],offs))
def s(i):
    if i<0: return ''
    a,b=struct.unpack_from('<ii',m,O['stroff']+4*i); return m[O['strblob']+a:O['strblob']+b].decode()
def way(i): return struct.unpack_from('<BBBBiii',m,O['ways']+16*i)
def node(i): a,b=struct.unpack_from('<ii',m,O['nodes']+8*i); return a/1e6,b/1e6
def near(lat,lon,heading=None):
    r=int((lat-minLat)/CL); c=int((lon-minLon)/CO)
    kx=111320*math.cos(math.radians(lat)); ky=110540
    best=None
    for rr in (r-1,r,r+1):
        for cc in (c-1,c,c+1):
            if not(0<=rr<R and 0<=cc<C): continue
            a,b=struct.unpack_from('<ii',m,O['celloff']+4*(rr*C+cc))
            for k in range(a,b):
                ci=struct.unpack_from('<i',m,O['celllist']+4*k)[0]
                wi,st,n=struct.unpack_from('<iiH',m,O['chunks']+12*ci)
                for j in range(n-1):
                    la1,lo1=node(st+j); la2,lo2=node(st+j+1)
                    ax,ay=(lo1-lon)*kx,(la1-lat)*ky; bx,by=(lo2-lon)*kx,(la2-lat)*ky
                    dx,dy=bx-ax,by-ay; L=dx*dx+dy*dy
                    u=0 if L==0 else max(0,min(1,-(ax*dx+ay*dy)/L))
                    dd=math.hypot(ax+u*dx,ay+u*dy)
                    if heading is not None and L>0:
                        brg=math.degrees(math.atan2(dx,dy))%360; diff=abs((brg-heading+180)%360-180)
                        diff=min(diff,180-diff); dd+=diff*0.5
                    if best is None or dd<best[0]: best=(dd,wi)
    if not best: return None
    t,fw,bw,fl,ref,name,cond=way(best[1])
    return round(best[0]),t,fw,bw,s(ref),s(name),s(cond)
for nm,la,lo,h in [("Leopoldstr",48.1592,11.5858,0),("A9 Fröttmaning",48.2160,11.6155,None),("Mittlerer Ring Petuel",48.1765,11.5710,None),("Dachau Zentrum",48.2600,11.4340,None)]:
    print(nm,near(la,lo,h))
