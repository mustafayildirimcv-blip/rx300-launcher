from PIL import Image, ImageDraw, ImageFont
RB="/usr/share/fonts/truetype/google-fonts/ofl/roboto/Roboto[wdth,wght].ttf"
def F(size,w):
    f=ImageFont.truetype(RB,size); f.set_variation_by_axes([100,w]); return f
BG=(13,12,10); TILE=(21,19,15); GOLD=(201,168,92); DIM=(110,96,63); TEXT=(237,227,204)
W,H=1024,600
def spaced(d,xy,s,f,fill,sp):
    x,y=xy
    for ch in s:
        d.text((x,y),ch,font=f,fill=fill); x+=d.textlength(ch,font=f)+sp
def status(d):
    d.text((W-130,6),"17:20",font=F(16,400),fill=(150,140,120))
def main(fn, pressed=None):
    im=Image.new("RGB",(W,H),BG); d=ImageDraw.Draw(im); status(d)
    d.text((48,92),"17:20",font=F(104*4//3,100),fill=TEXT)
    spaced(d,(52,262),"Çarşamba, 25 Kasım",F(32,300),GOLD,2.5)
    d.line([(50,322),(190,322)],fill=DIM,width=1)
    names=["ZLink","Radyo","Müzik","Telefon","Araç","Uygulamalar"]
    x0,x1=44,W-44; n=6; m=7; tw=((x1-x0)-0)/n
    y0,y1=384,508
    for i,nm in enumerate(names):
        a=x0+i*tw+m; b=x0+(i+1)*tw-m
        p = (i==pressed)
        d.rounded_rectangle([a,y0,b,y1],radius=16,fill=(43,37,23) if p else TILE,outline=GOLD if p else DIM,width=2 if p else 1)
        f=F(28 if len(nm)<9 else 22,300)
        tw2=d.textlength(nm,font=f)+len(nm)*1.2
        spaced(d,((a+b)/2-tw2/2,(y0+y1)/2-17),nm,f,GOLD,1.2)
    spaced(d,(52,540),"RX 300",F(17,300),DIM,8)
    im.save(fn)
def drawer(fn):
    im=Image.new("RGB",(W,H),BG); d=ImageDraw.Draw(im); status(d)
    spaced(d,(44,34),"‹  Uygulamalar",F(29,300),GOLD,2.4)
    apps=["Araç ayarları","Ayarlar","Bluetooth","Dosyalar","Kamera","Müzik","Radyo","Telefon","Video","ZLink","com.ceyhan.sets","PDF Görüntüleyici"]
    cols=4; x0,x1=40,W-40; gap=12; cw=(x1-x0-gap*3)/cols; ch=74; y=92
    for i,a in enumerate(apps):
        r,c=divmod(i,cols); X=x0+c*(cw+gap); Y=y+r*(ch+gap)
        d.rounded_rectangle([X,Y,X+cw,Y+ch],radius=12,fill=TILE,outline=(42,38,28),width=1)
        f=F(22,300); t=a; 
        while d.textlength(t,font=f)>cw-20: t=t[:-2]
        if t!=a: t=t[:-1]+"…"
        tw=d.textlength(t,font=f); d.text((X+cw/2-tw/2,Y+ch/2-14),t,font=f,fill=TEXT)
    im.save(fn)
def assign(fn):
    main("_tmp.png",pressed=1)
    im=Image.open("_tmp.png").convert("RGBA")
    ov=Image.new("RGBA",(W,H),(0,0,0,150)); im=Image.alpha_composite(im,ov); d=ImageDraw.Draw(im)
    a,b,c,e=262,90,762,520
    d.rounded_rectangle([a,b,c,e],radius=10,fill=(40,40,40,255))
    d.text((a+28,b+24),"Radyo düğmesine uygulama seç",font=F(24,500),fill=(240,240,240))
    for i,t in enumerate(["Araç ayarları","Bluetooth","Dosyalar","Müzik","Radyo","Telefon","Video","ZLink"]):
        d.text((a+28,b+80+i*38),t,font=F(21,400),fill=(220,220,220))
    d.text((c-220,e-44),"VARSAYILANA DÖN",font=F(18,500),fill=(128,203,196))
    im.convert("RGB").save(fn)
main("1_ana_ekran.png"); drawer("2_uygulamalar.png"); assign("3_dugme_atama.png")
import os; os.remove("_tmp.png")
