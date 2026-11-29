"""Store-Texte prüfen (Play-Grenzen) und als JSON + Markdown zum Einfügen ausgeben.
Aufruf: python store/listing/build.py  → store/listing/store-texte.json, store-texte.md"""
import json, os
HERE = os.path.dirname(os.path.abspath(__file__))
G = {}
for f in ("texts_a.py", "texts_b.py"):
    exec(open(os.path.join(HERE, f), encoding="utf-8").read(), G)
T = G["TEXTS"]
bad = 0
for k, v in T.items():
    lt, ls, ll = len(v["title"]), len(v["short"]), len(v["long"])
    flag = []
    if lt > 30: flag.append("Titel > 30")
    if ls > 80: flag.append("Kurz > 80")
    if ll > 4000: flag.append("Lang > 4000")
    bad += bool(flag)
    print(f"{k:6} Titel {lt:2}  Kurz {ls:2}  Lang {ll:4}  {' '.join(flag)}")
print(len(T), "Sprachen,", bad, "zu lang")
json.dump(T, open(os.path.join(HERE, "store-texte.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
with open(os.path.join(HERE, "store-texte.md"), "w", encoding="utf-8") as md:
    md.write("# NoteScan – Store-Texte für die Play Console\n\nJe Sprache: Titel (≤ 30), Kurzbeschreibung (≤ 80), Beschreibung (≤ 4000).\n\n")
    for k, v in T.items():
        md.write(f"## {k}\n\n**Titel:** {v['title']}\n\n**Kurzbeschreibung:** {v['short']}\n\n**Beschreibung:**\n\n```\n{v['long']}\n```\n\n")
