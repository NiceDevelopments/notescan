"""Zeichen-Auge an gespeicherten Blättern (tools/omr_stash.py) zeigen: omr_zeichen_test.py <stash-ordner> [name …]  – je Blatt die gefundenen Zeichen; BILD=<ordner> malt sie ein."""
import collections
import glob
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import cv2
import numpy as np
import omr_stash
import vomblatt_zeichen as z

for f in sorted(glob.glob(sys.argv[1] + "/*.stash")):
    n = os.path.basename(f)[:-6]
    if len(sys.argv) > 2 and not any(a in n for a in sys.argv[2:]):
        continue
    _, multi, karte = omr_stash.laden(f)
    g = omr_stash.v._last_predictions["p"].preprocessed
    g = g if g.ndim == 2 else cv2.cvtColor(g, cv2.COLOR_BGR2GRAY)
    t = time.time(); b = z.Blatt(g, multi, karte, np.asarray(omr_stash.v._last_predictions['p'].notehead)); k = len(z.kandidaten(b)); fund = z.lesen(b, float(os.environ.get("SICHER", 0.9)))
    print(f"{n:34s} {time.time() - t:.1f}s {k:4d}", dict(collections.Counter(o["art"] for o in fund)), file=sys.__stdout__, flush=True)
    if os.environ.get("BILD"):
        c = cv2.cvtColor(g, cv2.COLOR_GRAY2BGR)
        for o in fund:
            cv2.rectangle(c, (o["l"], o["t"]), (o["r"], o["b"]), (0, 0, 255), 2)
            cv2.putText(c, f"{o['art']} {o['p']:.2f}", (o["l"], o["t"] - 4), 0, 0.5, (200, 0, 0), 1)
        cv2.imwrite(os.path.join(os.environ["BILD"], n + ".jpg"), c)
