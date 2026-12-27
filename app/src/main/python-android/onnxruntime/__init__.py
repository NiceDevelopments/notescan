"""
Platzhalter für das Python-Paket onnxruntime auf Android: homr importiert es, gerechnet wird aber mit dem eigenen
Rechenkern (src/main/cpp, vomblatt_netz.py). Am PC (Prüfwerkzeuge) läuft homr mit dem echten onnxruntime.
"""


def get_available_providers():
    return ["CPUExecutionProvider"]


class SessionOptions:
    pass


class OrtValue:
    pass


class InferenceSession:
    def __init__(self, path, *args, **kwargs):
        raise RuntimeError("Rechenkern nicht verfügbar: " + str(path))
