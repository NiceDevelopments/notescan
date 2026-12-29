"""Zeigt je Bild, welche Notenzeilen zusammengehören (K = Klavier, (ee) = einzelne Stimmen einer Partitur), ohne und mit der Taktstrich-Regel
(_join_by_bars). Bricht danach ab, deshalb nur wenige Sekunden je Blatt. Aufruf aus dem Projektordner: omr_gruppen_test.py <bild> …"""
import sys,os,io,contextlib; sys.path[:0]=['app/src/main/python']
import vomblatt_omr as v, numpy as np
class Halt(BaseException): pass
alt=v._patch_piano_grouping; NAME=''
def patch(rel):
    if getattr(rel,'_probe',0): return
    rel._probe=1; o=rel.group_staffs
    def mitte(staffs,pairs,probs):
        r=o(staffs,pairs,probs); mitte.r=' '.join('K' if s.is_grandstaff and len(m.staffs)==1 else ('('+''.join('K' if t.is_grandstaff else 'e' for t in m.staffs)+')' if s is m.staffs[0] else '') for m in r for s in m.staffs); return r
    rel.group_staffs=mitte; alt(rel); g=rel.group_staffs; join=v._join_by_bars
    def aussen(staffs,pairs,probs):
        import copy,time
        v._join_by_bars=lambda *a:set(); g(copy.deepcopy(staffs),pairs,probs); x=mitte.r
        t=time.time(); v._join_by_bars=join; g(copy.deepcopy(staffs),pairs,probs); y=mitte.r
        print(NAME,'|',len(staffs),'Zeilen |',x,'| gleich' if x==y else '| NEU '+y,file=sys.__stdout__,flush=True); raise Halt
    rel.group_staffs=aussen
v._patch_piano_grouping=patch
class P:
    def update(self,*a): pass
for f in sys.argv[1:] if __name__=='__main__' else []:
    if f=='-v': continue
    NAME=os.path.basename(f)
    try: v.recognize(f,os.environ.get('HOMR_MODELS','tools/_homr/models'),P())
    except Halt: pass
    except Exception as e: print(NAME,'!!',repr(e)[:200],file=sys.__stdout__)
