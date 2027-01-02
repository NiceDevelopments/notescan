package com.nicedevelopments.vomblatt.model

import java.text.Normalizer
import kotlin.math.abs

/** Was der gedruckte Name über eine Stimme sagt: passender Klang und Transposition. */
object PartNames {
    /** Klang und Transposition; Kontrabass und Gitarre klingen eine Oktave tiefer, als sie notiert sind. */
    data class Known(val sound: Instrument, val shift: Shift? = null)

    /**
     * Eine Bauart. [base]: Transposition ohne Angabe einer Stimmung. [from]: tiefste Lage in Halbtönen, wenn eine Stimmung dabeisteht –
     * „in Es“ heißt bei der Klarinette eine kleine Terz höher, beim Altsaxophon eine große Sexte tiefer; ohne [from] legt die Bauart alles fest.
     * [brass]: tiefes Blech, transponiert nur im Violinschlüssel, „in C“ gar nicht.
     */
    private class Kind(pattern: String, val sound: Instrument, val base: Shift? = null, val from: Int? = null, val brass: Boolean = false) {
        val pattern = Regex(pattern)
    }

    private val C_FLAT = Shift(-1, 0)          // Ces-Flöte der Spielmannszüge
    private val B_FLAT = Shift(-2, -1)
    private val IN_A = Shift(-3, -2)
    private val IN_F = Shift(-7, -4)
    private val F_FLAT = Shift(-8, -4)         // Altflöte der Spielmannszüge
    private val E_FLAT = Shift(-9, -5)
    private val OCTAVE = Shift(-12, -7)
    private val TENOR = Shift(-14, -8)
    private val BARITONE = Shift(-21, -12)
    private val SUB = Shift(-26, -15)

    /** Beides muss vorkommen, die Reihenfolge ist je Sprache anders („Bassklarinette“, „clarinette basse“). */
    private fun both(a: String, b: String) = "^(?=.*(?:$a))(?=.*(?:$b))"

    // Lagen in allen Sprachen; geprüft wird immer die Schreibweise nach [plain]: klein, ohne Akzente und Umlautpunkte
    private const val CONTRA = "contr[aeo] ?b|kontra ?b|double ?bass|doble ?bajo|subkontra|контрабас|コントラバス|低音倍|콘트라베이스"
    private const val BASS = "\\bba(s|j[oa]\\b|ix[oa]?\\b)|\\bbazs|бас|バス|低音|베이스"
    private const val BARI = "\\bbar[iy]?t|\\bbari?\\b|баритон|バリトン|上低音|바리톤"
    private const val TEN = "\\bten(or|\\b)|тенор|テナー|次中音|테너"
    private const val ALT = "\\balt|contralt|альт|アルト|中音|알토"
    private const val SOP = "\\bsop|сопрано|ソプラノ|高音|소프라노"
    private const val SMALL = "pic+ol|pikkol|petite|requint|\\bes ?[ck]lar|klein|sopranin|sopraniin|malyj|малый|ピッコロ|피콜로"
    private const val SAX = "sarruso|サキソ|sa[xk]s?(?![hkt]|or\\b|ot|co|we)|saks(?!h)|sas+ofon|sausofon|szaxof|саксо|サックス|サクソ|萨克斯|薩克斯|색소폰|ساكس|แซก"
    private const val CLARINET = "[kc]lar[iy]n|klarn|klanet|\\b[ck]lar?\\b|\\b[ck]l\\b|кларнет|クラリネット|单簧管|單簧管|클라리넷|كلارينيت|คลาริเน"
    private const val TRUMPET = "tr[uo]m+pet|tr[uo]mpet|trombet|\\btromb[ae]s?\\b|trombit|\\btrabk|\\btrub[ky]|\\btr[pb]t?\\b(?<!trb)|\\btpt|drom+et|труб|トランペット|小号|小號|트럼펫|ترومب|ทรัมเป็ต|तुरही"
    private const val FANFARE = "fanfar|фанфар|cavalerie|caballeria"
    private const val CORNET = "\\b[ck]ornett?[aei]?s?\\b|soprankornet|altkornet|^pistons?\\b|корнет|コルネット|短号|短號|코넷"
    private const val FLUGEL = "kuhlohorn|bygelhorn|\\bsignalhorn|signaalitorvi|ビューグル|fl[uy]e?gel?h?h?or|flugelhoorn|flyygel|buglehorn|\\bbugel|\\bbugle|blue?ggelhorn|fl?iscorn|flicorno (sop|in\\b|1|2|$)|\\bflicorno$|флюгель|skrzydlowk|kridlovk|szarnykurt|フリューゲル|富鲁格|플루겔|\\bflhn?\\b"
    private const val HIGH_BRASS = "$TRUMPET|$FANFARE|$CORNET|$FLUGEL|\\bclairon"
    private const val HORN = "\\bhorn|horns?\\b|\\bcorn[oie]\\b|\\bcors?\\b|\\btrompas?\\b|hoorn|\\bh(or)?n\\b|валторн|\\brohy?\\b|\\brog\\b|\\brogi\\b|waltorn|\\bhorn[ay]\\b|torvi\\b|\\bkurt\\b|ホルン|圆号|圓號|法国号|法國號|호른|هورن|ฮอร์น"
    private const val LOW_BRASS = "tenor ?h(o+)rn|tenorovy roh|tenorsaxh|euphon|eufon|bombardino|bar[iy]ton[eo]? ?h|baritonkurt|baritonitorvi|baritontub|tenortub|tuba tenor|saxh?or|sakshorn|saxtorvi|эуфон|эвфон|эфон|тенорхорн|ユーフォ|次中音号|次中音號|유포니움"
    private const val TROMBONE = "tr[o]mbo+n|posaun|\\bbasun|dragbasun|trekkbasun|puzon|pozou?n|pozaun|pasuuna|harsona|schuiftromp|\\btrbn?\\b|\\btbn\\b|\\bpos\\b|тромбон|トロンボーン|长号|長號|트롬본|ترومبون|ทรอมโบน"
    private const val TUBA = "\\btub[ae]|tuba\\b|tuuba|sousa|susa[fp]|susafon|soubass|szouszaf|suzafon|[hc]elikon|\\bhelic[oa]n|heligon|bombard|cimbasso|blaas ?bas|туба|сузаф|геликон|チューバ|スーザ|大号|大號|튜바"
    private const val RECORDER = "recorder|rekorder|blo[ck]+ ?f|dolce|\\ba bec|dulce|de pico|de bisel|flauta doce|zobcov|prosty|nokkahuil|furulya|garklein|блок ?ф|リコーダー|竖笛|豎笛|리코더"
    private const val FLUTE = "fl[uo]i?t|flaut|fl[oa]j?i?y?j?te?\\b|flojt|floyt|\\bflet|fletn|huilu|fluit|fuvola|\\bsuling|seruling|\\bfl\\b|\\bfife|\\bfifre|pifano|pifaro|piffero|pfeife|флейт|フルート|长笛|長笛|플루트|فلوت|ฟลู|बासुरी|बाँसुरी"
    private const val OBOE = "\\bobo[aei]?s?\\b|oboe|hautbo|haut bois|\\bobo[ij]|\\bhobo|гобо|オーボエ|双簧管|雙簧管|오보에|\\bob\\b"
    private const val AMOUR = "amo[ur]|milosn|karleks|liebes|lemmen|д амур|дамур"
    private const val BASSOON = "fagot|bas+o+n\\b|фагот|ファゴット|バスーン|巴松|大管|바순|\\bfg\\b|\\bfag\\b|\\bbsn\\b"

    /** Der Reihe nach, das Besondere vor dem Allgemeinen: „Bassklarinette“ vor „Klarinette“ vor „Bass“. Sprachen: Quellen in docs/instrumentnamen.md. */
    private val KINDS: List<Kind> = listOf(
        // Saxophone: Die Bauart legt die Stimmung fest
        Kind(both(SAX, "sopranin|sopraniin|сопранино"), Instrument.ALTOSAX, Shift(3, 2)),
        Kind(both(SAX, "soprillo|pic+ol"), Instrument.ALTOSAX, Shift(10, 6)),
        Kind(both(SAX, "mezzo"), Instrument.ALTOSAX, IN_F),
        Kind(both(SAX, SOP), Instrument.ALTOSAX, B_FLAT),
        Kind(both(SAX, CONTRA), Instrument.ALTOSAX, Shift(-33, -19)),
        Kind(both(SAX, BARI), Instrument.ALTOSAX, BARITONE),
        Kind(both(SAX, BASS), Instrument.ALTOSAX, SUB),
        Kind(both(SAX, "\\bc ?(mel|ten|sax)|c melod|tenor en ut"), Instrument.ALTOSAX, OCTAVE),
        Kind(both(SAX, TEN), Instrument.ALTOSAX, TENOR),
        Kind(both(SAX, ALT), Instrument.ALTOSAX, E_FLAT),
        Kind("sarruso", Instrument.ALTOSAX, B_FLAT),
        Kind("^c melod", Instrument.ALTOSAX, OCTAVE),
        Kind(SAX, Instrument.ALTOSAX, E_FLAT, -17),
        // Klarinetten
        Kind("bas+et+ ?h|corn[oi] di bas+et+|cor de basset|бассетгорн|basetorn|(rozek|roh) baset|basetovy roh|bas+et+itorvi|バセットホルン", Instrument.CLARINET, IN_F, -12),
        Kind(both(CLARINET, "bas+et"), Instrument.CLARINET, IN_A, -6),
        Kind("^(?!.*clarinett[oi])(?=.*(?:$CLARINET))(?=.*([ck]ontra ?al|contralto))", Instrument.CLARINET, BARITONE, -26),
        Kind(both(CLARINET, "$CONTRA|pedal"), Instrument.CLARINET, SUB, -26),
        Kind("\\bclarone|" + both(CLARINET, BASS), Instrument.CLARINET, TENOR, -17),
        Kind(both(CLARINET, ALT), Instrument.CLARINET, E_FLAT, -17),
        Kind(both(CLARINET, SMALL) + "|\\brequint", Instrument.CLARINET, Shift(3, 2), 0),
        Kind(CLARINET, Instrument.CLARINET, B_FLAT, -6),
        // Doppelrohrblatt
        Kind("engl\\w* ?h(o+)rn|cor angl|corno? ingl|corne ing|engelse? ?h(o+)rn|engelskt? ?horn|englannintorvi|английск|anglicky roh|rozek ang|\\balt+o? ?h?obo|angolkurt|イングリッシュ|コーラングレ|コール アングレ|英国管|英國管|잉글리시", Instrument.OBOE, IN_F),
        Kind("heckelphon|" + both(OBOE, "$BASS|$BARI"), Instrument.OBOE, OCTAVE),
        Kind(both(OBOE, AMOUR), Instrument.OBOE, IN_A),
        Kind(both(OBOE, "caccia"), Instrument.OBOE, IN_F),
        Kind(OBOE, Instrument.OBOE),
        Kind(both(BASSOON, "contr[aeo]|kontra|double|контр|コントラ|콘트라"), Instrument.CELLO, OCTAVE),
        Kind(BASSOON, Instrument.CELLO),
        // Hohes Blech und seine tiefen Verwandten
        Kind(both(HIGH_BRASS, "pic+ol|pikkol|\\bpicc?\\b|\\bbach|пикколо|піколо|ピッコロ|피콜로") + "|\\btrombino\\b", Instrument.TRUMPET, Shift(10, 6), 5),
        Kind("баскридл|bas(ova|k|s)? ?kridlovk", Instrument.TUBA, TENOR, -17, brass = true),
        Kind(both("$TRUMPET|$FANFARE|$CORNET|\\bfl[uy]e?gelh", BASS), Instrument.TRUMPET, TENOR, -17),
        Kind(both("$TRUMPET|$FANFARE|$CORNET|\\bfl[uy]e?gelh", ALT), Instrument.TRUMPET, E_FLAT, -17),
        Kind(both("$TRUMPET|$FANFARE|$CORNET|\\bfl[uy]e?gelh", TEN), Instrument.TRUMPET, TENOR, -17),
        Kind(both("saxh?or", SOP), Instrument.TRUMPET, B_FLAT, -6),
        Kind(both(CORNET, SOP), Instrument.TRUMPET, Shift(3, 2), -6),
        // Hörner und Tuben
        Kind("wagner|waldhorntub|bayreuth|tubovy roh|вагнер|байрейт", Instrument.HORN, null, -7),   // B oder F, je nach Ausgabe klingend – ohne Angabe nicht raten
        Kind("mell?o(ph|f)|melafon|мелофон|corhoorn|stellahoorn|メロフォ|멜로폰", Instrument.HORN, IN_F, -12),
        Kind("\\balt+o? ?(h(o+)rn|torvi)|saxhorn alt|saxor alt|cor alto|trompa alt|flicorn[oi] contralt|altofikleid|альтгорн|peck ?horn|アルトホルン|アルト ホルン|中音号|中音號|알토호른", Instrument.HORN, E_FLAT, -17),
        Kind("flicorn[oi] (contrab|basso grave)", Instrument.TUBA, null, -26, brass = true),
        Kind("$LOW_BRASS|flicorn[oi] (ten|bar|bas)", Instrument.TUBA, TENOR, -17, brass = true),
        Kind(TROMBONE, Instrument.TROMBONE, null, -23, brass = true),
        Kind(HIGH_BRASS, Instrument.TRUMPET, B_FLAT, -6),
        Kind(TUBA, Instrument.TUBA, null, -26, brass = true),
        Kind("parforce|trompe de chasse|trompes de chasse", Instrument.HORN, E_FLAT, -12),
        Kind("jagdhorn|jagdhorner|pless|post ?h(o+)rn|cor postal|corno postale|corneta de posta", Instrument.HORN, B_FLAT, -6),
        Kind(both(HORN, "\\bbasso|\\btief|\\bgrave\\b|\\bbas\\b|\\blow\\b"), Instrument.HORN, TENOR, -17),
        Kind(both(HORN, "\\balto\\b|\\bhoch|\\bhigh\\b|\\bacuto|\\baigu"), Instrument.HORN, B_FLAT, -5),
        Kind(HORN, Instrument.HORN, IN_F, -12),
        // Flöten
        Kind(both(RECORDER, "."), Instrument.RECORDER),
        Kind(both(FLUTE, AMOUR), Instrument.FLUTE, B_FLAT, -6),
        Kind("pic+ol|pikkol|pikola|\\bpiccol|\\bpikol|ottavin|octavin|flauti[nm]|petite flut|kl(eine)? fl|малая фл|пикколо|ピッコロ|短笛|피콜로|بيكولو|พิคโคโล", Instrument.FLUTE, Shift(12, 7), 10),
        Kind(both(FLUTE, "[ck]ontra ?al"), Instrument.FLUTE, Shift(-17, -10)),
        Kind(both(FLUTE, CONTRA), Instrument.FLUTE, Shift(-24, -14)),
        Kind(both(FLUTE, BASS), Instrument.FLUTE, OCTAVE),
        Kind(both(FLUTE, ALT), Instrument.FLUTE, Shift(-5, -3), -12),
        Kind(FLUTE, Instrument.FLUTE, null, -6),
        // Streicher und Saiten
        Kind("^e bass|e ?bass(gitarre)?$(?<=^e ?bass)|bass? ?guit|bassgit|basgit|bas(ove|owa)? (kytar|gitar)|electric bass|baj[oa] electric|bas+e electri|basso elettric|baixo eletric|elbas|sahkobasso|бас ?гит|ベースギター|エレキベース|电贝斯|電貝斯|베이스 기타", Instrument.BASS, OCTAVE),
        Kind("$CONTRA|contra ?bb?(a|aj)|contrabaix|string bass|upright bass|stehbass|bassgeige|\\bstabass?\\b|nagybogo|laskibasso|kontrabas|コントラ|低音提琴|倍大提琴|콘트라|더블베이스|\\bkb\\b", Instrument.DOUBLEBASS, OCTAVE),
        Kind("\\bgit|guit|gitar|\\bviolao|chitarr|kitara|kytar|гитар|ギター|吉他|기타|جيتار|กีตาร์|गिटार", Instrument.STEEL, OCTAVE),
        Kind("[vw]iol[io]n?c[eh]|cell[oi]|\\bcelo\\b|\\bvlc|\\bvcl?\\b|wiolonczel|violoncel|sello\\b|csello|виолончел|チェロ|大提琴|첼로|تشيلو|เชลโล", Instrument.CELLO),
        Kind("\\bviol[ae]\\b|\\bviolas\\b|bratsch|\\bbratsj|\\bbratch|\\bvla\\b|\\balto\\b(?=.*violon)|altowk|altviool|altviolin|alttoviulu|bracs|альт|ヴィオラ|ビオラ|中提琴|비올라|فيولا|วิโอลา", Instrument.CELLO),
        Kind("viol[io]n|violin|violon|viool|viulu|geige|fiddle|\\bfiol|skrzyp|housl|husle|hegedu|\\bvln?\\b|\\bvni?\\b|\\bbiola\\b|скрипк|ヴァイオリン|バイオリン|小提琴|바이올린|كمان|ไวโอลิน|वायलिन", Instrument.VIOLIN),
        Kind("string|streicher|\\barchi\\b|cordes|cuerdas|cordas|strijkers|strakar|strykere|strygere|jouset|smyczk|smycce|струнн|弦楽|弦乐|弦樂|현악", Instrument.STRINGS),
        Kind("ukulele|mandolin|banjo", Instrument.STEEL),
        // Tasten, Stäbe und der Rest: transponieren nicht
        Kind("harpsichord|cembal|clave[cs]+i|klavesimb|klawesyn|cravo|клавесин|チェンバロ|羽管键琴|大键琴|하프시코드", Instrument.HARPSICHORD),
        Kind("mundharm|harmonica|armonica(?! de metal)|gaita de boca|huuliharp|munspel|munnspill|harmonijka|foukaci harm|губная", Instrument.HARMONICA),
        Kind("\\bharp|\\bharfe|\\barpa|арфа|ハープ|竖琴|豎琴|하프", Instrument.HARP),
        Kind("\\borg[aeu]|orgel|\\burkut|varhan|орган|オルガン|管风琴|管風琴|오르간", Instrument.ORGAN),
        Kind("akk?ord[ie]on|a[ck]+ordi?on|fisarmonic|acorde|dragspel|trekkspill|harmonikka|аккордеон|баян|アコーディオン|手风琴|手風琴|아코디언", Instrument.ACCORDION),
        Kind("vibra|вибрафон|ビブラフォン|비브라폰", Instrument.VIBRAPHONE),
        Kind("marimba|xylo|xilof|silofon|ksylof|маримб|ксилоф|マリンバ|木琴|마림바|실로폰", Instrument.MARIMBA),
        Kind("glockensp|\\bbells\\b|\\blyr[ae]\\b|\\blira\\b|klockspel|klokk?enspel|klokkesp|kellopeli|metal+ofon|metallophon|campanell|carillon|колокольч|dzwonki|zvonkohr|harangjatek|グロッケン|钟琴|鐘琴|글로켄", Instrument.GLOCKENSPIEL, null, -6),
        Kind("piano|klavier|clavier|klaver|flugel|flygel|keyboard|fortepian|zongora|фортепиано|рояль|ピアノ|钢琴|鋼琴|피아노|بيانو|เปียโน|पियानो", Instrument.PIANO),
        Kind("sopran|mezzo|\\balto?\\b|\\btenore?\\b|bar[iy]ton|\\bbass[oe]?\\b|\\bchor|choir|gesang|vocal|\\bsatb\\b|\\bcoro\\b|choeur|сопрано|тенор|хор|合唱|합창", Instrument.CHOIR),
    )

    /** Mit einer Stimmung daneben meint „Bass in B“ die Tuba und „Bariton in B“ das Baritonhorn, nicht die Singstimme. */
    private val BASS_TUBA = Kind("^\\W*(\\d|bas(s|so|si|se|ses)?\\b|baj[oa]s?\\b|baix[oa]s?\\b)", Instrument.TUBA, null, -26, brass = true)
    private val BARITONE_HORN = Kind("bar[iy]ton", Instrument.TUBA, TENOR, -17, brass = true)
    /** „1. Stimme in B“, „Melodie in Es“: übliche Lage zu der Stimmung, ein bestimmtes Instrument steht nicht da. */
    private val ANY = Kind("stimme|partie|\\bpart[ei]?\\b|voice|voix|\\bvoc[ei]\\b|\\bvoz\\b|melod|\\bstemm?a?\\b", Instrument.TRUMPET, null, -9)

    /** Klein und ohne Akzente: „Flûte à bec“ → „flute a bec“, „Skrzydłówka“ → „skrzydlowka“. Andere Schriften bleiben, wie sie sind. */
    private fun bare(s: String): String = buildString {
        for (c in s) when (c) {
            'ß' -> append("ss"); 'ø' -> append('o'); 'Ø' -> append('O'); 'æ' -> append("ae"); 'œ' -> append("oe"); 'Œ' -> append("Oe"); 'Æ' -> append("Ae")
            'ł' -> append('l'); 'Ł' -> append('L'); 'đ' -> append('d'); 'ı' -> append('i'); '’' -> append('\'')
            in '\u00C0'..'\u024F' -> append(Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0])
            else -> append(c)
        }
    }
    private val SEPARATORS = Regex("[\\s\\-–—_.,:;'()\\[\\]]+")
    private fun plain(s: String) = bare(s).lowercase().replace("・", "").replace(SEPARATORS, " ").trim()

    /** „(wie Hornstimme)“, „(auch Tenorflöte)“: sagt etwas über ein anderes Instrument. Eine Stimmung oder ein Schlüssel in Klammern bleibt. */
    private val BRACKETS = Regex("\\(([^)]*)\\)?")
    private fun own(name: String) = BRACKETS.replace(name) { m -> if (tuning("x " + m.value) != null && kind(m.groupValues[1]).let { it == null || it.sound == Instrument.CHOIR } || Regex("^(sop|alt|ten|bar|bas)\\w*$").matches(plain(m.groupValues[1])) || CLEF_WORDS.containsMatchIn(plain(m.value))) m.value else " " }
    private val CLEF_WORDS = Regex("\\bt ?c\\b|\\bb ?c\\b|clef|schlussel|cle de|chiave|clave|nyckel|nokkel|sleutel")

    private fun kind(name: String): Kind? = plain(name).let { n -> KINDS.firstOrNull { it.pattern.containsMatchIn(n) } }

    fun known(name: String): Known? {
        if (name.trim().length !in 2..48) return null
        val n = own(name)
        val key = tuning(n)?.first
        val k = named(n, key) ?: return null
        val base = k.base ?: if (k.sound == Instrument.TROMBONE && Regex("\\bt ?c\\b|treble clef").containsMatchIn(plain(n))) TENOR else null
        if (key == null) return Known(k.sound, base)
        val inC = key.semitones == 0
        return Known(k.sound, when {
            k.from == null -> base?.takeIf { !inC || it.fifths == 0 }
            inC && k.brass -> null
            else -> shift(key, k.from)
        })
    }

    private fun named(n: String, key: Tuning?): Kind? {
        val p = plain(n)
        val k = KINDS.firstOrNull { it.pattern.containsMatchIn(p) }
        val brass = key != null || CLEF_WORDS.containsMatchIn(p)
        return when {
            k?.sound == Instrument.CHOIR && brass && BARITONE_HORN.pattern.containsMatchIn(p) -> BARITONE_HORN
            (k == null || k.sound == Instrument.CHOIR) && key != null && Regex("\\bbas(s|so|si|se|ses)?\\b|\\bbaj[oa]s?\\b|\\bbaix[oa]s?\\b").containsMatchIn(p) -> BASS_TUBA
            k == null && key != null && ANY.pattern.containsMatchIn(p) -> ANY
            // englisch „Tenor Horn“ (Es, zwei Wörter) ist das deutsche Althorn, „Tenorhorn“ steht in B
            k != null && key == null && Regex("\\btenor horns?\\b").containsMatchIn(p) && !Regex("(?i)tenor-h").containsMatchIn(n) -> KINDS.first { it.base == E_FLAT && it.sound == Instrument.HORN }
            else -> k
        }
    }

    /** Stimmung: Halbtöne über C und Stammton. „B“ ist auf Instrumenten immer das tiefe H, auch wenn die Texterkennung das ♭ verliert. */
    private class Tuning(val semitones: Int, val step: Int)

    // „B♭“, „Bb“, „B-flat“, „B>“ (so liest die Texterkennung das ♭), „Es“, „Ess“ (nordisch), „Esz“ (ungarisch), „Bes“ (niederländisch), „Ces“, „Fis“, „F“
    private const val LETTER = "[A-H](?:[♭>»°]|b(?![a-z])|[ -]?[Ff]lat\\b|♯|#|[ -]?[Ss]harp\\b)|(?:Ces|Des|Es|Fes|Ges|As|Bes|Hes)[sz]?(?![a-z])|(?:Cis|Dis|Fis|Gis|Ais)[sz]?(?![a-z])|[A-H](?![A-Za-z♭♯])"
    private const val LATIN = "(?:do|ut|re|mi|fa|sol|la|si)(?:[ -]?(?:♭|b(?![a-z])|bemol(?:le|es)?|♯|#|diese|diesis|sostenido|sustenido|natur(?:el|ale|al)))?(?![A-Za-z♭♯#])"
    private const val LATIN_FLAT = "(?:do|re|mi|sol|la|si)[ -]?(?:♭|b(?![a-z])|bemol(?:le|es)?)(?![A-Za-z])"
    private const val NUMBER = "(?:\\d+(?:st|nd|rd|th|er|e|re|ere|eme|o|a|ª|º)?\\.? *|I{1,3}V?\\.? +)?"
    /** „B-Trompete“, „E♭ Horn“, „1. Es-Klarinette“ */
    private val KEY_BEFORE = Regex("^\\W*$NUMBER(?:(?i:solo|high|low|hohe|tiefe|kleine|lead|first|second|third|erste|zweite|dritte)[ -]+)?((?:$LETTER))(?: ?- ?| +)(?=[A-Za-z]{2})")
    /** „Sib Trompette“ – ein „La“ oder „Do“ allein wäre ein Artikel */
    private val LATIN_BEFORE = Regex("^\\W*$NUMBER((?i:$LATIN_FLAT))(?: ?- ?| +)(?=[A-Za-z]{3})")
    /** „Horn in Es“, „Trompete (B)“, „Clarinette en Si♭“, „Trompet in bes“ */
    private val KEY_AFTER = Regex("(?:\\b(?:[Ii]n|[Ee]n|[Ee]m|IN|EN|EM|i) +|\\( *(?:in +|en +|em +)?)((?:$LETTER)|(?:bes|es|as|des|ges|ces|fes|cis|dis|fis|gis|ais)(?![a-z])|(?i:$LATIN))")
    /** „Trompete B“, „Altflöte Fes“, „Clarinette Sib“ */
    private val KEY_LAST = Regex("(?<=[A-Za-z.]{2} |\\d |\\d\\. )((?:$LETTER)|(?i:$LATIN_FLAT)|(?:Do|Ut|Re|Fa|Sol|La))(?= *[\\d.+&/)]*$| +(?:[I1-9]+|TC|BC|T\\.C\\.|B\\.C\\.)\\b)")
    private val RUSSIAN = Regex("(до|ре|ми|фа|соль|ля|си)([ -]бемоль|[ -]диез)?(?![а-я])")
    private val JAPANESE = Regex("(変)?([ハニホヘトイロ])調?(?=管|調)|(変)([ハニホヘトイロ])")
    private val CHINESE = Regex("(降)?([A-G])[调調]")
    private val ARABIC = Regex("(دو|ري|مي|فا|صول|لا|سي)( بيمول)")
    private val NATURAL = intArrayOf(0, 2, 4, 5, 7, 9, 11)

    /** Gedruckte Stimmung samt ihrer Stelle in [bare] („Horn in Es“ → Es). */
    private fun tuning(name: String): Pair<Tuning, IntRange>? {
        val n = bare(name)
        KEY_BEFORE.find(n)?.let { m -> return tuned(m.groupValues[1], leading = true) to m.range }
        LATIN_BEFORE.find(n)?.let { m -> return tuned(m.groupValues[1]) to m.range }
        KEY_AFTER.find(n)?.let { m -> return tuned(m.groupValues[1]) to m.range }
        CHINESE.find(n)?.let { m -> return tuned(m.groupValues[2] + if (m.groupValues[1].isEmpty()) "" else "♭") to m.range }
        KEY_LAST.find(n)?.let { m ->
            // „Flute B“ ist die zweite Flöte; Geigen und Sänger heißen auch so
            val alone = m.groupValues[1].length == 1
            if (!alone || Regex("$HIGH_BRASS|$CLARINET|$HORN|$TROMBONE|$TUBA|$SAX|$LOW_BRASS|\\bbass\\b|bar[iy]ton").containsMatchIn(plain(n.substring(0, m.range.first)))) return tuned(m.groupValues[1]) to m.range
        }
        RUSSIAN.find(n.lowercase())?.takeIf { it.groupValues[2].isNotEmpty() || Regex("(^|[ (])(in|в|строй) *$").containsMatchIn(n.lowercase().substring(0, it.range.first)) }?.let { m ->
            return note(listOf("до", "ре", "ми", "фа", "соль", "ля", "си").indexOf(m.groupValues[1]), "бем" in m.groupValues[2], "диез" in m.groupValues[2]) to m.range
        }
        JAPANESE.find(n)?.let { m ->
            val flat = m.groupValues[1].isNotEmpty() || m.groupValues[3].isNotEmpty()
            return note("ハニホヘトイロ".indexOf(m.groupValues[2] + m.groupValues[4]), flat) to m.range
        }
        ARABIC.find(n)?.let { m -> return note(listOf("دو", "ري", "مي", "فا", "صول", "لا", "سي").indexOf(m.groupValues[1]), true) to m.range }
        return null
    }

    /** Nennt der Name eine Stimmung auf B oder H? −1 = B (international B♭), 0 = H (international B), sonst null. */
    fun bTuning(name: String): Int? = if (name.trim().length !in 2..48 || known(name) == null) null else tuning(own(name))?.first?.takeIf { it.step == 6 }?.let { it.semitones - 11 }?.takeIf { it in -1..0 }

    private fun note(step: Int, flat: Boolean, sharp: Boolean = false) = Tuning(NATURAL[step] + if (flat) -1 else if (sharp) 1 else 0, step)

    private fun tuned(key: String, leading: Boolean = false): Tuning {
        val k = key.lowercase()
        Regex("^(do|ut|re|mi|fa|sol|la|si)(.*)$").find(k)?.takeIf { k != "a" && k.length > 1 }?.let { m ->
            return note(listOf("do", "re", "mi", "fa", "sol", "la", "si").indexOf(m.groupValues[1].replace("ut", "do")), Regex("♭|b").containsMatchIn(m.groupValues[2]), Regex("♯|#|dies|sost|sust").containsMatchIn(m.groupValues[2]))
        }
        val step = "cdefgah".indexOf(k[0]).let { if (it < 0 || k[0] == 'b') 6 else it }
        val rest = k.substring(1)
        val sharp = rest.startsWith("is") || '♯' in rest || '#' in rest || "sharp" in rest
        return when {
            k[0] == 'b' -> Tuning(10, 6)
            sharp -> Tuning(NATURAL[step] + 1, step)
            // „E Horn“: Das ♭ ist verloren gegangen; echte E-Stimmungen heißen „Horn in E“
            rest.isNotEmpty() || k == "e" && leading -> Tuning(NATURAL[step] - 1, step)
            else -> Tuning(NATURAL[step], step)
        }
    }

    private fun shift(k: Tuning, from: Int): Shift? {
        val octaves = Math.floorDiv(from + 11 - k.semitones, 12)
        val c = k.semitones + 12 * octaves
        return Shift(c, k.step + 7 * octaves).takeIf { c != 0 }
    }

    /**
     * Transposition nach Name, Schlüssel und gedruckter Tonart: Tiefes Blech transponiert nur im Violinschlüssel, die Bassklarinette steht im
     * Bassschlüssel eine Oktave tiefer notiert, und die 8 unter dem Schlüssel nimmt die Oktave schon vorweg. „Altflöte“ mit vier und mehr
     * Kreuzen ist die in Fes aus dem Spielmannszug, nicht die große in G.
     */
    internal fun shiftFor(name: String, clef: Clef?, fifths: Int = 0): Shift? {
        val n = own(name)
        val key = tuning(n)?.first
        val k = named(n, key) ?: return null
        var s = known(name)?.shift
        if (k.sound == Instrument.FLUTE && key == null && fifths >= 4) {
            val p = plain(n)
            if (s == Shift(-5, -3)) s = F_FLAT else if (s == null && Regex("$TEN|$SOP").containsMatchIn(p)) s = C_FLAT
        }
        val low = clef == Clef.BASS || clef == Clef.TENOR || clef == Clef.BASS_8 || clef == Clef.ALTO
        return when {
            s == null -> null
            low && (k.brass || k.sound == Instrument.ALTOSAX) -> null
            low && k.sound == Instrument.CLARINET && s.chromatic <= -12 || clef == Clef.TREBLE_8 && s.chromatic <= -7 -> Shift(s.chromatic + 12, s.diatonic + 7).takeIf { it.chromatic != 0 }
            else -> s
        }
    }

    /** Übliche Schreibweisen im Druck, an denen verlesene Namen gemessen werden („Altax“, „Tenor Sar“). */
    private val SPELLINGS = listOf(
        "Altsax", "Altsaxophon", "Altsaxofon", "Alto Sax", "Alto Saxophone", "Tenorsax", "Tenorsaxophon", "Tenor Sax", "Tenor Saxophone", "Baritonsax", "Baritonsaxophon",
        "Baritone Sax", "Baritone Saxophone", "Sopransax", "Sopransaxophon", "Soprano Sax", "Soprano Saxophone", "Saxophon", "Saxophone", "Trompete", "Trompeten", "Trumpet",
        "Trumpets", "Fanfare", "Horn", "Althorn", "Es-Horn", "Tuba", "Tuben", "Tromba", "Trombe", "Trompette", "Trompeta", "Cornet", "Kornett", "Flügelhorn", "Flugelhorn", "Posaune", "Posaunen", "Trombone", "Trombones", "Tromboni",
        "Bassposaune", "Bass Trombone", "Waldhorn", "Hörner", "Horns", "French Horn", "Corni", "Tenorhorn", "Bariton", "Baritone", "Euphonium", "Klarinette", "Klarinetten",
        "Clarinet", "Clarinets", "Clarinetto", "Clarinetti", "Clarinette", "Clarinete", "Bassklarinette", "Bass Clarinet", "Flöte", "Flöten", "Flute", "Flutes", "Flûte", "Flauto",
        "Flauti", "Flauta", "Piccolo", "Blockflöte", "Recorder", "Oboen", "Oboes", "Hautbois", "Englischhorn", "English Horn", "Fagott", "Fagotte", "Fagotti", "Fagotto",
        "Bassoon", "Bassoons", "Basson", "Violine", "Violinen", "Violin", "Violins", "Violino", "Violini", "Violino principale", "Violon", "Violons", "Violín", "Geige", "Geigen",
        "Viola", "Violas", "Viole", "Bratsche", "Bratschen", "Violoncello", "Violoncelli", "Violoncelle", "Violoncelles", "Violonchelo", "Cello", "Cellos", "Celli", "Kontrabass",
        "Kontrabaß", "Kontrabässe", "Contrabass", "Contrabasso", "Contrabbasso", "Contrabbassi", "Contrebasse", "Contrabajo", "Double Bass", "Bassi", "Basso", "Gitarre", "Gitarren",
        "Guitar", "Guitare", "Guitarra", "Chitarra", "Cembalo", "Harpsichord", "Clavecin", "Klavier", "Piano", "Orgel", "Organ", "Organo", "Akkordeon", "Accordion", "Sopran",
        "Soprano", "Soprani", "Tenor", "Tenöre", "Tenore", "Tenori", "Mezzosopran", "Altos", "Glockenspiel", "Xylophon", "Xylophone", "Marimba", "Vibraphon", "Vibraphone",
    )
    private val TAIL = Regex("[ .,]+(in [A-H][A-Za-z♭b]{0,2}|([IVl1-9]+[. ]*((e|u|und|and|et|y|o|&|-|,|/)[. ]*)?)+)[. ]*$")

    /** „I. e II.“, als Buchstaben gelesen („Le li“, „l.e ll“). */
    private val FIRST_SECOND = Regex("(.{5,}?)[ .,]+[LlI1|][. ]*e[. ]*[LlI1i|]{2}[. ]*")

    /** Ein bis zwei verlesene Buchstaben berichtigen, wenn genau eine Schreibweise so nah liegt; Stimmnummern und „in B“ bleiben. */
    fun spelled(name: String): String {
        val tail = TAIL.find(name)?.value.orEmpty()
        FIRST_SECOND.matchEntire(name)?.let { return spelled(it.groupValues[1]) + " I e II" }
        val word = name.removeSuffix(tail)
        if (word.length < 5 || SPELLINGS.any { it.equals(word, true) } || worded(word) && kind(word) != null) return name
        val near = SPELLINGS.map { it to distance(it.lowercase(), word.lowercase()) }.filter { it.second <= if (word.length >= 7) 2 else 1 }
        val best = near.minOfOrNull { it.second } ?: return name
        return near.filter { it.second == best }.singleOrNull()?.let { it.first + tail } ?: name
    }

    /** Wie sicher ein gelesener Name ist: Abstand zur nächsten üblichen Schreibweise je Buchstabe (0 = genau so gedruckt). */
    fun doubt(name: String): Float {
        val word = (FIRST_SECOND.matchEntire(name)?.groupValues?.get(1) ?: name.removeSuffix(TAIL.find(name)?.value.orEmpty())).lowercase()
        if (word.count(Char::isLetter) < 3) return 1f
        if (word.length >= 5 && plain(word).split(' ').all { it in WORDS } && kind(word) != null) return 0f
        return minOf(1f, SPELLINGS.minOf { distance(it.lowercase(), word) } / word.length.toFloat())
    }

    private fun distance(a: String, b: String): Int {
        var row = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val next = IntArray(b.length + 1); next[0] = i + 1
            for (j in b.indices) next[j + 1] = minOf(next[j] + 1, row[j + 1] + 1, row[j] + if (a[i] == b[j]) 0 else 1)
            row = next
        }
        return row[b.length]
    }

    /** Gewöhnliches Instrument zu einem Unterschied der Vorzeichen (B, Es, F, Ces). */
    fun usual(fifths: Int): Shift? = when (fifths) { 2 -> B_FLAT; 3 -> E_FLAT; 1 -> IN_F; 7 -> C_FLAT; else -> null }

    /** Passende Klänge für die Stimmen ohne eigene Handknöpfe. */
    fun sounds(e: Ensemble): Map<Int, Instrument> = e.voices.associate { it.staff to (known(it.name)?.sound ?: Instrument.PIANO) }

    /** Klänge nach den gedruckten Namen, solange im Stück nichts gewählt ist – auch für die beiden Klavierzeilen („Cembalo“, „Orgel“). */
    fun preset(e: Ensemble, chosen: Sounds): Sounds {
        val keys = e.line(0)?.takeIf { chosen.parts.isEmpty() && e.line(1) != null }?.let { known(it.name)?.sound }
        return chosen.copy(right = keys ?: chosen.right, left = keys ?: chosen.left, parts = sounds(e).filter { (staff, _) -> e.voices.size > 1 || known(e.line(staff)?.name.orEmpty()) != null } + chosen.parts)
    }

    /** Umfang einer notierten Stimme neu deuten: [shifts] je System; die notierten Noten bleiben, die klingenden ändern sich. */
    fun reshift(score: Score, shifts: Map<Int, Shift?>): Score {
        val e = score.ensemble ?: return score
        if (e.lines.all { it.shift == shifts[it.staff] }) return score
        // klingende Tonart aus einer Stimme, deren notierte Vorzeichen feststehen
        val ref = e.lines.firstOrNull { it.shift == shifts[it.staff] } ?: e.lines.first()
        fun concert(m: Measure): Int = (ref.shift?.key(m.fifths) ?: m.fifths).let { shifts[ref.staff]?.concertKey(it) ?: it }
        return score.copy(
            ensemble = e.copy(lines = e.lines.map { it.copy(shift = shifts[it.staff]) }),
            measures = score.measures.map { m ->
                val key = concert(m)
                fun move(p: Pitch, staff: Int): Pitch {
                    val w = e.line(staff)?.shift?.written(p, m.fifths) ?: p
                    return shifts[staff]?.sounding(w, key) ?: w
                }
                m.copy(fifths = key, chords = m.chords.map { c ->
                    c.copy(notes = c.notes.map { it.copy(pitch = move(it.pitch, c.staff)) }, graces = c.graces.map { g -> g.map { move(it, c.staff) } })
                })
            },
        )
    }

    /**
     * Namen links neben den Systemen der ersten Zeile lesen; sagt ein Name, dass das Instrument transponiert, und passen die
     * Vorzeichen dazu, klingt die Stimme entsprechend.
     */
    fun place(score: Score, texts: List<OcrText>, systems: List<SystemGeom>): Score = placed(score, texts, systems).let { out ->
        out.copy(ensemble = out.ensemble?.let { en -> en.copy(lines = en.lines.map { it.copy(name = flatted(it.name, it.shift)) }) })
    }

    private fun placed(score: Score, texts: List<OcrText>, systems: List<SystemGeom>): Score {
        val e = score.ensemble ?: return single(score, texts, systems)
        if (e.lines.any { it.name.isNotEmpty() }) return score
        val heads = e.lines.filter { it.staff != 1 }
        val first = systems.sortedBy { it.top0 }.take(heads.size)
        if (first.size < heads.size) return score
        val used = HashSet<OcrText>()
        val names = heads.zip(first).associate { (line, g) ->
            val mid = (g.top0 + g.bot1) / 2
            val words = texts.flatMap { t -> if (t.words.isEmpty() || t.r <= g.left + 1.5f * g.ls) listOf(t) else t.words }.filter { t ->
                t !in used && !t.checked && t.r <= g.left + 1.5f * g.ls && t.r > g.left - 25 * g.ls &&
                    abs(t.cy - mid) < (g.bot1 - g.top0) / 2 + 0.8f * g.ls && t.text.count(Char::isLetter) >= 2
            }.distinctBy { (it.cx / g.ls).toInt() to (it.cy / g.ls).toInt() }
            used.addAll(words)
            // untereinander stehende Zeilen eines Namens von oben nach unten, in einer Zeile von links nach rechts
            line.staff to words.sortedWith(compareBy({ (it.cy / (1.2f * g.ls)).toInt() }, { it.l })).joinToString(" ") { it.text.trim() }.trim().let(::spelled)
        }
        val known = names.mapValues { known(it.value) }
        // Unbekanntes neben dem Notensystem kann alles Mögliche sein: nur zeigen, wenn die Seite wirklich Stimmen benennt
        if (known.values.count { it != null } * 2 < heads.size) return score
        var out = score.copy(ensemble = e.copy(lines = e.lines.map { it.copy(name = names[it.staff].orEmpty().take(28)) }))
        // Schlagzeug steht immer ohne Vorzeichen da und sagt nichts über die Tonart
        val tuned = heads.filter { !score.drumStaff(it.staff) && score.measures.first().clefs.getOrNull(it.staff) != Clef.PERCUSSION }
        if (tuned.isEmpty()) return out
        val written = tuned.associate { it.staff to (it.shift?.key(score.measures.first().fifths) ?: score.measures.first().fifths) }
        val wanted = tuned.associate { it.staff to (names[it.staff]?.let { n -> shiftFor(n, score.measures.first().clefs.getOrNull(it.staff), written.getValue(it.staff)) } ?: if (known[it.staff] == null) it.shift else null) }
        // Alle Stimmen müssen auf dieselbe klingende Tonart kommen – sonst ist das Blatt klingend notiert
        val concert = tuned.map { h -> wanted[h.staff]?.concertKey(written.getValue(h.staff)) ?: written.getValue(h.staff) }.distinct()
        val shifts = if (concert.size == 1) wanted
            // klingend notierte Partitur: nur die Oktave von Kontrabass und Gitarre
            else if (written.values.distinct().size == 1) wanted.mapValues { (_, s) -> s?.takeIf { it.fifths == 0 } }
            else return out
        out = reshift(out, shifts + e.lines.filter { it.staff == 1 }.associate { it.staff to it.shift })
        return out
    }

    /**
     * Das ♭ der Stimmung geht beim Lesen verloren oder wird zu einem Haken („E, Horn“, „EL Bass-Trompete“, „C Flutes“). Steht durch die Vorzeichen fest,
     * dass es ein Es- oder Ces-Instrument ist, kommt es wieder hinein.
     */
    internal fun flatted(name: String, shift: Shift?): String {
        val tone = shift?.takeIf { it.chromatic % 12 != 0 }?.tone ?: return name
        if (tone.alter != -1) return name
        val m = Regex("^([A-H])([,.;:'’LlIbh>»°]?)[ -]+(?=\\p{L}{3})").find(name) ?: return name
        if ("CDEFGAB"[tone.step].toString() != m.groupValues[1]) return name
        // „B-Trompete“ ist schon richtig geschrieben
        if (m.groupValues[1] == "B" && m.groupValues[2].isEmpty()) return name
        return m.groupValues[1] + "♭ " + name.substring(m.value.length)
    }

    /** Zusätze, die in einer Stimmbezeichnung stehen dürfen, ohne dass daraus ein Titel wird. */
    private val EXTRA = ("in en em i e u y o a et und and og och ja ad lib div solo soli tutti principal principale principali prinzipal ripieno obligat obbligato stimme stimmen part parte parti partie " +
        "voice voix voce voz melodie melody primo secondo terzo prima seconda premier premiere deuxieme troisieme first second third fourth erste zweite dritte vierte " +
        "oder or ou oppure eller tief tiefe hoch hohe low high grave basso clef treble bass violinschlussel bassschlussel tc bc t c b st nd rd th er ere eme " +
        "trp trpt tpt trb tbn trbn pos klar clar cl kl fl ob fg fag bsn hn hrn flhn flh pic picc sax asax tsax vl vln vni vla vlc vcl vc kb cb no nr").split(' ').toSet()

    /** Wörter der Instrumentnamen, ohne Akzente (Wikidata, 14 Sprachen in lateinischer Schrift, und die Schreibweisen von oben). */
    private val WORDS: Set<String> by lazy { (VOCABULARY.trim().split(Regex("\\s+")) + SPELLINGS.flatMap { plain(it).split(' ') }).toSet() }

    private fun isWord(w: String): Boolean = w in WORDS || w in EXTRA || Regex("[ivl]{1,4}|\\d+(st|nd|rd|th|er|e|re|ere|eme|o|a|ª|º)?").matches(w)

    /** „Trompeter“, „Klarinettist“, „Saxophonic“: abgeleitet, nicht verlesen. */
    private val PLAYER = Regex("(ter|ist(en|in|a)?|ic)$")

    /** Ein verlesener Buchstabe, in langen Wörtern zwei („Basstrornpete“). */
    private fun nearly(w: String): Boolean = isWord(w) || w.length >= 7 && !PLAYER.containsMatchIn(w) && (if (w.length >= 10) 2 else 1).let { most -> WORDS.any { it.length >= 7 && abs(it.length - w.length) <= most && distance(it, w) <= most } }

    /** „Basstrornpete“ → „Basstrompete“: nur Wörter, die sonst niemand kennt, und nur bei eindeutig nächster Schreibweise. */
    private fun repaired(name: String): String = if (kind(own(name)) != null) name else Regex("\\p{L}{7,}").replace(name) { m ->
        val w = plain(m.value)
        if (isWord(w) || PLAYER.containsMatchIn(w)) return@replace m.value
        val near = WORDS.filter { it.length >= 7 && abs(it.length - w.length) <= 2 }.map { it to distance(it, w) }.filter { it.second <= if (w.length >= 10) 2 else 1 }
        val best = near.minOfOrNull { it.second }
        near.filter { it.second == best }.singleOrNull()?.first?.replaceFirstChar(Char::uppercase) ?: m.value
    }

    /** Besteht die Zeile nur aus Instrumentwörtern? */
    private fun worded(name: String, exact: Boolean = true): Boolean = plain(name).split(Regex("[ +&/,]+")).filter { it.isNotEmpty() }.let { l -> l.isNotEmpty() && l.all { if (exact) isWord(it) else nearly(it) } }

    private val NUMBERED = Regex("\\d|\\bI{1,3}V?\\b")
    /** Als Überschrift genauso üblich wie als Stimme: zählt nur mit Stimmung oder Nummer. */
    private val TITLES = setOf("fanfare", "fanfaren", "bugle", "posthorn", "clairon", "alphorn", "hornstimme")

    /** Ist die Zeile genau eine Stimmbezeichnung („B♭ Trompete 1+2“, „Horn in Es“)? „Trumpet Voluntary“ oder „für Flöte und Klavier“ sind keine. */
    internal fun isPart(text: String): Boolean {
        val t = own(repaired(text)).trim()
        if (t.length > 40) return false
        val key = tuning(t)
        if (ONLY_KEY.matches(text.trim())) return true
        val k = named(t, key?.first) ?: return false
        if (k.sound == Instrument.PIANO) return false
        val rest = bare(t).let { if (key == null) it else it.removeRange(key.second) }
        if (!worded(rest.ifBlank { "in" }, exact = false) && !worded(spelled(rest.trim()))) return false
        // Zwei Instrumente auf einem Blatt: nur, wenn beide gleich transponieren
        val each = t.split(Regex("[/&+,]|\\b(und|and|oder|or|et|ou|y|o|e)\\b")).filter { p -> p.count(Char::isLetter) >= 3 && named(p, tuning(p)?.first ?: key?.first) != null }
        val shifts = each.map { p -> tuning(p)?.let { known(p) } ?: if (key == null) known(p) else named(p, key.first)?.let { kn -> Known(kn.sound, kn.from?.let { shift(key.first, it) } ?: kn.base) } }.map { it?.shift }.distinct()
        if (shifts.size > 1) return false
        return key != null || NUMBERED.containsMatchIn(t) || plain(t) !in TITLES
    }

    /** „in B♭“, „(Es)“ für sich allein: gehört zum Namen darüber oder steht für die ganze Stimme. */
    private val ONLY_KEY = Regex("\\(?(?:in|en|em|In|En|Em) +(?:$LETTER|(?i:$LATIN))\\)?|\\((?:$LETTER)\\)")

    /**
     * Einzelstimme (Rückmeldung 31.12.2026): Oben auf dem Blatt oder links neben der ersten Zeile steht „B-Trompete 1“ oder „E♭ Horn“ – dann
     * klingt es auch so. Stehen Akkordsymbole darüber, bleibt alles, wie es gedruckt ist: Sie gelten für das, was dasteht.
     */
    private fun single(score: Score, texts: List<OcrText>, systems: List<SystemGeom>): Score {
        if (score.staves != listOf(0) || score.drumStaff(0) || score.chordSymbols.size * 5 > score.measures.size || score.grand) return score
        val g = systems.minByOrNull { it.top0 } ?: return score
        fun beside(t: OcrText) = t.r <= g.left + 1.5f * g.ls && t.cy < g.bot1 + g.ls
        val lines = texts.filter { !it.checked && (it.cy < g.top0 - g.ls || beside(it)) }.flatMap { t -> listOf(t) + pieces(t) }
        val at = lines.filter { isPart(it.text) }
            .sortedWith(compareBy({ ONLY_KEY.matches(it.text.trim()) }, { !beside(it) && it.l > g.left + 12 * g.ls }, { it.cy }, { -it.text.length })).firstOrNull() ?: return score
        var name = repaired(at.text.trim())
        // Die Stimmung steht gern als eigene Zeile darunter oder etwas abgesetzt daneben
        if (tuning(own(name)) == null) lines.firstOrNull { t -> t !== at && ONLY_KEY.matches(t.text.trim()) && abs(t.cy - at.cy) < 3.5f * (at.b - at.t) && t.l < at.r + 6 * g.ls && t.r > at.l }
            ?.let { name += " " + it.text.trim() }
        // Vereinzelte „Akkorde“ sind meist verlesene Formteile (Lyra in Ces): Sie halten nur auf, wenn die Stimmung nicht ausdrücklich dasteht
        if (score.chordSymbols.isNotEmpty() && tuning(own(name)) == null) return score
        // „B> Trompete“: So liest die Texterkennung das ♭
        val shown = name.replace(Regex("^(\\W*[A-H])[>»°](?= )"), "$1♭")
        val named = score.copy(ensemble = Ensemble(listOf(PartLine(0, spelled(shown).take(28)))))
        val m = score.measures.first()
        val shift = if (ONLY_KEY.matches(name)) tuning(name)?.let { shift(it.first, -9) } else shiftFor(name, m.clefs.firstOrNull(), m.fifths)
        return shift?.let { reshift(named, mapOf(0 to it)).let { s -> s.copy(chordSymbols = Transpose.chords(s.chordSymbols, s.measures, it, sounding = true)) } } ?: named
    }

    /**
     * „Mein Instrument“ aus den Einstellungen (Gideon 31.12.2026: „wenn jemand nur Trompetenstücke spielt“): gilt für eine Einzelstimme im
     * Violinschlüssel, auf der kein Instrument steht. Was schon transponiert, einen Namen hat oder im Kopf ein klingend notiertes Instrument nennt
     * („Sonate für Violine“), bleibt – so kann nichts doppelt verschoben werden. Klavier, Partituren und Schlagzeug sind nie gemeint.
     */
    fun assume(score: Score, texts: List<OcrText>, systems: List<SystemGeom>, mine: Shift?): Score {
        if (mine == null || score.staves != listOf(0) || score.drumStaff(0) || score.grand || score.below != null) return score
        val m = score.measures.firstOrNull() ?: return score
        if (m.clefs.firstOrNull() != Clef.TREBLE) return score
        if (score.ensemble != null) return score
        val g = systems.minByOrNull { it.top0 } ?: return score
        val head = texts.filter { !it.checked && (it.cy < g.top0 - g.ls || it.r <= g.left + 1.5f * g.ls && it.cy < g.bot1 + g.ls) }.flatMap { t -> listOf(t) + pieces(t) }
        // Bei vielen Akkordsymbolen wird ein gedruckter Name sonst nicht ausgewertet. Wer hier ein Instrument eingestellt hat, spielt danach
        head.firstOrNull { isPart(it.text) }?.let { t ->
            return shiftFor(repaired(t.text.trim()), m.clefs.firstOrNull(), m.fifths)?.let { retune(score, null, it) } ?: score
        }
        if (head.any { t -> known(t.text)?.let { it.shift == null } == true }) return score
        return retune(score, null, mine)
    }

    /** Liest die Texterkennung Stimme, Titel und Komponist als eine Zeile, trennt sie der weite Abstand. */
    private fun pieces(t: OcrText): List<OcrText> {
        if (t.words.size < 2) return emptyList()
        val runs = mutableListOf(mutableListOf(t.words.first()))
        for ((a, b) in t.words.zipWithNext()) if (b.l - a.r > 1.8f * (t.b - t.t)) runs.add(mutableListOf(b)) else runs.last().add(b)
        return if (runs.size < 2) emptyList() else runs.map { r -> OcrText(r.joinToString(" ") { it.text }, r.minOf { it.l }, r.minOf { it.t }, r.maxOf { it.r }, r.maxOf { it.b }) }
    }

    /**
     * Von Hand festgelegt, wofür eine Stimme notiert ist: Die Noten bleiben stehen, nur der Klang ändert sich. [staff] null = alle Stimmen.
     * Akkordsymbole einer Einzelstimme gelten für das, was dasteht, und gehen deshalb mit.
     */
    fun retune(score: Score, staff: Int?, shift: Shift?): Score {
        val s = if (score.ensemble == null) score.copy(ensemble = Ensemble(listOf(PartLine(0)))) else score
        val lines = s.ensemble!!.lines
        val out = reshift(s, lines.associate { it.staff to if (staff == null && !s.drumStaff(it.staff) || it.staff == staff) shift else it.shift })
        return if (lines.size > 1) out else out.copy(ensemble = out.ensemble?.takeIf { shift != null || lines[0].name.isNotEmpty() }, chordSymbols = Transpose.chords(s.written.chordSymbols, out.measures, shift, sounding = true))
    }

    /** Lässt sich von Hand festlegen, wofür notiert ist? Beim Klavier nicht. */
    fun tunable(score: Score): Boolean = score.staves.any { !score.drumStaff(it) } && !score.grand &&
        (score.ensemble?.let { e -> e.lines.none { it.staff == 1 } } ?: (score.staves == listOf(0)))

    private const val VOCABULARY = """
        accordeon accordion acordeao acordeon akkordeon alphorn alphorner alt alta altblockflojt altblockflote altblokfluit altblokkfloyte alte altfanfare
        altflojt altflojte altfloten altflotte altfloyte altfluit althoorn althorn altka altklarinet altklarinett altklarinette altklarinetten alto altoboe
        altofikleid altos altosax altova altovy altowy altsaksofon altsax altsaxe altsaxofon altsaxofoon altsaxophon altsaxophone altto alttohuilu
        alttoklarinetti alttonokkahuilu alttosaksofoni alttotorvi altus altviool amor amore angielski anglais anglicky angolkurt armonica arpa bach
        bachtrompete bagpipe bagpipes baisha baix baixo baixos baja bajete bajo banjo bariton baritone baritonen baritones baritonhorn baritoni
        baritonisaksofoni baritonitorvi baritonkurt baritono baritonoboe baritonsax baritonsaxe baritonsaxofon baritonsaxofoon baritonsaxophon
        baritonsaxophone baritontuba baryton barytonovy barytonowy barytons barytonsaksofon barytonsaxofon bas basa basblockflojt basblokfluit basetorn
        basetovy basetowy basetthorn basettiklarinetti basettitorvi basetto basfiol basfiolen basflojt basflojte basfluit basi basklarinet basklarinett
        baskridlovka basova basovy basowy bass bassa bassax bassaxofon bassaxofoon bassblockflote basse bassen basses basset bassethoorn bassethorn
        bassetklarinet basseto bassetthorn bassetthorner bassettklarinett bassettklarinette bassetto bassfanfare bassfanfaren bassflote bassfloyte
        bassflugelhorn bassgeige bassi bassklarinett bassklarinette bassklarinetten basso bassoboe bassohuilu bassoklarinetti basson bassonokkahuilu bassons
        bassoon bassoons bassopasuuna bassosaksofoni bassotuba bassoviulu bassposaune basssax basssaxofon basssaxophon basstrompet basstrompete basstuba
        basstuben bassu basszusfuvola basszusklarinet bastrombon bastrombone bastrompet bastrumpet basun bayreuth bec becco bekfluit bell bellfront bells
        biniou bisel blaas block blockflojt blockflote blockfloten blokflojte blokfluit blokkfloyte bluegelhorn bluggelhorn bockpfeife bombarda bombardi
        bombardino bombardinos bombardon bratsche bratschen bugel bugelhorn bugelist bugle buglehorn bygelhorn caballeria campanelli cavaleria cavalerie
        cavalry celli cello cellos chitarra chitarre cimbasso clairon clarinet clarineta clarinete clarinets clarinette clarinettes clarinetti clarinetto
        clarone clasica classica classical classico classique contra contrabaix contrabaixo contrabaixos contrabajo contrabajos contrabas contrabass
        contrabasses contrabassoon contrabbasso contrafagot contrafagote contrafagots contrafagotti contralt contralti contralto contrebasse contrebasson
        controfagotti controfagotto cor corhoorn corn cornamusa corne cornemuse cornet corneta cornetas cornets cornetta cornette cornettes cornetti cornetto
        corni corno cors cuerno descant diritto diskantflote diskantfloten diskanttinokkahuilu doble doce doedelzak dolca dolce double dragbasun dromette
        drommete duda dudelsack dudy dulce dwarsfluit dzwonki engelse engelsk engelskhorn engelskt englannintorvi englisch englischhorn english esklarinet
        espagnole espanhola espanola espanole eufonio eufonium euphonion euphonium fagot fagote fagotes fagotista fagots fagott fagotte fagotti fagottino
        fagotto faltpipa faltpipor fanfare fanfaren fanfarentrompete fiddle fife fiffaro fifre fisarmonica fiscornio fiscorno flauta flautedolce flautes
        flauti flautim flautin flautino flautins flauto flet fletna fletu flicorni flicorno fliscorn fliscorne fliscornio fliscorno flojt flojte flojter flote
        floten floyte fluegelhorn flugelhoorn flugelhorn flugelhorner flugelhorns fluit flutaphone flute flutes flygelhorn flyygelitorvi francais frances
        francese franse franskt french frenchhorn furulya fuvola gaita gajdy garklein gitaar gitar gitara gitarr gitarre gitarren glockenspiel glockenspiels
        guitar guitare guitares guitarra guitarras guitars gulvbas harangjatek harfe harmonie harp harpa harsona haut hautbois helico helicon heligon helikon
        helikoni helikontuba heroldstrompete high hobo hoboj hohes holzblockflote hoorn hoorns horn horna horner horns hornstimme huilu huilusoitin ingles
        inglese jagdhorn jagdhorner karleksoboe kayratorvi kellopeli kitara klanetti klarinet klarinett klarinette klarinetten klarinetter klarinetti klarnet
        klaroen klarynet klasicka klasik klassieke klassinen klassische klassisk klasszikus klasyczna kleine klockspel klokkenspel klokkespell klokkespil
        klokkespill kobza koncertgitar konsertklokkespill kontra kontraalt kontraaltklarinett kontraaltklarinette kontraaltovy kontrabas kontrabasbasun
        kontrabasklarinet kontrabasovy kontrabasowy kontrabass kontrabassaxofon kontrabasse kontrabassist kontrabassklarinett kontrabassklarinette kontrabasso
        kontrabassoklarinetti kontrabasssax kontrabasstuba kontrafagot kontrafagott kontrafagotti konzertflote kornet kornett kornette kornetti kridlovka kurt
        kytara laskibasso lemmenhuilu lemmenoboe lesni lesny liebesflote lira luonnontorvi lyra lyrklockspel maly mandolin mandoline mandolinen mandolino
        marchflojte marimba marimbafon marimbaphon melafon mellofon mellofoni mellofono mellofoon mellophon mellophone mellophonium melodiasaksofoni
        melodisaxofon melody melofon melofone melofono melophon metallofoni metallophon mezzo mezzosopran mezzosoprano mib milosny moderne natural naturali
        naturalny naturel naturfanfare naturfanfaren naturhorn naturtrompete naturtrompeten naturtrumpet natuurhoorn nokkahuilu nylon nylonstrengsgitar obo
        oboa oboe oboen oboes oboi oboj octavin ottavina ottavini ottavino parforcehorn parforcehorner pasuuna pauken peck pedal pedale petite piccola
        piccolaflojt piccolatrumpet piccolino piccolo piccoloflojt piccoloflojte piccoloflote piccolofloten piccolofloyte piccolohuilu piccolotrompet
        piccolotrompete piccolotrumpet piccoloturmpetti pichotte pico picolo picolos pifano pifaro piffero pifre pikkolo pikkoloflote pikkolofloyte
        pikkolohuilu pikkolotrompet pikkolotrumpetti pikola pikolo piston pistones pistoni pistons pocztowa podhalanska podluzny poikkihuilu poprzeczny
        posaune posaunen post posta postakurt postal postale posthoorn posthorn posthorner postillo postitorvi pozan pozaun pozauna pozoun pricna priecna
        primgitarr prirodni prirozeny prosty puzon pystybasso quartposaune querflote querfloten querpfeife querpfeifen quintposaune recorder recorders
        rekorder requint requinta requinto reveljpipa rog roh rozek ruiterijtrompet sackpfeife sackpipa saekkepibe sakkipilli sakshorn saksofon saksofoni
        sankatorvi sassofoni sassofono sausofon sax saxcorn saxcorno saxe saxhoorn saxhoorns saxhorn saxhorno saxhorns saxo saxofon saxofone saxofono saxofoon
        saxophon saxophone saxophones saxor saxotromba saxotrompa saxtorvi saxwey schuiftrompet schwegel schwegelpfeife sekkepipe selompret senar seruling
        signaalitorvi signalhorn skrzydlowka slide snabelflojt sommerophone sopraan sopraanblokfluit sopraanonokkahuilu sopraanosaksofoni sopraansax
        sopraansaxofoon sopran sopranblockflojt sopranblockflote soprane sopranflote sopranfloten soprani sopraniinoklarinetti sopraniinonokkahuilu
        sopraniinosaksofoni sopranino sopraninoblockflojt sopraninoblockflote sopraninoblokfluit sopraninoflote sopraninoklarinett sopraninoklarinette
        sopraninosax sopraninosaxofon sopraninosaxofoon sopraninosaxophon sopraninovy sopraninowy soprankornett soprano sopranova sopranovy sopranowy
        sopransaksofon sopransax sopransaxofon sopransaxophon sopransaxophone soubassophone sousafo sousafon sousafone sousafoni sousafono sousafoon sousaphon
        sousaphone spaanse spanelska spanish spansk spanyol stabas stabass standardoboe stebenec stehbass stellahoorn string subkontrabasstuba subkontrafagott
        suling susafon susafono susaphon suzafon sygnalowa szarnykurt szaxofon szouszafon tas tenor tenorblockflojt tenorblockflote tenorblokfluit tenore
        tenoren tenores tenorfanfare tenorflote tenorfloten tenorhoorn tenorhorn tenorhorner tenori tenorinokkahuilu tenorisaksofoni tenorovy tenorowy tenors
        tenorsaksofon tenorsaksofonen tenorsax tenorsaxes tenorsaxhoorn tenorsaxofon tenorsaxofoon tenorsaxophon tenorsaxophone tenorszaxofon tenortuba
        tenortube terompet tiefes trabka transversal transverse trasversa traversa traversera traversflojt traversiere travessera travesseres treble
        trekkbasun tromba trombe trombino trombita trombo trombon trombone trombones tromboni trommelflote trommelpfeife trommelpfeifen trompa trompes trompet
        trompeta trompete trompeten trompetes trompette trubka trumpet trumpeta trumpets trumpetti tuba tube tuben tubes tubovy tuuba tvaerflojte tvarflojt
        tverrfloyte ukulele upright valdhorn valthorn valttitorvi valve ventiltrompete vetopasuuna vibrafon vibrafono vibraphon vibraphone vierteltontrompete
        viola violao violas viole violen violin violine violinen violines violini violino violinot violins violon violoncelle violoncelles violoncelli
        violoncello violoncelo violonchelo violons viool wagner wagneriana wagneriano wagnerien wagnerova wagnerowska wagnertuba wagnertube wagnertuuba
        waldhoorn waldhorn waldhorner waldhorntuba waltornia xilofono xylofon xylophon xylophone zobcova zvonkohra
"""
}
