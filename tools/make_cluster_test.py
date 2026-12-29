import random,verovio,sys
O=sys.argv[1]+'/'; R=random.Random(9); S='CDEFGAB'
def ton(k): return f'<pitch><step>{S[k%7]}</step><octave>{k//7}</octave></pitch>'
def n(k,d,ch=False,cl=False):
    T={2:'eighth',4:'quarter',8:'half'}
    return f"<note>{'<chord/>' if ch else ''}{ton(k)}<duration>{d}</duration><voice>1</voice><type>{T[d]}</type>{'<notehead>cluster</notehead>' if cl else ''}</note>"
ms=[];
for i in range(16):
    m='';t=0
    while t<16:
        d=R.choice([4,4,2,8]);d=min(d,16-t)
        if d not in(2,4,8): d=2
        k=R.randint(30,38)
        if d in(2,4) and R.random()<.4: g=R.randint(3,8); k=R.randint(28,34); m+=n(k,d,cl=True)+n(k+g,d,True,True)
        elif R.random()<.3: m+=n(k,d)+n(k+2,d,True)+n(k+4,d,True)
        else: m+=n(k,d)
        t+=d
    ms.append(m)
x='<?xml version="1.0"?><score-partwise version="4.0"><part-list><score-part id="P1"><part-name> </part-name></score-part></part-list><part id="P1">'
for i,m in enumerate(ms):
    x+=f'<measure number="{i+1}">'+('<print new-system="yes"/>' if i and i%4==0 else '')+('<attributes><divisions>4</divisions><key><fifths>0</fifths></key><time><beats>4</beats><beat-type>4</beat-type></time><clef><sign>G</sign><line>2</line></clef></attributes>' if i==0 else '')+m+'</measure>'
x+='</part></score-partwise>'; open(O+'cluster.src','w').write(x)
v=verovio.toolkit(); v.setOptions({'pageWidth':2100,'pageHeight':2970,'scale':100,'breaks':'encoded','font':'Leland','pageMarginTop':250,'pageMarginLeft':150,'pageMarginRight':150,'svgViewBox':True,'adjustPageHeight':False,'spacingSystem':14})
import re; v.loadData(x.replace('<notehead>cluster</notehead>',''))
import xml.etree.ElementTree as ET
mei=ET.fromstring(v.getMEI()); N='{http://www.music-encoding.org/ns/mei}'
soll=[c for m in ET.fromstring(x).iter('note') for c in [m] if m.find('chord') is None]
ids=[]; k=0
for e in mei.iter():
    if e.tag in(N+'chord',N+'note') and not (e.tag==N+'note' and e.get('_in')):
        if e.tag==N+'chord':
            for q in e.iter(N+'note'): q.set('_in','1')
        if soll[k].findtext('notehead')=='cluster': ids.append(e.get('{http://www.w3.org/XML/1998/namespace}id'))
        k+=1
print(k,len(soll),len(ids))
open(O+'cluster.html','w',encoding='utf8').write('<body style="margin:0;background:#fff"><div style="width:2100px;height:2970px">'+v.renderToSVG(1)+'</div><script>for(const i of '+repr(ids)+'){const c=document.getElementById(i);let a=1e9,b=-1e9,l=1e9,r=-1e9;for(const h of c.querySelectorAll("g.notehead")){const q=h.getBBox();a=Math.min(a,q.y);b=Math.max(b,q.y+q.height);l=Math.min(l,q.x);r=Math.max(r,q.x+q.width)}const e=document.createElementNS("http://www.w3.org/2000/svg","rect");e.setAttribute("x",l);e.setAttribute("y",a);e.setAttribute("width",r-l);e.setAttribute("height",b-a);c.appendChild(e)}</script>')
