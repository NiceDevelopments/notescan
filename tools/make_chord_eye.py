"""Kleines neuronales Netz für Akkordsymbole erzeugen (ChordEye in ChordLook.kt): Welcher Buchstabe steht da, und folgt ein ♭ oder ♯?
Trainiert nur mit künstlich gesetzten Akkorden: rund 50 Textschriften, ♭/♯ aus Text- und Notenschriften, verkleinert, gedreht, unscharf,
verrauscht, mit Bleistiftstrichen in der Nähe. Ergebnis: app/src/main/assets/chords.bin.
Aufruf (etwa 6 Minuten): python tools/make_chord_eye.py   – braucht numpy, opencv, Pillow, fontTools, verovio und die Windows-Schriften.
`norm` muss genau so rechnen wie ChordEye.patch."""
import os
import random
import re
import struct
import sys
from multiprocessing import Pool

os.environ.setdefault("OPENBLAS_NUM_THREADS", "8")
import cv2
import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOTDIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__))).replace("\\", "/")


ROWS,COLS,CAP=24,36,16
def norm(g,l,t,b,r_=None,stay=False):
    """Ausschnitt auf Schriftgröße gebracht: Akkordbuchstabe links, was dahinter steht rechts. None, wenn kein Buchstabe zu sehen ist"""
    H,W=g.shape; h=b-t
    if h<6: return None
    ax,ay=max(0,int(l-1.1*h)),max(0,int(t-.4*h)); bx,by=min(W,int(l+2.6*h)+1),min(H,int(b+.4*h)+1)
    r=g[ay:by,ax:bx].astype(np.float32)
    if r.shape[0]<6 or r.shape[1]<8: return None
    core=g[max(0,int(t)):int(b)+1,max(0,int(l-.3*h)):min(W,int(l+.9*h)+1)]
    paper=float(np.percentile(r,75)); ink=float(np.percentile(core,4))
    if paper-ink<18: return None
    v=np.clip(((paper-r)/(paper-ink)-.1)/.9,0,1)
    rt,rb=max(0,int(t)-ay),min(r.shape[0],int(b)+1-ay)
    # linker Rand des Buchstabens
    a,e=max(0,int(l-(.08 if stay else .3)*h)-ax),max(1,int(l+.4*h)-ax)
    col=np.flatnonzero(v[rt:rb,a:e].max(axis=0)>.5)
    if not len(col): return None
    x0=a+int(col[0])
    # der Kasten der Texterkennung beginnt manchmal mitten im Buchstaben: nach links, solange Tinte kommt
    full=v[rt:rb].max(axis=0)>.4; lim=max(0,int(l-.9*h)-ax)
    # sehr schmaler Kasten: oft nur das Zeichen hinter dem Buchstaben, dann auch über die kleine Lücke davor
    hop=int(.2*h) if r_ is not None and r_-l<.45*h else 0
    while x0>lim and not stay:
        n=next((k for k in range(1,hop+2) if x0-k>=lim and full[x0-k]),0)
        if not n: break
        x0-=n
    # Höhe des Buchstabens
    row=v[:,x0:x0+max(3,int(.55*h))].max(axis=1)>.45
    c=(rt+rb)//2; near=[y for y in range(len(row)) if row[y]]
    if not near: return None
    y=min(near,key=lambda q:abs(q-c)); y0=y1=y
    while y0>0 and row[y0-1]: y0-=1
    while y1<len(row)-1 and row[y1+1]: y1+=1
    cap=y1-y0+1.
    if not .5*h<=cap<=1.3*h: y0,cap=rt+.1*h,.8*h
    s=cap/CAP; ys=y0+(np.arange(ROWS*3)+.5)/3*s-4*s-.5; xs=x0+(np.arange(COLS*3)+.5)/3*s-2*s-.5
    yy=np.clip(ys,0,v.shape[0]-1.001); xx=np.clip(xs,0,v.shape[1]-1.001)
    i=yy.astype(int); j=xx.astype(int); fy=(yy-i)[:,None]; fx=(xx-j)[None]
    w=v[i][:,j]*(1-fy)*(1-fx)+v[i+1][:,j]*fy*(1-fx)+v[i][:,j+1]*(1-fy)*fx+v[i+1][:,j+1]*fy*fx
    w[(ys<-1)|(ys>v.shape[0])]=0; w[:,(xs<-1)|(xs>v.shape[1])]=0
    return w.reshape(ROWS,3,COLS,3).mean(axis=(1,3)).astype(np.float32)


def svgs():
    """♭ und ♯ der Notenschriften, die verovio nur als Umrisse mitbringt."""
    try:
        import verovio
        from fontTools.pens.recordingPen import RecordingPen
        from fontTools.svgLib.path import parse_path
    except ImportError:
        print("ohne verovio/fontTools: weniger ♭-Formen")
        return []
    def draw(font, code):
        p = RecordingPen()
        parse_path(re.search(r' d="([^"]+)"', open(f"{os.path.dirname(verovio.__file__)}/data/{font}/{code}.xml").read()).group(1), p)
        parts, cur, last = [], [], None
        for op, a in p.value:
            if op == "moveTo":
                cur, last = [a[0]], a[0]
            elif op == "lineTo":
                cur.append(a[0]); last = a[0]
            elif op in ("curveTo", "qCurveTo"):
                for t in np.linspace(0, 1, 17)[1:]:
                    r = [np.array(z, float) for z in (last, *a)]
                    while len(r) > 1:
                        r = [r[i] * (1 - t) + r[i + 1] * t for i in range(len(r) - 1)]
                    cur.append(tuple(r[0]))
                last = a[-1]
            else:
                parts.append(np.array(cur)); cur = []
        every = np.concatenate(parts); lo, hi = every.min(0), every.max(0); z = 160 / (hi[1] - lo[1])
        im = np.zeros((163, int((hi[0] - lo[0]) * z) + 3), np.uint8)
        cv2.fillPoly(im, [np.round(np.stack([(c[:, 0] - lo[0]) * z + 1, (hi[1] - c[:, 1]) * z + 1], 1) * 16).astype(np.int32) for c in parts], 255, cv2.LINE_AA, 4)
        return im, 0, 0, 0
    return [(draw(f, "E260"), draw(f, "E262")) for f in ("Leipzig", "Leland", "Petaluma", "Gootville")]


W='C:/Windows/Fonts/'; U=os.path.expandvars('$LOCALAPPDATA/Microsoft/Windows/Fonts/'); APP=ROOTDIR+'/app/src/main/assets/fonts/'
TEXT="times.ttf timesbd.ttf TimesTen-Roman.otf TimesTen-Bold.otf georgia.ttf georgiab.ttf cambria.ttc BOOKOS.TTF BOOKOSB.TTF pala.ttf palab.ttf GARA.TTF GARABD.TTF CENTURY.TTF constan.ttf constanb.ttf BELL.TTF arial.ttf arialbd.ttf ARIALN.TTF ARIALNB.TTF calibri.ttf calibrib.ttf segoeui.ttf segoeuib.ttf verdana.ttf verdanab.ttf tahoma.ttf tahomabd.ttf corbel.ttf corbelb.ttf Candara.ttf Candarab.ttf bahnschrift.ttf GIL_____.TTF GILB____.TTF FRAMDCN.TTF timesi.ttf ariali.ttf segoepr.ttf comic.ttf comicbd.ttf Inkfree.ttf BRADHITC.TTF KRISTEN.TTF DejaVuSerif.ttf DejaVuSans.ttf LinLibertine_R_G.ttf GloriaHallelujah-Regular.ttf HelveticaNowText-Regular.otf Vollkorn-Regular.otf JosefinSans-VariableFont_wght.ttf TheSerif-Plain.otf MetaPlusMedium-Roman.otf AlbertusMT.otf".split()
TEXT=[p for f in TEXT for p in(W+f,U+f) if os.path.exists(p)]
SIGN=[(W+f,'♭','♯') for f in "DejaVuSans.ttf DejaVuSans-Bold.ttf DejaVuSerif.ttf DejaVuSerif-Bold.ttf LinLibertine_R_G.ttf l_10646.ttf msgothic.ttc REFSAN.TTF seguisym.ttf YuGothM.ttc DejaVuMathTeXGyre.ttf".split() if os.path.exists(W+f)]+[(U+'NotoMusic-Regular.ttf','♭','♯')]*2+[(APP+'Bravura.otf','\ue260','\ue262')]*4
SVG=svgs()
_c={}
def font(p,s):
    k=(p,s)
    if k not in _c: _c[k]=ImageFont.truetype(p,s)
    return _c[k]
S=96
_g={}
def glyph(p,ch,size=S):
    """(Bild, Versatz der Oberkante zur Grundlinie, Vorschub)"""
    k=(p,ch,size)
    if k in _g: return _g[k]
    f=font(p,size); bb=f.getbbox(ch,anchor='ls')
    if bb[2]<=bb[0] or bb[3]<=bb[1]: r=None
    else:
        im=Image.new('L',(bb[2]-bb[0]+2,bb[3]-bb[1]+2),0); ImageDraw.Draw(im).text((1-bb[0],1-bb[1]),ch,fill=255,font=f,anchor='ls')
        r=(np.array(im),bb[1]-1,bb[0]-1,f.getlength(ch))
    _g[k]=r; return r
REST=['','','','','','','m','m','m','7','7','7','m7','m7','maj7','maj7','Maj7','dim','dim7','sus4','sus2','sus','6','9','m6','add9','aug','+','°','ø','/','/','/','/','/','/','m7b5','7sus4','(','5','2','4','M7','-7','-','11','13','7b9','j7',',','.']
ROOT='ABCDEFGH'
def scene(rng,acc=None):
    """zeichnet ein Akkordsymbol; liefert Graubild, Kasten l,t,b, Grundton, Zeichen (0 keins, 1 ♭, 2 ♯)"""
    tf=rng.choice(TEXT); cap=-glyph(tf,'E')[1]
    c=np.zeros((int(cap*3.4),int(cap*8.5)),np.float32); base=int(cap*2.2); x=cap*1.2
    def put(g,x,y):
        im,top,left,_=g; X=int(round(x+left)); Y=int(round(y+top)); a,b=max(0,Y),min(c.shape[0],Y+im.shape[0]); d,e=max(0,X),min(c.shape[1],X+im.shape[1])
        if a<b and d<e: c[a:b,d:e]=np.maximum(c[a:b,d:e],im[a-Y:b-Y,d-X:e-X])
    root=rng.choice(ROOT+'BBEEAADD'); acc=rng.choice([0,0,0,0,1,1,1,1,1,2]) if acc is None else acc
    # Basston hinter dem Schrägstrich
    stay=rng.random()<.2
    if stay:
        for ch in rng.choice(['A','C','G','m','7','D','F'])+'/':
            g=glyph(tf,ch); put(g,x,base); x+=g[3]
    g=glyph(tf,root); put(g,x,base); l=x+g[2]; x+=g[3]
    rest=rng.choice(REST) if not stay else rng.choice(['','','',')'])
    if acc:
        kind=rng.random()
        if kind<.3:   # Buchstabe b bzw. #
            ch='b' if acc==1 else '#'; z=rng.choice([1,1,1,.8,.7]); g=glyph(tf,ch,int(S*z)); dy=0 if z==1 else -rng.uniform(0,.45)*cap
            put(g,x+rng.uniform(-.03,.06)*cap,base+dy); x+=g[3]
        else:
            if SVG and kind<.55: g=rng.choice(SVG)[acc-1]
            else: sp,fl,sh=rng.choice(SIGN); g=glyph(sp,fl if acc==1 else sh,S)
            # auf Größe bringen: ♭ 0,6–1,15 Versalhöhen hoch
            z=rng.uniform(.6,1.15)*(1.1 if acc==2 else 1)*cap/g[0].shape[0]; im=cv2.resize(g[0],None,fx=z*rng.uniform(.9,1.1),fy=z,interpolation=cv2.INTER_AREA)
            bottom=base+(rng.uniform(-.05,.22) if rng.random()<.7 else -rng.uniform(.05,.5))*cap
            gap=rng.uniform(-.04,.14)*cap
            put((im,-im.shape[0],0,0),x+gap,bottom); x+=gap+im.shape[1]+rng.uniform(0,.1)*cap
    sup=rng.random()<.25
    for ch in rest:
        z=.65 if sup and ch not in '/' else 1; g=glyph(tf,ch,int(S*z)); 
        if g: put(g,x,base-(.4*cap if sup and ch!='/' else 0)); x+=g[3]
    if rest=='/':
        ch=rng.choice('ABCDEFG'); g=glyph(tf,ch); put(g,x,base); x+=g[3]
    # Umgebung: Ziffern darunter, nächstes Symbol
    if rng.random()<.3:
        g=glyph(tf,rng.choice('12345'),int(S*.7)); put(g,l+rng.uniform(-.3,1)*cap,base+rng.uniform(.75,1.3)*cap)
    if rng.random()<.12:
        g=glyph(tf,rng.choice('ABCDEFGm37'),S); put(g,x+rng.uniform(.6,2)*cap,base)
    if rng.random()<.1: c[int(base+rng.uniform(.3,.9)*cap):,:][:max(1,int(.05*cap))]=255
    # Aufnahme: verkleinern, drehen, Unschärfe, Rauschen
    H=rng.choice([10,12,13,14,16,18,20,24,30]); z=H/cap
    a=rng.uniform(-3,3); m=cv2.getRotationMatrix2D((l,base-cap/2),a,1); m=np.vstack([m,[0,0,1]]); m=np.diag([z*rng.uniform(.93,1.07),z,1])@m
    pre=cv2.GaussianBlur(c,(0,0),.42/z)
    fx,fy=rng.random(),rng.random(); m[0,2]+=fx; m[1,2]+=fy
    o=cv2.warpAffine(pre,m[:2],(int(c.shape[1]*z),int(c.shape[0]*z)),flags=cv2.INTER_LINEAR)
    s=rng.choice([0,.3,.5,.8,1.1])*H/14
    if s>0: o=cv2.GaussianBlur(o,(0,0),s)
    o/=255; paper=rng.uniform(150,250); ink=paper*rng.uniform(.08,.65)
    gm=rng.uniform(.8,1.3); o=np.clip(o,0,1)**gm
    hh,ww=o.shape; gy,gx=np.mgrid[0:hh,0:ww]
    # ungleichmäßiges Licht, Papierstruktur
    light=rng.uniform(-.12,.12)*(gx/ww-.5)+rng.uniform(-.12,.12)*(gy/hh-.5)
    if rng.random()<.5: light=light+cv2.resize(np.random.default_rng(rng.getrandbits(32)).normal(0,rng.uniform(.01,.05),(max(2,hh//7),max(2,ww//7))),(ww,hh),interpolation=cv2.INTER_CUBIC)
    # Bleistiftstriche, Bögen, Kreise in der Nähe
    if rng.random()<.2:
        q=np.zeros((hh,ww),np.float32); cx,cy=(m[:2]@np.array([l+rng.uniform(-.5,2.4)*cap,base-rng.uniform(-.6,1.6)*cap,1]))
        if rng.random()<.5: cv2.ellipse(q,(int(cx*8),int(cy*8)),(int(rng.uniform(.5,3)*H*8),int(rng.uniform(.4,2.5)*H*8)),rng.uniform(0,180),rng.uniform(0,180),rng.uniform(180,360),1,max(1,int(.09*H)),cv2.LINE_AA,3)
        else: cv2.line(q,(int(cx),int(cy)),(int(cx+rng.uniform(-2,2)*H),int(cy+rng.uniform(-2,2)*H)),1,max(1,int(rng.uniform(.06,.16)*H)),cv2.LINE_AA)
        o=np.maximum(o,cv2.GaussianBlur(q,(0,0),.5+s*.7)*rng.uniform(.2,.8))
    y=paper*(1+light)-(paper-ink)*o
    y+=np.random.default_rng(rng.getrandbits(32)).normal(0,rng.choice([1,2,4,6]),y.shape)
    if rng.random()<.5:
        ok,e=cv2.imencode('.jpg',np.clip(y,0,255).astype(np.uint8),[1,rng.choice([60,75,90])]); y=cv2.imdecode(e,0)
    y=np.clip(y,0,255).astype(np.uint8)
    p=m@np.array([l,base-cap,1]); q=m@np.array([l,base,1])
    j=lambda k:rng.uniform(-k,k)*H
    return y,p[0]+(j(.06) if stay else j(.18)+(rng.uniform(0,.55)*H if rng.random()<.25 else 0)),p[1]-rng.uniform(-.05,.25)*H,q[1]+rng.uniform(-.05,.25)*H,ROOT.index(root),acc,stay
def batch(a):
    seed,n=a; rng=random.Random(seed); X=[];R=[];A=[]
    while len(X)<n:
        g,l,t,b,r,k,q=scene(rng); v=norm(g,l,t,b,None,q)
        if v is not None: X.append((np.clip(v,0,1)*255).astype(np.uint8)); R.append(r); A.append(k)
    return np.array(X),np.array(R),np.array(A)


RNG=np.random.default_rng(1)
def fwd(W,x):
    h=np.maximum(0,x@W[0]+W[1]); o=h@W[2]+W[3]; return h,o
def soft(o): e=np.exp(o-o.max(1,keepdims=True)); return e/e.sum(1,keepdims=True)
def train(files,hid=224,ep=12,bs=128):
    X,r,a=files
    n=len(X); nv=n//12; V=slice(0,nv); idx=np.arange(nv,n); d=X.shape[1]*X.shape[2]
    W=[RNG.normal(0,np.sqrt(2/d),(d,hid)).astype(np.float32),np.zeros(hid,np.float32),RNG.normal(0,.05,(hid,11)).astype(np.float32),np.zeros(11,np.float32)]
    M=[np.zeros_like(w) for w in W]; S=[np.zeros_like(w) for w in W]; t=0; T=ep*(len(idx)//bs)
    for e in range(ep):
        RNG.shuffle(idx)
        for b in range(0,len(idx)-bs+1,bs):
            i=np.sort(idx[b:b+bs]); x=X[i].reshape(bs,-1).astype(np.float32)/255
            x=x*RNG.uniform(.8,1.1,(bs,1)).astype(np.float32)
            m=(RNG.random(x.shape,dtype=np.float32)>.05); x=x*m
            h,o=fwd(W,x); p=soft(o[:,:8]); q=soft(o[:,8:]); p[np.arange(bs),r[i]]-=1; q[np.arange(bs),a[i]]-=1
            g=np.concatenate([.5*p,q],1)/bs; gh=(g@W[2].T)*(h>0); G=[x.T@gh,gh.sum(0),h.T@g,g.sum(0)]
            t+=1; lr=2e-3*.5*(1+np.cos(np.pi*t/T))+1e-6
            for k in range(4):
                M[k]=.9*M[k]+.1*G[k]; S[k]=.999*S[k]+.001*G[k]**2
                W[k]-=lr*((M[k]/(1-.9**t))/(np.sqrt(S[k]/(1-.999**t))+1e-8)+(2e-4*W[k] if k in(0,2) else 0))
    _,o=fwd(W,X[V].reshape(nv,-1).astype(np.float32)/255)
    print('Prüfteil: Grundton %.4f Zeichen %.4f'%((o[:,:8].argmax(1)==r[V]).mean(),(o[:,8:].argmax(1)==a[V]).mean()),'falsche ♭ auf Nicht-♭ %.4f, ♭ übersehen %.4f'%((o[:,8:].argmax(1)==1)[a[V]!=1].mean(),(o[:,8:].argmax(1)!=1)[a[V]==1].mean()))
    return W


def export(W, path):
    """little-endian: Zeilen, Spalten, Knoten; je Knoten Maßstab und Versatz; zweite Schicht; erste Schicht als int8 je Knoten."""
    w, b, w2, b2 = W
    s = np.abs(w).max(0) / 127
    q = np.round(w / s).clip(-127, 127).astype(np.int8)
    with open(path, "wb") as f:
        f.write(struct.pack("<3i", ROWS, COLS, w.shape[1]))
        for a in (s, b, w2, b2):
            f.write(np.ascontiguousarray(a, "<f4").tobytes())
        f.write(np.ascontiguousarray(q.T).tobytes())


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    n = int(sys.argv[1]) if len(sys.argv) > 1 else 600000
    with Pool(max(2, (os.cpu_count() or 8) * 5 // 8)) as p:
        o = p.map(batch, [(21000 + i, 8333) for i in range(n // 8333)], 1)
    export(train([np.concatenate([q[k] for q in o]) for k in range(3)]), ROOTDIR + "/app/src/main/assets/chords.bin")
