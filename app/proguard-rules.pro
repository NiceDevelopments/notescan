# R8 für den Release-Build (Play verlangt verschleierten DEX-Code).
#
# Python (Chaquopy) ruft Kotlin-Klassen über ihren Namen auf – Klassen und Mitglieder dürfen weder
# umbenannt noch entfernt werden:
#   vomblatt_netz.py: ModelFiles.open
#   vomblatt_omr.py: progress.update/cancelled/overlay/pedals/hairpins/signs (HomrRecognizer.ProgressSink)
-keep class com.nicedevelopments.vomblatt.recognize.ModelFiles { *; }
-keep class com.nicedevelopments.vomblatt.recognize.HomrRecognizer$ProgressSink { *; }

# ML Kit (Texterkennung) findet seine Komponenten über Manifest-Einträge und erzeugt sie per Reflection mit dem
# leeren Konstruktor – ohne diese Regel entfernt R8 ihn („NoSuchMethodException …Registrar.<init>“), und Titel,
# Tempo und Fingersätze werden nicht mehr gelesen.
-keep class * implements com.google.firebase.components.ComponentRegistrar { public <init>(); }

# Lesbare Stacktraces in Play-Absturzberichten (Mapping-Datei wird mit dem Bundle hochgeladen).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
