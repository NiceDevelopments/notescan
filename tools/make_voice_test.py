"""Prüfblätter Gesang über Klavier („Stille Nacht“, gemeinfrei): text (mit Liedtext), eng, weit.
Aufruf: make_voice_test.py <ordner>, dann <name>.html mit Chrome headless aufnehmen (2100x2970), Foto mit
store/tools/photoify.py, zusätzlich um 0/2/-3/5 Grad drehen. Soll: 12 Takte, 46 Noten Gesang, 72 rechts, 23 links."""
import sys, os, verovio
G=sys.argv[1]
D={"q":4,"e":2,"s":1,"h":8}; T={"q":"quarter","e":"eighth","s":"16th","h":"half"}
M=["G4e. A4s G4e E4q.","G4e. A4s G4e E4q.","D5q D5e B4q.","C5q C5e G4q.","A4q A4e C5e. B4s A4e","G4e. A4s G4e E4q.","A4q A4e C5e. B4s A4e","G4e. A4s G4e E4q.","D5q D5e F5e. D5s B4e","C5q. E5q.","C5e G4e E4e G4e. F4s D4e","C4h."]
R=["E4e G4e C5e E4e G4e C5e","E4e G4e C5e E4e G4e C5e","D4e G4e B4e D4e G4e B4e","E4e G4e C5e E4e G4e C5e"]*3
B=["C3q. C3q.","C3q. C3q.","G3q. G2q.","C3q. C3q.","F3q. F3q.","C3q. C3q.","F3q. F3q.","C3q. C3q.","G2q. G2q.","C3q. C3q.","C3q. G2q.","C3h."]
W="Stil- le Nacht, hei- li- ge Nacht! Al- les schläft, ein- sam wacht nur das trau- te hoch- hei- li- ge Paar.".split()
def notes(s,staff,voice,ly=False):
    o=""
    for k,t in enumerate(s.split()):
        d=t.endswith("."); dur=D[t[2]]*3//2 if d else D[t[2]]
        l=f'<lyric number="1"><syllabic>single</syllabic><text>{W[(k+len(s))%len(W)].rstrip("-")}</text></lyric>' if ly else ""
        o+=f'<note><pitch><step>{t[0]}</step><octave>{t[1]}</octave></pitch><duration>{dur}</duration><voice>{voice}</voice><type>{T[t[2]]}</type>{"<dot/>" if d else ""}{f"<staff>{staff}</staff>" if staff else ""}{l}</note>'
    return o
def part(kind,ly):
    ms=""
    for i in range(12):
        at=""
        if i==0:
            st='<staves>2</staves><clef number="1"><sign>G</sign><line>2</line></clef><clef number="2"><sign>F</sign><line>4</line></clef>' if kind=="p" else '<clef><sign>G</sign><line>2</line></clef>'
            at=f'<attributes><divisions>4</divisions><key><fifths>0</fifths></key><time><beats>6</beats><beat-type>8</beat-type></time>{st}</attributes>'
        br='<print new-system="yes"/>' if i and i%3==0 else ""
        body=notes(M[i],0,1,ly) if kind=="v" else notes(R[i],1,1)+"<backup><duration>12</duration></backup>"+notes(B[i],2,5)
        ms+=f'<measure number="{i+1}">{br}{at}{body}</measure>'
    return ms
def bau(name,ly,sysd,staffd):
    xml=f'<?xml version="1.0" encoding="UTF-8"?><score-partwise version="3.1"><part-list><score-part id="P1"><part-name></part-name></score-part><score-part id="P2"><part-name></part-name></score-part></part-list><part id="P1">{part("v",ly)}</part><part id="P2">{part("p",ly)}</part></score-partwise>'
    tk=verovio.toolkit(); tk.setOptions({"pageWidth":2000,"pageHeight":6000,"scale":50,"adjustPageHeight":True,"header":"none","footer":"none","breaks":"encoded","spacingSystem":sysd,"spacingStaff":staffd})
    tk.loadData(xml); svg=tk.renderToSVG(1).replace("<svg ","<svg preserveAspectRatio='xMinYMin' ",1)
    open(f"{G}/{name}.html","w",encoding="utf-8").write(f'<style>body{{margin:0;background:#fff}}div>svg{{width:1880px;height:auto}}</style><div style="width:1880px;margin:150px 110px">{svg}</div>')
bau("text",True,8,8); bau("eng",False,6,5); bau("weit",False,14,10)
