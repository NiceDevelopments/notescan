# NoteScan in den Play Store bringen

Stand 19.11.2026. Alles, was von hier aus vorbereitet werden konnte, liegt bereit. Die Schritte in der Play Console
macht Gideon selbst im Browser (Google-Konto des Entwicklers, dasselbe wie für Harmonica Cheatsheet).

## Stand in der Play Console (19.11.2026, abends – von Claude angelegt)

- App „NoteScan – Sheet Music Scanner“ (Entwicklerkonto „Nice Developments“), Store-Eintrag in 21 Sprachen samt Grafiken.
- In-App-Produkt `notescan_pro` **aktiv**, 174 Länder, Grundpreis 4,19 € netto → Deutschland/Österreich 4,99 €,
  USA 4,59 $ zzgl. Steuer. (Achtung: Die deutsche Oberfläche liest „4.19“ als 419 – Preise immer mit Komma.)
- Gutscheincode-Aktion „App review access to NoteScan Pro“ (5 Codes, 19.11. 23:00 bis 31.05.2027). Codes liegen in
  `private/gutscheincodes_pro.csv` (nicht eingecheckt). Drei davon stehen für die Google-Prüfer unter „Anmeldedaten“
  (früher „App-Zugriff“), samt Anleitung (Code einlösen → NoteScan → Menü → NoteScan Pro → Restore purchase).
  Werden sie verbraucht: neue Codes erzeugen und dort ersetzen.
- **App-Inhalte vollständig** (19.11. 23:45): Anmeldedaten, Altersfreigabe (IARC-Bedingungen mit Gideons Zustimmung;
  USK 0, PEGI 3, In-App-Käufe), Zielgruppe 13+, Datensicherheit wie unten.
- Store-Eintrag gespeichert (Erklärung zu KI-Assets: „nicht kennzeichnen“ – Grafiken aus HTML/verovio/Logo).
- Geschlossener Test (Track „Alpha“): Release „0.1 (1) – first test“ gespeichert, keine Fehler (nur Warnungen zu
  fehlenden Debug-Symbolen). Tester: **nur** Google Group `testers-community@googlegroups.com` (Gideon 19.11.),
  Feedback an `verynicedevelopments@gmail.com`, 178 Länder.
  **29.11.2026 (Gideon): zusätzlich `nicedevelopments@googlegroups.com`** (https://groups.google.com/g/nicedevelopments,
  verlinkt von der Lernseite) – testers-community bleibt (12 Tester × 14 Tage). Änderung am 29.11. zur Prüfung gesendet.
- **19.11.2026 (Gideons Zustimmung): 35 Änderungen zur Prüfung an Google gesendet** (Release 0.1 im geschlossenen
  Test, Länder, Tester, Store-Einträge 21 Sprachen). Prüfung meist bis 7 Tage.
- Danach: Teilnahme-Link aus dem Tester-Tab an die Gruppe geben; 12 Tester × 14 Tage, dann Produktionszugriff beantragen.

## Was bereitliegt

| Was | Wo |
|---|---|
| Signiertes App-Bundle (versionCode 1, versionName 0.1) | `app/build/outputs/bundle/release/app-release.aab` (neu bauen: `./gradlew bundleRelease`) |
| Store-Texte in 21 Sprachen (Titel, Kurz-, Langbeschreibung) | `store/listing/store-texte.md` (zum Kopieren), `store-texte.json` |
| Telefon-Screenshots 1080×1920 (7 Stück, Englisch) | `store/en/01_hero.png` … `07_library.png` |
| Feature-Grafik 1024×500 | `store/en/feature.png` |
| App-Symbol 512×512 | `store/en/icon.png` |
| Datenschutzerklärung (21 Sprachen, online) | https://nicedevelopments.github.io/notescan/ |
| Quellcode (AGPL-Pflicht) | https://github.com/NiceDevelopments/notescan |

## 1. App anlegen

**Alle Apps → App erstellen**
- App-Name: `NoteScan – Sheet Music Scanner`
- Standardsprache: **Englisch (Vereinigte Staaten) – en-US**
- App oder Spiel: **App** · Kostenlos oder kostenpflichtig: **Kostenlos**
  (⚠️ Einbahnstraße: kostenlos bleibt für immer kostenlos – gewollt, Geld kommt über den In-App-Kauf.)
- Erklärungen bestätigen.

## 2. Store-Eintrag

**Wachstum → Store-Präsenz → Haupt-Store-Eintrag**
- Titel, Kurzbeschreibung, Beschreibung: aus `store-texte.md`, Abschnitt `en-US`.
- App-Symbol, Feature-Grafik, Telefon-Screenshots: aus `store/en/`.
- **Übersetzungen hinzufügen** → alle 20 weiteren Sprachen aus `store-texte.md` (Sprachcodes stehen als Überschrift;
  Norwegisch heißt dort `no-NO`, Portugiesisch `pt-BR`). Die englischen Grafiken gelten automatisch für alle Sprachen.
- Kategorie: **Musik & Audio**. Kontakt-E-Mail: `verynicedevelopments@gmail.com`.

## 3. App-Inhalte (Richtlinien → App-Inhalte)

- **Datenschutzerklärung:** `https://nicedevelopments.github.io/notescan/`
- **App-Zugriff:** Alle Funktionen ohne besonderen Zugang verfügbar (keine Anmeldung). Pro ist ein normaler Kauf.
- **Werbung:** Nein.
- **Einstufung (IARC-Fragebogen):** Kategorie „Alle anderen App-Typen“, überall **Nein** (keine Gewalt, keine
  Nutzerinteraktion, kein Teilen, keine Standortfreigabe, keine digitalen Käufe *außer* dem In-App-Kauf → „Ja“ bei
  Käufen).
- **Zielgruppe:** 13 Jahre und älter (dann gelten nicht die Familien-Richtlinien; die App ist trotzdem harmlos).
- **Datensicherheit** – so passt es zur Datenschutzerklärung:
  - Erhebt oder teilt die App Nutzerdaten? **Ja** (wegen Google ML Kit, nicht wegen der App selbst).
  - Verschlüsselt bei der Übertragung: **Ja** (ML Kit nutzt HTTPS). Löschanfrage: nicht nötig (keine Konten).
  - **App-Info und -Leistung → Diagnosedaten** sowie **Sonstige Leistungsdaten der App**: *erhoben*, nicht geteilt,
    erforderlich, Zweck **Analyse** (ML Kit: Leistung, Fehlercodes, Gerät/App-Version).
  - **Geräte- oder andere IDs**: *erhoben*, nicht geteilt, erforderlich, Zweck **Analyse** (ML Kit: zufällige Kennung je
    Installation).
  - **Fotos:** *nicht* erhoben – sie verlassen das Gerät nie.
  - Käufe wickelt Google Play ab; wie bei Harmonica nicht als Erhebung des Entwicklers angegeben.
  Quelle der ML-Kit-Angaben: developers.google.com/ml-kit/android-data-disclosure (Stand Mai 2025; nennt die
  Texterkennung nicht ausdrücklich – die Angaben folgen der Tabelle „alle Funktionen, gebündelte Modelle“).
- **Behördliche Apps / Finanzen / Gesundheit / Nachrichten:** jeweils Nein.

## 4. In-App-Produkt „NoteScan Pro“

**Monetarisierung → Produkte → In-App-Produkte → Produkt erstellen**
- Produkt-ID: **`notescan_pro`** (genau so – die App fragt diese ID ab; lässt sich später nicht ändern)
- Name: `NoteScan Pro` · Beschreibung: `Several pages and PDF, mute one hand, loop bars, tempo and metronome.`
- Preis: Gideons Wahl (Vorschlag 3,99–4,99 €), aktivieren.
- Hinweis: Das Produkt lässt sich erst anlegen, wenn ein Bundle mit der Billing-Bibliothek hochgeladen ist (Schritt 5).

## 5. Geschlossener Test (Pflicht vor der Produktion)

**Test und Release → Testen → Geschlossener Test → Track erstellen → Neuer Release**
- `app-release.aab` hochladen, Versionshinweis z. B. „First test version“.
- **Tester:** E-Mail-Liste mit mindestens **12 Gmail-Adressen**; Pflicht: **12 Tester, 14 Tage durchgehend** angemeldet
  (wie bei Harmonica). Den **Opt-in-Link** an die Tester schicken.
- Länder: alle.
- Nach 14 Tagen: **Produktionszugriff beantragen** (kurzer Fragebogen über den Test), dann Release in die Produktion.

## Vor jedem weiteren Upload

1. `versionCode` in `app/build.gradle.kts` hochzählen (Play gibt verbrauchte Nummern nie wieder frei).
2. `./gradlew bundleRelease testDebugUnitTest`, Bundle wie in CLAUDE.md „Release-Bundle“ prüfen.
3. Öffentlichen Quellcode nachziehen: `tools/publish_public.sh "Kurzbeschreibung"` (AGPL).
4. Ändert sich, was die App mit Daten macht: Datenschutzseite (`docs/privacy/`, Zweig `gh-pages`) **und** das
   Datensicherheits-Formular gleich halten.

## Verbrauchte versionCodes

| Code | wohin |
|---|---|
| 1 | 19.11.2026 geschlossener Test „Alpha“, zur Prüfung eingereicht |
| 2 | 0.1.1 mit R8, 20.11.2026 geschlossener Test, zur Prüfung eingereicht (Gideons Zustimmung) |

Geschlossener Test seit 20.11.2026 00:00 aktiv (0.1). Teilnahme-Links: Web `https://play.google.com/apps/testing/com.nicedevelopments.vomblatt`,
Android `https://play.google.com/store/apps/details?id=com.nicedevelopments.vomblatt` (nur für Mitglieder der Testergruppe).
- **29.11.2026: versionCode 3 (0.1.2)** im geschlossenen Test „Alpha“ zur Prüfung (Segno/Coda im Foto, Coda-Wiederholungen
  nach D.C.). Bundle von Gideon per Hand hochgeladen – das Upload-Werkzeug `D:\Claude\Play-Upload` kennt NoteScan
  (`apps.json`), das Dienstkonto hat aber noch keine Rechte für die App. Release-Hinweise: `play-release-notes/3/`.
- **09.12.2026: Produktionszugriff beantragt** (Gideon: „mach das alles für mich“, ausgefüllt von Claude, Prüfung meist
  bis 7 Tage, Ergebnis per Mail). Antworten:
  - Tester: zwei Google-Gruppen (testers-community, nicedevelopments); Anwerben „weder schwierig noch einfach“.
  - Interaktion: laut Play-Statistik regelmäßig geöffnet (Aktive Nutzer Tag/Monat ~89 %), Details nicht einsehbar;
    echter Ablauf (eigene Noten über Wochen üben) von Gideon täglich selbst durchgespielt.
  - Feedback: schriftlich kaum von Testern; vor allem eigenes Üben und Prüfrunden (Sprünge D.C./Coda, Korrigieren,
    Moll-Tonart).
  - Zielgruppe: Klavierschüler, Wiedereinsteiger, Hobbypianisten, auch Lehrkräfte/Eltern. Installationen 1. Jahr: 0–10 000.
  - Änderungen: 0.1.2 Segno/Coda + Coda-Wiederholungen; fürs nächste Update Moll-Erkennung; Store-Bilder korrigiert.
  - Bereitschaft: Kernabläufe stabil, alle automatischen Tests und Prüfblätter bestehen, Geräte Pixel 7a und Mate 9.
- **10.12.2026: Produktionszugriff erteilt; 0.1.2 (versionCode 3) aus dem geschlossenen Test in die Produktion
  hochgestuft**, vollständiger Roll-out (für alle), 177 Länder + „Rest der Welt“, ohne Versionshinweise (erster
  Produktions-Release). Zur Prüfung an Google gesendet (meist bis 7 Tage). Kein 16-KB-Fehler bei Ziel-SDK 36, nur die
  Warnung „keine Debug-Symbole für nativen Code“. Play-Console-Konto im eingebauten Browser: `/u/1/` (gideon.hoja@).
  Nächstes Update (Moll-Erkennung) = versionCode 4.
- **15.12.2026: versionCode 4 (0.1.3)** per `D:\Claude\Play-Upload\play_upload.py upload notescan --status completed`
  in die Produktion, für alle (Moll-Erkennung, Googles Bewertungskarte, „App bewerten“, „Mehr von Nice Developments“).
  Vorher öffentliches Repo aktualisiert (9154622). Store-Bilder aller 21 Sprachen (Für Elise ohne Tonart) über
  `play_upload.py bilder notescan` ersetzt – vorher hatte nur en-US Bilder.
