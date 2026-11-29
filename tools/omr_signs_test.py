"""Segno/Coda-Erkennung am PC prüfen: omr_signs_test.py <bild> [ausgabe.jpg]  (VOMBLATT_DEBUG=1 zeigt Kandidaten).
Gibt die gefundenen Zeichen als JSON aus und zeichnet sie ins Bild (grün Segno, blau Coda)."""
import json
import os
import sys

root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(root, "app", "src", "main", "python"))
import cv2  # noqa: E402
import vomblatt_omr  # noqa: E402


class P:
    signs_json = "[]"
    def update(self, *a): pass
    def overlay(self, s): pass
    def pedals(self, s): pass
    def hairpins(self, s): pass
    def cancelled(self): return False
    def signs(self, s): P.signs_json = s


vomblatt_omr.recognize(sys.argv[1], os.path.join(root, "models", "src", "main", "assets", "models"), P())
signs = json.loads(P.signs_json)
print(json.dumps(signs), file=sys.__stdout__)
if len(sys.argv) > 2:
    img = cv2.imread(sys.argv[1])
    for g in signs:
        c = (0, 170, 0) if g["type"] == "segno" else (220, 80, 0)
        cv2.rectangle(img, (int(g["l"]), int(g["t"])), (int(g["r"]), int(g["b"])), c, 4)
    cv2.imwrite(sys.argv[2], img)
