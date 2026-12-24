"""Nur die Versionshinweise einer vorhandenen Produktions-Version ersetzen (kein neues Paket)."""
import sys
sys.path.insert(0, r"D:\Claude\Play-Upload")
import play_upload as pu
version, commit = int(sys.argv[1]), "--commit" in sys.argv
app = pu.apps_laden()["notescan"]
notizen = pu.notizen_lesen(app, version, False)
s = pu.sitzung()
e = pu.Edit(s, app["paket"] if "paket" in app else app["package"])
try:
    track = next(t for t in e.tracks() if t["track"] == "production")
    rel = next(r for r in track["releases"] if str(version) in r.get("versionCodes", []))
    print("vorher:", rel.get("status"), [n["language"] for n in rel.get("releaseNotes", [])])
    rel["releaseNotes"] = notizen
    e.track_setzen("production", rel)
    e.validieren(); print("Validiert: OK")
    if commit:
        e.commit(False); print("FESTGESCHRIEBEN")
        e2 = pu.Edit(s, e.paket)
        try:
            r2 = next(r for t in e2.tracks() if t["track"] == "production" for r in t["releases"] if str(version) in r.get("versionCodes", []))
            print("jetzt:", r2.get("status"), r2.get("versionCodes"))
            for n in r2.get("releaseNotes", []): print("--", n["language"]); print(n["text"])
        finally: e2.verwerfen()
    else: print("Trockenlauf, nichts geändert")
finally:
    e.verwerfen()
