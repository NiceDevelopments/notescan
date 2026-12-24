"""Pruefblatt Stichnoten: einstimmiges Lied mit Text, Ueberbindungen und kleinen Noten der 2. Strophe (T. 6, 7, 10).
Aufruf: make_cue_test.py <ordner>, dann cue.html mit Chrome headless aufnehmen (2100x2970). Soll: cue_soll.musicxml, Stimme 1."""
import sys,verovio
def n(p,t,v=1,dot=0,tie="",cue=0,stem="",ly=("",""),beam=""):
    d={"half":8,"quarter":4,"eighth":2,"whole":16}[t]; d=d*3//2 if dot else d
    if p=="R": return f"<note><rest/><duration>{d}</duration><voice>{v}</voice><type>{t}</type>{'<dot/>'*dot}</note>"
    al={"b":"<alter>-1</alter>","#":"<alter>1</alter>"}.get(p[1:-1],"")
    ties="".join(f"<tie type='{x}'/>" for x in tie.split()); tied="".join(f"<tied type='{x}'/>" for x in tie.split())
    l="".join(f"<lyric number='{i+1}'><syllabic>single</syllabic><text>{x}</text></lyric>" for i,x in enumerate(ly) if x)
    return (f"<note{' size=\"cue\"' if 0 else ''}><pitch><step>{p[0]}</step>{al}<octave>{p[-1]}</octave></pitch><duration>{d}</duration>{ties}<voice>{v}</voice>"
      f"<type{' size=\"cue\"' if cue else ''}>{t}</type>{'<dot/>'*dot}{f'<stem>{stem}</stem>' if stem else ''}{f'<beam number=\"1\">{beam}</beam>' if beam else ''}{f'<notations>{tied}</notations>' if tied else ''}{l}</note>")
q,e,h="quarter","eighth","half"
B="<backup><duration>16</duration></backup>"
def cue(*a): return B+"".join(a)
M=[
 n("R",q)+n("F4",q,ly=("Sing","Come"))+n("F4",e,ly=("me","my"))+n("A4",q,ly=("a","dear"))+n("C5",e,tie="start",ly=("song","friend")),
 n("C5",q,tie="stop")+n("A4",q,ly=("of","and"))+n("C5",q,ly=("old","see"))+n("F4",q,ly=("days","the")),
 n("D5",q,ly=("gone","long"))+n("C5",e,ly=("by","road"),beam="begin")+n("C5",e,tie="start",beam="end",ly=("now","home"))+n("C5",q,tie="stop")+n("Bb4",e,ly=("and","to"),beam="begin")+n("A4",e,tie="start",beam="end",ly=("then","us")),
 n("A4",h,tie="stop")+n("A4",q,ly=("we","it"))+n("G4",q,ly=("will","is")),
 n("F5",q,ly=("dance","not"))+n("F5",q,ly=("un","so"))+n("D5",q,ly=("til","far"))+n("D5",q,ly=("dawn","a")),
 n("A4",q,stem="up",ly=("What","riv"))+n("A4",e,stem="up",beam="begin",ly=("to",""))+n("D5",e,stem="up",beam="end",tie="start",ly=("do",""))+n("D5",h,stem="up",tie="stop")
   +cue(n("A4",e,2,cue=1,stem="down"),n("A4",q,2,1,cue=1,stem="down"),n("R",q,2),n("D5",e,2,cue=1,stem="down"),n("D5",e,2,cue=1,stem="down")),
 n("C5",h,1,1,stem="up",ly=("now",""))+n("A4",q,stem="up",ly=("I","and"))+cue(n("C5",q,2,cue=1,stem="down"),n("C5",q,2,cue=1,stem="down"),n("Bb4",q,2,cue=1,stem="down"),n("R",q,2)),
 n("G4",h,ly=("know","on"))+n("R",q)+n("C5",q,ly=("The","A")),
 n("A4",q,ly=("moon","lit"))+n("C5",q,ly=("is","tle"))+n("Bb4",e,beam="begin")+n("A4",e,beam="end")+n("G4",q,ly=("high","light")),
 n("A4",h,ly=("to",""),stem="up")+n("F4",h,stem="up",ly=("night",""))+cue(n("A4",e,2,cue=1,stem="down",beam="begin"),n("A4",e,2,cue=1,stem="down",beam="end"),n("G4",q,2,cue=1,stem="down"),n("F4",h,2,cue=1,stem="down")),
 n("G4",q,ly=("and","for"))+n("Bb4",q,ly=("all","you"))+n("A4",q,ly=("is","and"))+n("G4",q,ly=("well","me")),
 n("F4","whole"),
]
ms=""
for i,m in enumerate(M):
    at="<attributes><divisions>4</divisions><key><fifths>-1</fifths></key><time symbol='cut'><beats>2</beats><beat-type>2</beat-type></time><clef><sign>G</sign><line>2</line></clef></attributes>" if i==0 else ""
    ms+=f"<measure number='{i+1}'>{'<print new-system=\"yes\"/>' if i and i%2==0 else ''}{at}{m}</measure>"
xml=f"<?xml version='1.0'?><score-partwise version='3.1'><part-list><score-part id='P1'><part-name></part-name></score-part></part-list><part id='P1'>{ms}</part></score-partwise>"
tk=verovio.toolkit(); tk.setOptions({"pageWidth":1500,"pageHeight":6000,"scale":50,"adjustPageHeight":True,"header":"none","footer":"none","breaks":"encoded","spacingSystem":10,"graceFactor":0.7})
tk.loadData(xml); open(sys.argv[1]+"/cue.svg","w",encoding="utf-8").write(tk.renderToSVG(1))
open(sys.argv[1]+"/cue.html","w").write('<body style="margin:0;width:2100px;height:2970px;background:#fff"><img src="cue.svg" style="position:absolute;left:200px;top:250px;width:1700px"></body>')
open(sys.argv[1]+"/cue_soll.musicxml","w",encoding="utf-8").write(xml)
