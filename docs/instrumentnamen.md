# Instrumentnamen und Stimmungen

Stand 31.12.2026. Umgesetzt in `model/PartNames.kt`, geprüft mit `PartNamesTest` (rund 400 Schreibweisen, dazu Titel als Gegenbeispiele).

## Wie eine Stimmung geschrieben wird

| Sprache | Beispiele |
|---|---|
| Deutsch | B-Trompete, Trompete in B, Trompete (B), Trompete B, Es-Horn, Horn in Es, Altflöte in Fes, Ces-Flöte; „B“ ist immer B♭ |
| Englisch | B♭ Trumpet, Bb Trumpet, B-flat Trumpet, Trumpet in B♭, Baritone T.C. |
| Französisch | Trompette en si♭ / Sib / si bémol, Cor en fa, Trompette en ut |
| Italienisch | Tromba in Sib / si bemolle, Corno in Fa, Tromba in Do |
| Spanisch, Portugiesisch | Trompeta en Si bemol, Trompa en Fa; Trompete em Si bemol |
| Niederländisch | Trompet in Bes, Hoorn in Es |
| Nordisch | Trumpet i B, Horn i Ess, Klarinett i B |
| Polnisch, Tschechisch, Ungarisch | Trąbka in B, Trubka in B, Trombita B, Esz |
| Russisch | Труба in B, Труба си-бемоль, фа-диез |
| Japanisch, Chinesisch, Koreanisch | 変ロ調, B♭管; 降B调; in B♭ |

Kreuz und ♭ in allen Formen: Fis, F♯, F#, F sharp, fa dièse, fa diesis, fa sostenido, fa sustenido, Fiss, Fisz; Ges, G♭, G flat, sol bémol …
Fis und Ges klingen gleich, werden aber verschieden geschrieben – die App behält die gedruckte Schreibweise.

Vom **Foto** liest die Texterkennung nur lateinische Schrift; die übrigen Schreibweisen wirken bei MusicXML-Dateien (Klangwahl).

## Transposition (klingend gegen notiert, in Halbtönen)

| Instrument | ohne Angabe | mit Stimmung |
|---|---|---|
| Trompete, Kornett, Flügelhorn, Klarinette | B −2 | A −3, C 0, D +2, Es +3, E +4, F +5 |
| Basstrompete, Bass-Fanfare | B −14 | C −12, Es −9 |
| Piccolotrompete | B +10 | A +9 |
| Kleine Klarinette | Es +3 | D +2 |
| Alt-, Bass-, Kontraalt-, Kontrabassklarinette | −9, −14, −21, −26 | Bassklarinette im Bassschlüssel −2 |
| Bassetthorn, Englischhorn, Mellophon | F −7 | |
| Horn | F −7 | Fis/Ges −6, Es −9, D −10, E −8, G −5, A −3, C −12 |
| Althorn, englisch „Tenor Horn“ | Es −9 | F −7 |
| Tenorhorn, Bariton, Euphonium (Violinschlüssel) | B −14 | C 0 |
| Posaune (Violinschlüssel) | 0 | B −14 |
| Tuba, „Bass in …“ (Violinschlüssel) | 0 | Es −21, B −26 |
| Wagnertuba | 0 (uneinheitlich, deshalb nicht transponiert) | nach Angabe |
| Saxophon: Sopranino, Sopran, Alt, Tenor, Bariton, Bass | +3, −2, −9, −14, −21, −26 | C-Melody −12 |
| Flöte | 0 | Ces −1, B −2, Es +3 |
| Altflöte | G −5 | Fes −8 |
| Piccolo | +12 | Des +13 |
| Lyra | 0 | Ces −1 |
| Kontrabass, Gitarre, E-Bass, Bassflöte, Kontrafagott | −12 | |

- Tiefes Blech und Saxophone transponieren nur im Violinschlüssel, im Bassschlüssel stehen sie klingend.
- „Altflöte“ ohne Stimmung, aber mit vier und mehr Kreuzen: Spielmannszug, also Fes.
- „(wie Hornstimme)“, „(auch Tenorflöte)“ in Klammern zählt nicht.
- „1. Stimme in B“ ohne Instrument: B −2, Es −9, F −7.
- Als Überschrift übliche Wörter („Fanfare“, „Bugle“) zählen nur mit Stimmung oder Nummer.

## Abgleich

2043 Namen aus Wikidata und MuseScore durchgespielt. Übrig bleiben nicht-lateinische Namen (vom Foto ohnehin nicht lesbar), sehr seltene Instrumente und mehrdeutige Namen:
bloß „Trompete“ gilt als B, bloß „Saxophon“ als Es, „Bariton“ allein als Singstimme. Was die App annimmt, steht über den Noten und lässt sich dort ändern.

## Quellen

- Wikidata (CC0): Namen und Nebenformen von 63 Instrumenten in über 20 Sprachen
- https://en.wikipedia.org/wiki/List_of_transposing_instruments
- https://imslp.org/wiki/IMSLP:Abbreviations_for_Instruments
- MuseScore 3.x, instruments.xml (nur zum Abgleich der Transpositionen)
- https://guidelines.rism.info/de/other.html
- Besetzungslisten der Blasmusik und Spielmannszüge: mv-boll.de, music-service-geiger.de, edition-rinner.at, classen-music.de

## Einstellung „Mein Instrument“

- Für Blätter ohne Instrumentennamen (Trompetenschule, zweite Seite). Gilt nur für neue Fotos einer Einzelstimme im Violinschlüssel, nie für Klavier, Partituren und Dateien.
- Ein Name auf dem Blatt geht immer vor, auch ein klingend notierter („C-Flöte“, „Sonate für Violine“). Es wird nie doppelt verschoben: Entweder gilt die Stimmung vom Blatt oder die eingestellte.
- Grenze: Ein Geigenblatt ohne Namen würde mit verschoben; die Zeile „Notiert für …“ zeigt das und schaltet es mit einem Tipp ab.

## B und H

Deutsch, nordisch, polnisch und tschechisch heißt das englische B♭ „B“ und das englische B „H“. Die App zeigt und liest es so: „B-Instrument“ = „B♭ instrument“, „Horn in H“ = einen Halbton tiefer.
