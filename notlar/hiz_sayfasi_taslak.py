from PIL import Image, ImageDraw, ImageFont, ImageFilter, ImageChops
import math
S=2; W,H=1280,720
RF="/usr/share/fonts/truetype/google-fonts/ofl/roboto/Roboto[wdth,wght].ttf"
def rob(px,w=400,wd=100):
    f=ImageFont.truetype(RF,int(px*S)); f.set_variation_by_axes([w,wd]); return f
P=lambda x,y:(int(x*S),int(y*S)); B=lambda a,b,c,d_:[int(a*S),int(b*S),int(c*S),int(d_*S)]
BG=(8,10,14); TXT=(236,240,246); DIM=(120,128,142); LINE=(40,46,56); ACC=(120,170,255)
src=Image.open('/mnt/user-data/uploads/platform-tools/v28.png').convert('RGB')
img=Image.new("RGB",(W*S,H*S),BG); d=ImageDraw.Draw(img)
# hafif radyal zemin
l=Image.new("RGB",img.size,(0,0,0)); ImageDraw.Draw(l).ellipse(B(640-420,384-360,640+420,384+360),fill=(26,34,52))
img=ImageChops.add(img,l.filter(ImageFilter.GaussianBlur(120*S))); d=ImageDraw.Draw(img)
bar=src.crop((0,0,1280,48)).resize((W*S,48*S),Image.LANCZOS); px=bar.load()
for y in range(bar.size[1]):
    for x in range(bar.size[0]):
        r,g,b=px[x,y]
        if r<40 and g<40 and b<45: px[x,y]=BG
img.paste(bar,(0,0)); d=ImageDraw.Draw(img)
def t(x,y,s,f,c=TXT,a="la"): d.text(P(x,y),s,font=f,fill=c,anchor=a)
cx,cy,R=640,400,262
V=87; VMAX=220; LIMIT=100
A0,SW=135,270
ang=lambda v: A0+SW*v/VMAX
def col(v):
    # 0-limit: mavi→beyaz, limit üstü: kehribar→kırmızı
    if v<=LIMIT:
        u=v/LIMIT; return (int(70+150*u),int(140+90*u),int(255-20*u))
    u=min(1,(v-LIMIT)/40); return (int(255),int(200-150*u),int(80-60*u))
# dış ince halka
d.arc(B(cx-R-14,cy-R-14,cx+R+14,cy+R+14),A0,A0+SW,fill=(34,40,50),width=1*S)
# kademe çizgileri
for v in range(0,VMAX+1,2):
    a=math.radians(ang(v))
    maj=v%20==0; mid=v%10==0
    r1=R; r2=R-(22 if maj else (13 if mid else 7))
    c=(200,206,216) if maj else ((110,118,132) if mid else (60,66,78))
    if v>LIMIT: c=(min(255,c[0]+40),int(c[1]*0.75),int(c[2]*0.6)) if maj or mid else (80,58,50)
    d.line([P(cx+math.cos(a)*r1,cy+math.sin(a)*r1),P(cx+math.cos(a)*r2,cy+math.sin(a)*r2)],fill=c,width=(3 if maj else 2 if mid else 1)*S)
    if maj:
        rr=R-48; t(cx+math.cos(a)*rr,cy+math.sin(a)*rr,str(v),rob(17,300),(200,206,216) if v<=LIMIT else (240,150,120),"mm")
# ilerleme yayı (iç)
Ri=R+8; n=int(V)
for i in range(n):
    a0=ang(i); d.arc(B(cx-Ri,cy-Ri,cx+Ri,cy+Ri),a0,a0+SW/VMAX+0.3,fill=col(i),width=4*S)
# parıltı uç
a=math.radians(ang(V)); hx,hy=cx+math.cos(a)*Ri,cy+math.sin(a)*Ri
l=Image.new("RGB",img.size,(0,0,0)); ImageDraw.Draw(l).ellipse(B(hx-26,hy-26,hx+26,hy+26),fill=col(V))
img=ImageChops.add(img,l.filter(ImageFilter.GaussianBlur(14*S))); d=ImageDraw.Draw(img)
d.ellipse(B(hx-6,hy-6,hx+6,hy+6),fill=(255,255,255))
# ibre: ince, merkezden çevreye
d.line([P(cx+math.cos(a)*40,cy+math.sin(a)*40),P(cx+math.cos(a)*(R-6),cy+math.sin(a)*(R-6))],fill=(255,255,255),width=2*S)
# hız sınırı işareti (sınır noktasında küçük üçgen)
la=math.radians(ang(LIMIT))
lx,ly=cx+math.cos(la)*(R+26),cy+math.sin(la)*(R+26)
d.ellipse(B(lx-5,ly-5,lx+5,ly+5),fill=(229,57,43))
# merkez cam daire
d.ellipse(B(cx-128,cy-128,cx+128,cy+128),fill=(12,15,21),outline=(40,46,58),width=S)
t(cx,cy+18,str(V),rob(118,200),TXT,"ms")
t(cx,cy+52,"km/sa",rob(17,400),DIM,"ms")
t(cx,cy-82,"GERÇEK HIZ · GPS",rob(11,600),DIM,"ms")
t(cx,cy+92,"gösterge ≈ 91",rob(13,400),(150,158,172),"ms")
# alt: vites/bilgi şeridi
t(cx,cy+R-8,"0",rob(1),BG)
# sol panel: hız sınırı levhası
sx,sy=160,330
d.ellipse(B(sx-62,sy-62,sx+62,sy+62),fill=(250,250,250)); d.ellipse(B(sx-62,sy-62,sx+62,sy+62),outline=(210,40,34),width=12*S)
t(sx,sy+2,"100",rob(46,700,85),(20,20,20),"mm")
t(sx,sy+90,"HIZ SINIRI",rob(12,600),DIM,"mm")
t(sx,sy+112,"A9 · München",rob(14,400),(170,176,188),"mm")
# sağ panel: yolculuk bilgisi
rx=1120
for i,(lab,val,unit) in enumerate([("ORTALAMA","64","km/sa"),("EN YÜKSEK","132","km/sa"),("SÜRE","24","dk"),("MESAFE","25,6","km")]):
    y=210+i*86
    t(rx,y,lab,rob(11,600),DIM,"mm"); t(rx,y+34,val,rob(32,300),TXT,"mm"); t(rx,y+60,unit,rob(12,400),DIM,"mm")
# yön ve rakım (üst)
t(cx,64,"KUZEYDOĞU  ·  487 m",rob(13,500),DIM,"ma")
# sayfa noktaları
for i in range(2):
    x=630+i*20; d.ellipse(B(x-4,700,x+4,708),fill=ACC if i==1 else (60,66,78))
t(30,704,"‹ harita",rob(13,400),DIM,"lm")
img.resize((W,H),Image.LANCZOS).save("/mnt/user-data/outputs/rx300_hiz_sayfasi.png")
