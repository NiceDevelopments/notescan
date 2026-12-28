"""Notiz-Ebene mit Schlusskontrolle am PC: omr_druck_test.py <stash-ordner> <bild> <druck.json vom Handy> <ziel.png>
druck.json = [Rahmen, unbekannte Texte] wie von BenchActivity abgelegt. Zeigt rot, was bleibt, und blau, was wegfiel."""
import json
import os
import sys
import threading
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import omr_stash
import cv2
import numpy as np
v = omr_stash.v
sys.modules["__main__"].Karte = omr_stash.Karte
ordner, bild, dj, ziel = sys.argv[1:5]
result, multi, karte = omr_stash.laden(os.path.join(ordner, os.path.basename(bild) + ".stash"))
st = v._notes_state


class P:
    def pedals(self, s): pass
    hairpins = signs = pedals


st.update(image=bild, staffs=multi, map=karte, druck_da=threading.Event(), noten=None, noten_da=threading.Event())
v._nebenher(P())
v._nachher("", True)
st["pedals"].holen()
v._correct(result, multi, karte, st.get("blatt"), st.get("funde"))
st["noten"] = result
st["noten_da"].set()
boxes, unread = json.load(open(dj, encoding="utf8"))
# das Handy arbeitet mit höchstens 2600 Punkten Seitenlänge (HomrRecognizer, decodeUpright)
h_, w_ = cv2.imread(bild).shape[:2]
f = max(1.0, max(h_, w_) / 2600)
B = json.dumps([[v_ * f for v_ in b[:4]] + list(b[4:]) for b in boxes])
unread = [[v_ * f for v_ in b] for b in unread]
os.environ["DRUCK_ALT"] = ziel + ".alt.npy"
s = v.extract_notes(bild, B, ziel + ".tmp.png", "", True, json.dumps(unread))
n = cv2.imread(ziel + ".tmp.png", -1)
alt = np.load(ziel + ".alt.npy") if os.path.exists(ziel + ".alt.npy") else n[:, :, 3]
im = cv2.resize(cv2.imread(bild), (n.shape[1], n.shape[0]), interpolation=cv2.INTER_AREA)
m = (im * 0.45 + 140).astype(np.uint8)
m[(alt > 40) & (n[:, :, 3] <= 40)] = (230, 120, 0)
m[n[:, :, 3] > 40] = (0, 0, 220)
cv2.imwrite(ziel, m)
print(os.path.basename(bild), "vorher", int((alt > 40).sum()), "nachher", int((n[:, :, 3] > 40).sum()))
