# R8 für den Release-Build (Play verlangt verschleierten DEX-Code).
#
# Python (Chaquopy) ruft Kotlin-Klassen über ihren Namen auf – Klassen und Mitglieder dürfen weder
# umbenannt noch entfernt werden:
#   python-android/onnxruntime/__init__.py: jclass("com.nicedevelopments.vomblatt.recognize.OrtBridge")
#   vomblatt_omr.py: progress.update/cancelled/overlay/pedals/hairpins (HomrRecognizer.ProgressSink),
#                    bridge.decode(...) (OrtBridge)
-keep class com.nicedevelopments.vomblatt.recognize.OrtBridge { *; }
-keep class com.nicedevelopments.vomblatt.recognize.OrtBridge$* { *; }
-keep class com.nicedevelopments.vomblatt.recognize.HomrRecognizer$ProgressSink { *; }

# ONNX Runtime: JNI-Bibliothek ruft Java-Klassen per Name auf; Python erzeugt OnnxTensor per jclass.
-keep class ai.onnxruntime.** { *; }

# ML Kit (Texterkennung) findet seine Komponenten über Manifest-Einträge und erzeugt sie per Reflection mit dem
# leeren Konstruktor – ohne diese Regel entfernt R8 ihn („NoSuchMethodException …Registrar.<init>“), und Titel,
# Tempo und Fingersätze werden nicht mehr gelesen.
-keep class * implements com.google.firebase.components.ComponentRegistrar { public <init>(); }

# Lesbare Stacktraces in Play-Absturzberichten (Mapping-Datei wird mit dem Bundle hochgeladen).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
