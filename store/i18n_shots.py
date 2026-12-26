# -*- coding: utf-8 -*-
"""Lokalisierte Store-Screenshots für NoteScan (Claude, 21.11.2026).

Setzt die Werbezeilen der Vorlagen src/*.html je Sprache ein und rendert mit Chrome headless nach
out/<sprache>/<name>.png (Telefon 1080×1920, Feature-Grafik 1024×500). Die App-Aufnahmen im Telefonrahmen
bleiben die englischen (img/*.png), außer in Bild 1 und Feature-Grafik (img/play_<sprache>.png). Englisch wird ebenfalls neu gerendert (mit den Korrekturen vom 21.11.).

Aufruf:  python store/i18n_shots.py [sprache …]     (ohne Argument: alle)
"""
import os, re, subprocess, sys

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, "src")
OUT = os.path.join(HERE, "out")
CHROME = r"C:\Program Files\Google\Chrome\Application\chrome.exe"

# Reihenfolge der Felder je Sprache:
KEYS = ["s1a", "s1b", "s1sub", "s2a", "s2b", "c1", "c2", "c3", "s3a", "s3b", "s3sub", "s4a", "s4b", "s4sub",
        "s5a", "s5b", "s5sub", "l1", "l2", "pro", "s6a", "s6b", "s6sub", "f1", "f2", "f3", "s7a", "s7b", "s7sub", "fsub"]

EN = dict(
    s1a="Scan sheet music.", s1b="Hear it played.", s1sub="Photograph the page. NoteScan reads the notes and plays them back.",
    s2a="Recognizes the notes", s2b="on your phone.", c1="Works offline", c2="Photos stay on phone", c3="No account",
    s3a="Plays with a real", s3b="grand piano sound.", s3sub="A line marks the note you hear. The keyboard shows which keys sound.",
    s4a="Correct", s4b="misread notes.", s4sub="Long-press a note to change its pitch, accidental, length or pedal.",
    s5a="Keeps your", s5b="pencil markings.", s5sub="Circled fingerings and written-in accidentals show up in the score.",
    l1="On paper", l2="In NoteScan", pro="Included in NoteScan Pro",
    s6a="Practice one hand", s6b="at a time.", s6sub="Loop any bars and change the tempo.",
    f1="Left / right hand on or off", f2="Loop any bars", f3="Tempo up or down",
    s7a="Multiple pages", s7b="and PDF files.", s7sub="Shoot several pages in a row or open a PDF.",
    fsub="Sheet music scanner · works offline",
)

T = {"en-US": EN}
T["de-DE"] = dict(
    s1a="Noten scannen.", s1b="Und anhören.", s1sub="Fotografiere die Seite. NoteScan liest die Noten und spielt sie ab.",
    s2a="Erkennt die Noten", s2b="auf deinem Handy.", c1="Läuft offline", c2="Fotos bleiben am Handy", c3="Kein Konto",
    s3a="Klingt wie ein", s3b="echter Flügel.", s3sub="Eine Linie zeigt den Ton, den du hörst. Die Klaviatur zeigt, welche Tasten klingen.",
    s4a="Falsch gelesen?", s4b="Einfach korrigieren.", s4sub="Halte eine Note gedrückt, um Tonhöhe, Vorzeichen, Notenwert oder Pedal zu ändern.",
    s5a="Liest deine", s5b="Bleistiftnotizen.", s5sub="Eingekreiste Fingersätze und eingetragene Vorzeichen erscheinen im Notenbild.",
    l1="Auf Papier", l2="In NoteScan", pro="Enthalten in NoteScan Pro",
    s6a="Jede Hand", s6b="einzeln üben.", s6sub="Takte in Schleife spielen und das Tempo ändern.",
    f1="Linke / rechte Hand an oder aus", f2="Beliebige Takte als Schleife", f3="Tempo schneller oder langsamer",
    s7a="Mehrere Seiten", s7b="und PDF-Dateien.", s7sub="Mehrere Seiten am Stück fotografieren oder ein PDF öffnen.",
    fsub="Notenscanner · funktioniert offline",
)
T["es-ES"] = dict(
    s1a="Escanea partituras.", s1b="Y escúchalas.", s1sub="Fotografía la página. NoteScan lee las notas y las toca.",
    s2a="Reconoce las notas", s2b="en tu móvil.", c1="Funciona sin conexión", c2="Las fotos no salen del móvil", c3="Sin cuenta",
    s3a="Suena como un", s3b="piano de cola real.", s3sub="Una línea marca la nota que oyes. El teclado muestra qué teclas suenan.",
    s4a="Corrige las notas", s4b="mal leídas.", s4sub="Mantén pulsada una nota para cambiar su altura, alteración, duración o pedal.",
    s5a="Conserva tus", s5b="notas a lápiz.", s5sub="Las digitaciones rodeadas y las alteraciones escritas aparecen en la partitura.",
    l1="En papel", l2="En NoteScan", pro="Incluido en NoteScan Pro",
    s6a="Practica cada", s6b="mano por separado.", s6sub="Repite compases en bucle y cambia el tempo.",
    f1="Mano izquierda / derecha sí o no", f2="Bucle de compases", f3="Tempo más rápido o más lento",
    s7a="Varias páginas", s7b="y archivos PDF.", s7sub="Fotografía varias páginas seguidas o abre un PDF.",
    fsub="Escáner de partituras · sin conexión",
)
T["pt-BR"] = dict(
    s1a="Escaneie a partitura.", s1b="E ouça como soa.", s1sub="Fotografe a página. O NoteScan lê as notas e toca para você.",
    s2a="Reconhece as notas", s2b="no seu celular.", c1="Funciona offline", c2="Fotos ficam no celular", c3="Sem conta",
    s3a="Toca com som de", s3b="piano de cauda real.", s3sub="Uma linha marca a nota que você ouve. O teclado mostra quais teclas soam.",
    s4a="Corrija notas", s4b="lidas errado.", s4sub="Toque e segure uma nota para mudar altura, acidente, duração ou pedal.",
    s5a="Mantém suas", s5b="anotações a lápis.", s5sub="Dedilhados circulados e acidentes escritos aparecem na partitura.",
    l1="No papel", l2="No NoteScan", pro="Incluído no NoteScan Pro",
    s6a="Pratique uma", s6b="mão de cada vez.", s6sub="Repita compassos em loop e mude o andamento.",
    f1="Mão esquerda / direita liga e desliga", f2="Loop de compassos", f3="Andamento mais rápido ou lento",
    s7a="Várias páginas", s7b="e arquivos PDF.", s7sub="Fotografe várias páginas seguidas ou abra um PDF.",
    fsub="Scanner de partituras · offline",
)
T["fr-FR"] = dict(
    s1a="Scanne ta partition.", s1b="Et écoute-la.", s1sub="Photographie la page. NoteScan lit les notes et les joue.",
    s2a="Reconnaît les notes", s2b="sur ton téléphone.", c1="Fonctionne hors ligne", c2="Photos sur ton téléphone", c3="Sans compte",
    s3a="Joue avec le son d'un", s3b="vrai piano à queue.", s3sub="Une ligne marque la note entendue. Le clavier montre les touches jouées.",
    s4a="Corrige les notes", s4b="mal lues.", s4sub="Appuie longuement sur une note pour changer hauteur, altération, durée ou pédale.",
    s5a="Garde tes", s5b="notes au crayon.", s5sub="Doigtés entourés et altérations ajoutées apparaissent dans la partition.",
    l1="Sur papier", l2="Dans NoteScan", pro="Inclus dans NoteScan Pro",
    s6a="Travaille une main", s6b="à la fois.", s6sub="Boucle des mesures et change le tempo.",
    f1="Main gauche / droite activée ou non", f2="Boucler des mesures", f3="Tempo plus rapide ou plus lent",
    s7a="Plusieurs pages", s7b="et fichiers PDF.", s7sub="Photographie plusieurs pages d'affilée ou ouvre un PDF.",
    fsub="Scanner de partitions · hors ligne",
)
T["it-IT"] = dict(
    s1a="Scansiona spartiti.", s1b="E ascoltali.", s1sub="Fotografa la pagina. NoteScan legge le note e le suona.",
    s2a="Riconosce le note", s2b="sul tuo telefono.", c1="Funziona offline", c2="Le foto restano sul telefono", c3="Nessun account",
    s3a="Suona come un vero", s3b="pianoforte a coda.", s3sub="Una linea segna la nota che senti. La tastiera mostra quali tasti suonano.",
    s4a="Correggi le note", s4b="lette male.", s4sub="Tieni premuta una nota per cambiarne altezza, alterazione, durata o pedale.",
    s5a="Conserva le tue", s5b="note a matita.", s5sub="Diteggiature cerchiate e alterazioni scritte compaiono nello spartito.",
    l1="Su carta", l2="In NoteScan", pro="Incluso in NoteScan Pro",
    s6a="Esercita una mano", s6b="alla volta.", s6sub="Ripeti battute in loop e cambia il tempo.",
    f1="Mano sinistra / destra attiva o no", f2="Loop di battute", f3="Tempo più veloce o più lento",
    s7a="Più pagine", s7b="e file PDF.", s7sub="Fotografa più pagine di seguito o apri un PDF.",
    fsub="Scanner di spartiti · offline",
)
T["nl-NL"] = dict(
    s1a="Scan bladmuziek.", s1b="En luister ernaar.", s1sub="Fotografeer de pagina. NoteScan leest de noten en speelt ze af.",
    s2a="Herkent de noten", s2b="op je telefoon.", c1="Werkt offline", c2="Foto's blijven op je telefoon", c3="Geen account",
    s3a="Klinkt als een", s3b="echte vleugel.", s3sub="Een lijn markeert de noot die je hoort. Het klavier toont welke toetsen klinken.",
    s4a="Verkeerd gelezen?", s4b="Gewoon corrigeren.", s4sub="Houd een noot ingedrukt om toonhoogte, voorteken, nootwaarde of pedaal te wijzigen.",
    s5a="Leest je", s5b="potloodnotities.", s5sub="Omcirkelde vingerzettingen en bijgeschreven voortekens verschijnen in de partituur.",
    l1="Op papier", l2="In NoteScan", pro="Inbegrepen in NoteScan Pro",
    s6a="Oefen één hand", s6b="tegelijk.", s6sub="Speel maten in een lus en verander het tempo.",
    f1="Linker- / rechterhand aan of uit", f2="Maten in een lus", f3="Tempo sneller of langzamer",
    s7a="Meerdere pagina's", s7b="en pdf-bestanden.", s7sub="Fotografeer meerdere pagina's achter elkaar of open een pdf.",
    fsub="Bladmuziekscanner · werkt offline",
)
T["da-DK"] = dict(
    s1a="Scan noder.", s1b="Og hør dem spillet.", s1sub="Fotografér siden. NoteScan læser noderne og spiller dem.",
    s2a="Genkender noderne", s2b="på din telefon.", c1="Virker offline", c2="Fotos bliver på telefonen", c3="Ingen konto",
    s3a="Lyder som et", s3b="ægte flygel.", s3sub="En linje markerer tonen, du hører. Klaviaturet viser, hvilke tangenter der klinger.",
    s4a="Ret fejllæste", s4b="noder.", s4sub="Hold en node nede for at ændre tonehøjde, fortegn, nodeværdi eller pedal.",
    s5a="Bevarer dine", s5b="blyantsnoter.", s5sub="Indcirklede fingersætninger og tilskrevne fortegn vises i noderne.",
    l1="På papir", l2="I NoteScan", pro="Indgår i NoteScan Pro",
    s6a="Øv én hånd", s6b="ad gangen.", s6sub="Spil takter i loop, og skift tempo.",
    f1="Venstre / højre hånd til eller fra", f2="Loop over takter", f3="Tempo op eller ned",
    s7a="Flere sider", s7b="og PDF-filer.", s7sub="Fotografér flere sider i træk, eller åbn en PDF.",
    fsub="Nodescanner · virker offline",
)
T["no-NO"] = dict(
    s1a="Skann noter.", s1b="Og hør dem spilt.", s1sub="Fotografer siden. NoteScan leser notene og spiller dem av.",
    s2a="Gjenkjenner notene", s2b="på telefonen din.", c1="Virker uten nett", c2="Bildene blir på telefonen", c3="Ingen konto",
    s3a="Høres ut som et", s3b="ekte flygel.", s3sub="En linje markerer tonen du hører. Klaviaturet viser hvilke tangenter som klinger.",
    s4a="Rett feilleste", s4b="noter.", s4sub="Hold inne en note for å endre tonehøyde, fortegn, noteverdi eller pedal.",
    s5a="Tar vare på", s5b="blyantnotatene.", s5sub="Ringede fingersetninger og påskrevne fortegn vises i notebildet.",
    l1="På papir", l2="I NoteScan", pro="Inkludert i NoteScan Pro",
    s6a="Øv én hånd", s6b="om gangen.", s6sub="Spill takter i loop og endre tempoet.",
    f1="Venstre / høyre hånd av eller på", f2="Loop over takter", f3="Tempo opp eller ned",
    s7a="Flere sider", s7b="og PDF-filer.", s7sub="Fotografer flere sider på rad eller åpne en PDF.",
    fsub="Noteskanner · virker uten nett",
)
T["sv-SE"] = dict(
    s1a="Skanna noter.", s1b="Och hör dem spelas.", s1sub="Fotografera sidan. NoteScan läser noterna och spelar upp dem.",
    s2a="Känner igen noterna", s2b="i din telefon.", c1="Fungerar offline", c2="Bilderna stannar i telefonen", c3="Inget konto",
    s3a="Låter som en", s3b="riktig flygel.", s3sub="En linje markerar tonen du hör. Klaviaturen visar vilka tangenter som klingar.",
    s4a="Rätta felaktigt", s4b="lästa noter.", s4sub="Håll ned en not för att ändra tonhöjd, förtecken, notvärde eller pedal.",
    s5a="Behåller dina", s5b="blyertsanteckningar.", s5sub="Inringade fingersättningar och inskrivna förtecken syns i notbilden.",
    l1="På papper", l2="I NoteScan", pro="Ingår i NoteScan Pro",
    s6a="Öva en hand", s6b="i taget.", s6sub="Spela takter i loop och ändra tempot.",
    f1="Vänster / höger hand av eller på", f2="Loopa takter", f3="Tempo upp eller ned",
    s7a="Flera sidor", s7b="och PDF-filer.", s7sub="Fotografera flera sidor i rad eller öppna en PDF.",
    fsub="Notskanner · fungerar offline",
)
T["fi-FI"] = dict(
    s1a="Skannaa nuotit.", s1b="Ja kuuntele ne.", s1sub="Kuvaa sivu. NoteScan lukee nuotit ja soittaa ne.",
    s2a="Tunnistaa nuotit", s2b="puhelimessasi.", c1="Toimii ilman verkkoa", c2="Kuvat pysyvät puhelimessa", c3="Ei tiliä",
    s3a="Kuulostaa oikealta", s3b="flyygeliltä.", s3sub="Viiva näyttää kuulemasi sävelen. Koskettimisto näyttää soivat koskettimet.",
    s4a="Korjaa väärin", s4b="luetut nuotit.", s4sub="Paina nuottia pitkään ja muuta sävelkorkeutta, etumerkkiä, aika-arvoa tai pedaalia.",
    s5a="Säilyttää", s5b="lyijykynämerkinnät.", s5sub="Ympyröidyt sormitukset ja kirjoitetut etumerkit näkyvät nuotissa.",
    l1="Paperilla", l2="NoteScanissa", pro="Sisältyy NoteScan Prohon",
    s6a="Harjoittele käsi", s6b="kerrallaan.", s6sub="Toista tahteja silmukassa ja muuta tempoa.",
    f1="Vasen / oikea käsi päälle tai pois", f2="Tahdit silmukkana", f3="Tempo ylös tai alas",
    s7a="Useita sivuja", s7b="ja PDF-tiedostoja.", s7sub="Kuvaa useita sivuja peräkkäin tai avaa PDF.",
    fsub="Nuottiskanneri · toimii ilman verkkoa",
)
T["pl-PL"] = dict(
    s1a="Zeskanuj nuty.", s1b="I posłuchaj ich.", s1sub="Zrób zdjęcie strony. NoteScan odczyta nuty i je zagra.",
    s2a="Rozpoznaje nuty", s2b="na twoim telefonie.", c1="Działa offline", c2="Zdjęcia zostają w telefonie", c3="Bez konta",
    s3a="Brzmi jak", s3b="prawdziwy fortepian.", s3sub="Linia wskazuje słyszaną nutę. Klawiatura pokazuje, które klawisze brzmią.",
    s4a="Popraw źle", s4b="odczytane nuty.", s4sub="Przytrzymaj nutę, aby zmienić wysokość, znak chromatyczny, wartość lub pedał.",
    s5a="Zachowuje", s5b="notatki ołówkiem.", s5sub="Zakreślone palcowanie i dopisane znaki chromatyczne pojawiają się w nutach.",
    l1="Na papierze", l2="W NoteScan", pro="W ramach NoteScan Pro",
    s6a="Ćwicz każdą", s6b="rękę osobno.", s6sub="Zapętlaj takty i zmieniaj tempo.",
    f1="Lewa / prawa ręka włącz lub wyłącz", f2="Zapętlanie taktów", f3="Tempo szybciej lub wolniej",
    s7a="Wiele stron", s7b="i pliki PDF.", s7sub="Fotografuj kilka stron po kolei lub otwórz PDF.",
    fsub="Skaner nut · działa offline",
)
T["cs-CZ"] = dict(
    s1a="Naskenuj noty.", s1b="A poslechni si je.", s1sub="Vyfoť stránku. NoteScan přečte noty a zahraje je.",
    s2a="Rozpozná noty", s2b="ve tvém telefonu.", c1="Funguje offline", c2="Fotky zůstanou v telefonu", c3="Bez účtu",
    s3a="Zní jako", s3b="skutečné křídlo.", s3sub="Čára ukazuje tón, který slyšíš. Klaviatura ukazuje, které klávesy zní.",
    s4a="Oprav špatně", s4b="přečtené noty.", s4sub="Podrž notu a změň výšku, posuvku, hodnotu nebo pedál.",
    s5a="Zachová tvé", s5b="poznámky tužkou.", s5sub="Zakroužkované prstoklady a dopsané posuvky se objeví v notách.",
    l1="Na papíře", l2="V NoteScan", pro="Součást NoteScan Pro",
    s6a="Cvič každou", s6b="ruku zvlášť.", s6sub="Opakuj takty ve smyčce a měň tempo.",
    f1="Levá / pravá ruka zapnout či vypnout", f2="Takty ve smyčce", f3="Tempo rychleji nebo pomaleji",
    s7a="Více stran", s7b="a soubory PDF.", s7sub="Vyfoť několik stran za sebou nebo otevři PDF.",
    fsub="Skener not · funguje offline",
)
T["ru-RU"] = dict(
    s1a="Отсканируй ноты.", s1b="И послушай их.", s1sub="Сфотографируй страницу. NoteScan прочитает ноты и сыграет их.",
    s2a="Распознаёт ноты", s2b="на твоём телефоне.", c1="Работает офлайн", c2="Фото остаются в телефоне", c3="Без аккаунта",
    s3a="Звучит как", s3b="настоящий рояль.", s3sub="Линия отмечает звучащую ноту. Клавиатура показывает нажатые клавиши.",
    s4a="Исправь неверно", s4b="прочитанные ноты.", s4sub="Удерживай ноту, чтобы изменить высоту, знак, длительность или педаль.",
    s5a="Сохраняет", s5b="пометки карандашом.", s5sub="Обведённая аппликатура и вписанные знаки появляются в нотах.",
    l1="На бумаге", l2="В NoteScan", pro="Входит в NoteScan Pro",
    s6a="Учи каждую", s6b="руку отдельно.", s6sub="Повторяй такты по кругу и меняй темп.",
    f1="Левая / правая рука вкл. или выкл.", f2="Повтор тактов", f3="Темп быстрее или медленнее",
    s7a="Много страниц", s7b="и файлы PDF.", s7sub="Снимай несколько страниц подряд или открой PDF.",
    fsub="Сканер нот · работает офлайн",
)
T["id"] = dict(
    s1a="Pindai partitur.", s1b="Lalu dengarkan.", s1sub="Foto halamannya. NoteScan membaca not dan memainkannya.",
    s2a="Mengenali not", s2b="di ponselmu.", c1="Tanpa internet", c2="Foto tetap di ponsel", c3="Tanpa akun",
    s3a="Berbunyi seperti", s3b="grand piano asli.", s3sub="Garis menandai not yang kamu dengar. Keyboard menunjukkan tuts yang berbunyi.",
    s4a="Perbaiki not yang", s4b="salah terbaca.", s4sub="Tekan lama sebuah not untuk mengubah tinggi nada, aksidental, nilai, atau pedal.",
    s5a="Menyimpan", s5b="catatan pensilmu.", s5sub="Penjarian yang dilingkari dan aksidental tulisan tangan muncul di partitur.",
    l1="Di kertas", l2="Di NoteScan", pro="Termasuk dalam NoteScan Pro",
    s6a="Latih satu tangan", s6b="bergantian.", s6sub="Ulangi birama dan ubah tempo.",
    f1="Tangan kiri / kanan nyala atau mati", f2="Ulangi birama", f3="Tempo lebih cepat atau lambat",
    s7a="Banyak halaman", s7b="dan file PDF.", s7sub="Foto beberapa halaman berturut-turut atau buka PDF.",
    fsub="Pemindai partitur · tanpa internet",
)
T["hi-IN"] = dict(
    s1a="शीट म्यूज़िक स्कैन करें।", s1b="और उसे सुनें।", s1sub="पेज की फ़ोटो लें। NoteScan सुर पढ़कर बजाता है।",
    s2a="सुरों को पहचानता है", s2b="आपके फ़ोन पर।", c1="ऑफ़लाइन चलता है", c2="फ़ोटो फ़ोन में ही", c3="कोई अकाउंट नहीं",
    s3a="असली ग्रैंड पियानो", s3b="जैसी आवाज़।", s3sub="एक लाइन बताती है कि कौन सा सुर बज रहा है। कीबोर्ड दिखाता है कि कौन सी कीज़ बज रही हैं।",
    s4a="गलत पढ़े सुर", s4b="ठीक करें।", s4sub="किसी सुर को दबाकर रखें और उसकी पिच, एक्सिडेंटल, लंबाई या पेडल बदलें।",
    s5a="पेंसिल के", s5b="निशान भी पढ़ता है।", s5sub="घेरे गए फ़िंगरिंग और हाथ से लिखे एक्सिडेंटल स्कोर में दिखते हैं।",
    l1="कागज़ पर", l2="NoteScan में", pro="NoteScan Pro में शामिल",
    s6a="एक-एक हाथ से", s6b="अभ्यास करें।", s6sub="बार को लूप में चलाएँ और टेम्पो बदलें।",
    f1="बायाँ / दायाँ हाथ चालू या बंद", f2="बार लूप करें", f3="टेम्पो तेज़ या धीमा",
    s7a="कई पेज", s7b="और PDF फ़ाइलें।", s7sub="एक के बाद एक कई पेज की फ़ोटो लें या PDF खोलें।",
    fsub="शीट म्यूज़िक स्कैनर · ऑफ़लाइन",
)
T["ja-JP"] = dict(
    s1a="楽譜を撮影。", s1b="そのまま聴ける。", s1sub="ページを撮影すると、NoteScan が音符を読み取って演奏します。",
    s2a="音符の認識は", s2b="スマホの中で。", c1="オフラインで動作", c2="写真はスマホの中だけ", c3="アカウント不要",
    s3a="本物のグランド", s3b="ピアノの音色。", s3sub="線がいま鳴っている音を示し、鍵盤が押されているキーを表示します。",
    s4a="読み違いは", s4b="かんたん修正。", s4sub="音符を長押しして、音の高さ、臨時記号、長さ、ペダルを変更できます。",
    s5a="鉛筆の書き込みも", s5b="読み取ります。", s5sub="丸で囲んだ指番号や書き込んだ臨時記号が楽譜に表示されます。",
    l1="紙の楽譜", l2="NoteScan", pro="NoteScan Pro に含まれます",
    s6a="片手ずつ", s6b="練習できる。", s6sub="小節をループ再生し、テンポを変更できます。",
    f1="左手 / 右手のオン・オフ", f2="好きな小節をループ", f3="テンポを上げ下げ",
    s7a="複数ページと", s7b="PDF に対応。", s7sub="複数ページを続けて撮影したり、PDF を開いたりできます。",
    fsub="楽譜スキャナー · オフライン対応",
)
T["ko-KR"] = dict(
    s1a="악보를 찍고", s1b="바로 들어 보세요.", s1sub="페이지를 찍으면 NoteScan이 음표를 읽고 연주합니다.",
    s2a="음표 인식은", s2b="휴대폰 안에서.", c1="오프라인 작동", c2="사진은 휴대폰에만", c3="계정 불필요",
    s3a="진짜 그랜드 피아노", s3b="소리로 연주.", s3sub="선이 지금 들리는 음을 표시하고, 건반이 울리는 키를 보여 줍니다.",
    s4a="잘못 읽은 음표는", s4b="바로 수정.", s4sub="음표를 길게 눌러 음높이, 임시표, 길이, 페달을 바꿀 수 있습니다.",
    s5a="연필 메모도", s5b="그대로 읽어요.", s5sub="동그라미 친 운지와 적어 넣은 임시표가 악보에 표시됩니다.",
    l1="종이 악보", l2="NoteScan", pro="NoteScan Pro에 포함",
    s6a="한 손씩", s6b="연습하세요.", s6sub="마디를 반복하고 템포를 바꿀 수 있습니다.",
    f1="왼손 / 오른손 켜기·끄기", f2="원하는 마디 반복", f3="템포 올리기·내리기",
    s7a="여러 페이지와", s7b="PDF 파일.", s7sub="여러 페이지를 연속으로 찍거나 PDF를 여세요.",
    fsub="악보 스캐너 · 오프라인 작동",
)
T["zh-CN"] = dict(
    s1a="扫描乐谱。", s1b="即可听到演奏。", s1sub="拍下乐谱页，NoteScan 会识别音符并演奏出来。",
    s2a="音符识别", s2b="在手机上完成。", c1="离线可用", c2="照片只在手机里", c3="无需账号",
    s3a="真实三角钢琴", s3b="的音色。", s3sub="一条线标出正在发声的音符，键盘显示按下的琴键。",
    s4a="识别有误？", s4b="轻松修正。", s4sub="长按音符即可修改音高、变音记号、时值或踏板。",
    s5a="铅笔标记", s5b="也能读出。", s5sub="圈出的指法和手写的变音记号会显示在乐谱中。",
    l1="纸质乐谱", l2="NoteScan 中", pro="NoteScan Pro 功能",
    s6a="分手", s6b="练习。", s6sub="循环播放小节，调整速度。",
    f1="左手 / 右手 开或关", f2="任意小节循环", f3="速度加快或放慢",
    s7a="多页乐谱", s7b="和 PDF 文件。", s7sub="连续拍摄多页，或直接打开 PDF。",
    fsub="乐谱扫描 · 离线可用",
)
T["th"] = dict(
    s1a="สแกนโน้ตเพลง", s1b="แล้วฟังเสียงโน้ต", s1sub="ถ่ายรูปหน้าโน้ต แล้ว NoteScan จะอ่านโน้ตและเล่นให้ฟัง",
    s2a="จดจำโน้ต", s2b="บนมือถือคุณ", c1="ใช้งานออฟไลน์", c2="รูปอยู่ในโทรศัพท์", c3="ไม่ต้องมีบัญชี",
    s3a="เสียงแกรนด์เปียโน", s3b="ของจริง", s3sub="เส้นจะบอกโน้ตที่กำลังเล่น คีย์บอร์ดแสดงคีย์ที่ดังอยู่",
    s4a="แก้โน้ตที่", s4b="อ่านผิดได้", s4sub="กดค้างที่โน้ตเพื่อเปลี่ยนระดับเสียง เครื่องหมายแปลงเสียง ความยาว หรือเพดัล",
    s5a="อ่านรอยดินสอ", s5b="ของคุณได้", s5sub="นิ้ววงกลมและเครื่องหมายที่เขียนเพิ่มจะแสดงในโน้ต",
    l1="บนกระดาษ", l2="ใน NoteScan", pro="อยู่ใน NoteScan Pro",
    s6a="ซ้อมทีละ", s6b="มือ", s6sub="เล่นห้องเพลงวนซ้ำและเปลี่ยนจังหวะได้",
    f1="เปิด/ปิด มือซ้าย / ขวา", f2="วนซ้ำห้องเพลง", f3="ปรับจังหวะเร็วหรือช้า",
    s7a="หลายหน้า", s7b="และไฟล์ PDF", s7sub="ถ่ายหลายหน้าต่อกัน หรือเปิดไฟล์ PDF",
    fsub="สแกนเนอร์โน้ตเพลง · ใช้งานออฟไลน์",
)
T["ar"] = dict(
    s1a="صوّر النوتة.", s1b="واستمع إليها.", s1sub="صوّر الصفحة، فيقرأ NoteScan النوتات ويعزفها.",
    s2a="يتعرّف على النوتات", s2b="على هاتفك.", c1="يعمل دون اتصال", c2="الصور تبقى على الهاتف", c3="بلا حساب",
    s3a="صوت بيانو", s3b="كبير حقيقي.", s3sub="خط يحدد النغمة التي تسمعها، ولوحة المفاتيح تُظهر المفاتيح التي تعزف.",
    s4a="صحّح النوتات", s4b="المقروءة خطأ.", s4sub="اضغط مطوّلًا على نوتة لتغيير درجتها أو علامتها أو مدتها أو الدواسة.",
    s5a="يقرأ ملاحظاتك", s5b="بقلم الرصاص.", s5sub="أرقام الأصابع المحاطة بدائرة والعلامات المكتوبة تظهر في النوتة.",
    l1="على الورق", l2="في NoteScan", pro="ضمن NoteScan Pro",
    s6a="تمرّن على كل", s6b="يد على حدة.", s6sub="كرّر المقاطع وغيّر السرعة.",
    f1="تشغيل أو إيقاف اليد اليسرى / اليمنى", f2="تكرار المقاطع", f3="سرعة أعلى أو أبطأ",
    s7a="صفحات متعددة", s7b="وملفات PDF.", s7sub="صوّر عدة صفحات متتالية أو افتح ملف PDF.",
    fsub="ماسح نوتات موسيقية · يعمل دون اتصال",
)

# Ersetzungen: (Datei, englischer Quelltext, Schlüssel-Ausdruck)
def repl_for(L):
    return {
        "01_hero.html": [("Scan sheet music.<br><span class=\"hl\">Hear it played.</span>", f"{L['s1a']}<br><span class=\"hl\">{L['s1b']}</span>"),
                         ("Photograph the page. NoteScan reads the notes and plays them back.", L["s1sub"])],
        "02_scan.html": [("Recognizes the notes<br><span class=\"hl\">on your phone.</span>", f"{L['s2a']}<br><span class=\"hl\">{L['s2b']}</span>"),
                         ("</svg>Works offline</span>", f"</svg>{L['c1']}</span>"),
                         ("</svg>Nothing uploaded</span>", f"</svg>{L['c2']}</span>"),
                         ("</svg>No account</span>", f"</svg>{L['c3']}</span>")],
        "03_play.html": [("Plays with a real<br>grand piano sound.", f"{L['s3a']}<br>{L['s3b']}"),
                         ("A line marks the note you hear. The keyboard shows which keys sound.", L["s3sub"])],
        "04_fix.html": [("Correct<br><span class=\"hl\">misread notes.</span>", f"{L['s4a']}<br><span class=\"hl\">{L['s4b']}</span>"),
                        ("Long-press a note to change its pitch, accidental, length or pedal.", L["s4sub"])],
        "05_pencil.html": [("Keeps your<br><span class=\"hl\">pencil markings.</span>", f"{L['s5a']}<br><span class=\"hl\">{L['s5b']}</span>"),
                           ("Circled fingerings and written-in accidentals show up in the score.", L["s5sub"]),
                           (">On paper</div>", f">{L['l1']}</div>"), (">In NoteScan</div>", f">{L['l2']}</div>")],
        "06_practice.html": [("Included in NoteScan Pro", L["pro"]),
                             ("Practice one hand<br><span class=\"hl\">at a time.</span>", f"{L['s6a']}<br><span class=\"hl\">{L['s6b']}</span>"),
                             ("Loop any bars and change the tempo.", L["s6sub"]),
                             ("</svg>Left / right hand on or off</div>", f"</svg>{L['f1']}</div>"),
                             ("</svg>Loop any bars</div>", f"</svg>{L['f2']}</div>"),
                             ("</svg>Tempo up or down</div>", f"</svg>{L['f3']}</div>")],
        "07_library.html": [("Included in NoteScan Pro", L["pro"]),
                            ("Multiple pages<br><span class=\"hl\">and PDF files.</span>", f"{L['s7a']}<br><span class=\"hl\">{L['s7b']}</span>"),
                            ("Shoot several pages in a row or open a PDF. Playback can also follow the original photo.", L["s7sub"])],
        "feature.html": [("Scan sheet music.<br>Hear it played.", f"{L['s1a']}<br>{L['s1b']}"),
                         ("Sheet music scanner · works offline", L["fsub"])],
    }

def size(name):
    return "1024,500" if name.startswith("feature") else "1080,1920"

def build(lang):
    L = T[lang]
    missing = [k for k in KEYS if k not in L]
    if missing:
        raise SystemExit(f"{lang}: fehlende Schlüssel {missing}")
    os.makedirs(os.path.join(OUT, lang), exist_ok=True)
    rtl = lang == "ar"
    for name, pairs in repl_for(L).items():
        html = open(os.path.join(SRC, name), encoding="utf-8").read()
        for a, b in pairs:
            if a not in html:
                raise SystemExit(f"{name}: Vorlagentext nicht gefunden: {a[:40]}")
            html = html.replace(a, b)
        shot = f"img/play_{lang}.png"  # App-Aufnahme in der Sprache (26.12.2026), sonst die englische
        if name in ("01_hero.html", "feature.html") and os.path.exists(os.path.join(SRC, shot)):
            html = html.replace('data-shot="img/play.png"', f'data-shot="{shot}"')
        if rtl:
            html = html.replace('<div class="txt">', '<div class="txt" dir="rtl" style="text-align:right">')
        if lang in ("hi-IN", "th"):  # hohe Zeichen: Überschriftzeilen brauchen mehr Abstand
            html = html.replace("</style>", ".h { line-height: 1.22 !important; }</style>", 1)
        if name in ("01_hero.html", "feature.html"):  # zu breite Überschriften verkleinern statt umbrechen/ins Notenblatt laufen
            css = ".h { white-space: nowrap; }"
            if lang in ("ja-JP", "zh-CN", "ko-KR"):
                css += " .h { line-height: 1.14 !important; } .sub { word-break: keep-all; }" if lang == "ko-KR" else " .h { line-height: 1.14 !important; }"
            if rtl and name == "feature.html":  # sonst steht der Punkt auf der falschen Seite
                css += " .h, .sub { direction: rtl; text-align: left; }"
            html = html.replace("</style>", css + "</style>", 1).replace("</body>", """<script>document.fonts.ready.then(() => {
  const h = document.querySelector('.h'), r = document.createRange(); r.selectNodeContents(h);
  const b = r.getBoundingClientRect().width, m = %d; if (b > m) h.style.fontSize = parseFloat(getComputedStyle(h).fontSize) * m / b + 'px';
})</script></body>""" % (505 if name == "feature.html" else 925), 1)
        tmp = os.path.join(SRC, f"_tmp_{lang}_{name}")
        open(tmp, "w", encoding="utf-8").write(html)
        out = os.path.join(OUT, lang, name.replace(".html", ".png"))
        subprocess.run([CHROME, "--headless=new", "--disable-gpu", "--hide-scrollbars", "--force-device-scale-factor=1",
                        "--allow-file-access-from-files", "--virtual-time-budget=3000", f"--window-size={size(name)}",
                        f"--screenshot={out}", "file:///" + tmp.replace("\\", "/")], capture_output=True)
        os.remove(tmp)
    print(lang, "fertig")

if __name__ == "__main__":
    langs = sys.argv[1:] or list(T)
    for lg in langs:
        build(lg)
