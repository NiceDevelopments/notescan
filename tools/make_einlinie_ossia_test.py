import sys,random; sys.path.insert(0,'tools')
import verovio,re
R=random.Random(5)
O=sys.argv[1]+'/'
def n(s,o,d,head='',unp=False,chord=False):
    T={1:'16th',2:'eighth',4:'quarter',8:'half',16:'whole'}
    w=f'<unpitched><display-step>{s}</display-step><display-octave>{o}</display-octave></unpitched>' if unp else f'<pitch><step>{s}</step><octave>{o}</octave></pitch>'
    return f"<note>{'<chord/>' if chord else ''}{w}<duration>{d}</duration><voice>1</voice><type>{T[d]}</type>{f'<notehead>{head}</notehead>' if head else ''}</note>"
def r(d): return f"<note><rest/><duration>{d}</duration><voice>1</voice><type>{ {2:'eighth',4:'quarter',8:'half'}[d]}</type></note>"
def takt():
    out='';t=0
    while t<16:
        d=R.choice([2,2,4,4,8]);d=min(d,16-t)
        if d not in(2,4,8): d=2
        out+=r(d) if R.random()<.15 else n('E',4,d,unp=True); t+=d
    return out
def eins():
    ms=[takt() for _ in range(20)]
    x='<?xml version="1.0"?><score-partwise version="4.0"><part-list><score-part id="P1"><part-name>Triangel</part-name></score-part></part-list><part id="P1">'
    for i,m in enumerate(ms):
        x+=f'<measure number="{i+1}">'+('<print new-system="yes"/>' if i and i%4==0 else '')+('<attributes><divisions>4</divisions><key><fifths>0</fifths></key><time><beats>4</beats><beat-type>4</beat-type></time><clef><sign>percussion</sign></clef><staff-details><staff-lines>1</staff-lines></staff-details></attributes>' if i==0 else '')+m+'</measure>'
    return x+'</part></score-partwise>'
def mei(ossia=True):
    out=''
    for i in range(16):
        def stimme(o,sys):
            k='';b=0
            for j in range(8 if sys==1 else 4):
                k+=f'<note pname="{R.choice("cdefgab")}" oct="{o}" dur="{8 if sys==1 else 4}"/>'
            return k
        a,b=stimme(5 if R.random()<.3 else 4,1),stimme(3,2)
        st=f'<staff n="1"><layer n="1"><beam>{a[:a.index("/>",0)]}/>'
        import re as q
        ns=q.findall(r'<note[^>]*/>',a)
        s1='<staff n="1"><layer n="1"><beam>'+''.join(ns[:4])+'</beam><beam>'+''.join(ns[4:])+'</beam></layer></staff>'
        if ossia and i in(5,6):
            o=q.findall(r'<note[^>]*/>',stimme(5,1))
            s1='<ossia>'+'<oStaff n="1"><layer n="1"><beam>'+''.join(o[:4])+'</beam><beam>'+''.join(o[4:])+'</beam></layer></oStaff>'+s1+'</ossia>'
        out+=('<sb/>' if i and i%4==0 else '')+f'<measure n="{i+1}">{s1}<staff n="2"><layer n="1">{b}</layer></staff></measure>'
    return ('<?xml version="1.0"?><mei xmlns="http://www.music-encoding.org/ns/mei" meiversion="5.1"><music><body><mdiv><score><scoreDef keysig="1f" meter.count="4" meter.unit="4"><staffGrp symbol="brace" bar.thru="true"><staffDef n="1" lines="5" clef.shape="G" clef.line="2"/><staffDef n="2" lines="5" clef.shape="F" clef.line="4"/></staffGrp></scoreDef><section>'+out+'</section></score></mdiv></body></mei>')
v=verovio.toolkit(); 
for name,daten in(('eins',eins()),('ossia',mei()),('ohne',None)):
    if daten is None:
        R.seed(5); eins(); daten=mei(False)
    open(O+name+'.src','w',encoding='utf8').write(daten)
    v.setOptions({'pageWidth':2100,'pageHeight':2970,'scale':40 if 0 else 100,'breaks':'encoded','font':'Leipzig','pageMarginTop':250,'pageMarginLeft':150,'pageMarginRight':150,'svgViewBox':True,'adjustPageHeight':False,'spacingStaff':10,'spacingSystem':10})
    print(name,v.loadData(daten),v.getPageCount()); svg=v.renderToSVG(1)
    open(O+name+'.html','w',encoding='utf8').write('<body style="margin:0;background:#fff"><div style="width:2100px;height:2970px">'+svg+'</div>')
