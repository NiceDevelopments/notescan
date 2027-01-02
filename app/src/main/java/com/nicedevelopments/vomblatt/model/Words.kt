package com.nicedevelopments.vomblatt.model

/** Bedeutung einer Spielanweisung in Worten. */
enum class WordKind {
    TEMPO, RIT, ACCEL, A_TEMPO, CRESC, DIM, SIM, UNA_CORDA, TRE_CORDE,
    /** „con Ped.“ (Pedal nach Gefühl), „senza Ped.“, „Ped. simile“ (wie bisher weiter). */
    CON_PED, SENZA_PED, PED_SIM,
    /** Achtel im Swing (2 : 1) bzw. wieder gerade. */
    SWING, STRAIGHT,
    /** Spielweise: „pizz.“, „arco“, „con sord.“ … gilt, bis sie aufgehoben wird. */
    TECHNIQUE,
    /** Ausdruck ohne eigene Wirkung auf die Wiedergabe: „dolce“, „cantabile“ … */
    EXPR,
    FINE, DC, DC_AL_CODA, DS, DS_AL_CODA, TO_CODA, CODA, SEGNO, REHEARSAL;

    /** Steht über dem System (sonst zwischen bzw. unter den Systemen). */
    val above: Boolean get() = this !in setOf(CRESC, DIM, SIM, EXPR) && !belowBass

    /** Steht unter dem untersten System. */
    val belowBass: Boolean get() = this in setOf(UNA_CORDA, TRE_CORDE, CON_PED, SENZA_PED, PED_SIM)

    companion object {
        // „a temp0“: Die Texterkennung liest o in Wörtern gelegentlich als Null
        private val ZERO = Regex("(?<=[a-zäöüß])0(?![0-9])")
        // kursives „cresc.“ liest sie gern als „CTesc.“
        private val CRESC_MISREAD = Regex("(?<![a-zäöü])[cgo][tcfil]?esc(?=endo|[^a-zäöü]|$)")
        /** Text fürs Notenbild: eindeutig Verlesenes so, wie es gedruckt ist. */
        fun tidy(text: String): String = CRESC_MISREAD.find(text.lowercase())?.let { text.replaceRange(it.range, "cresc") }
            ?: if (AL_SIGN.containsMatchIn(norm(text)) && of(text) in setOf(DC_AL_CODA, DS_AL_CODA)) (if (of(text) == DC_AL_CODA) "D.C." else "D.S.") + " al Coda" + (jumpNumber(text)?.let { " $it" } ?: "") else text

        /** „D.S. al 𝄌2“: Das Zeichen selbst liest die Texterkennung als 0, O oder gar nicht. */
        private val AL_SIGN = Regex("(?<=^d ?[sc] ?|segno |capo )al ?(?!f)[^ ]{0,2} ?[1-9]?$(?<!al)")
        private val NUMBERED = Regex("(coda|segno)( ?[1-9])?")
        /** Nummer eines Sprungzeichens („Coda 2“, „D.S. al Coda 2“); null = keine. */
        fun jumpNumber(text: String): Int? = Regex("(?:coda|segno|al)[^a-z1-9]*([1-9])$").find(norm(text))?.groupValues?.get(1)?.toInt()

        /** „D.C. al Coda (mit Wh.)“: Nach dem Sprung werden auch die Wiederholungen noch einmal gespielt. */
        fun withRepeats(text: String): Boolean = Regex("(^| )((mit|m) (den )?(wh|wdh|wdhl|wiederh)[a-z]*|con (le )?(rep|ritornell)[a-z]*|with (all )?rep[a-z]*|avec (les )?rep[a-z]*|con (las )?repeticion[a-z]*)( |$)").containsMatchIn(norm(text).replace('é', 'e'))

        private fun norm(s: String) = s.lowercase().replace(CRESC_MISREAD, "cresc").replace(ZERO, "o").replace('ß', 's').replace("ss", "s").replace(Regex("[\\s.,:;()\\-–—_…]+"), " ").trim()
        private fun words(s: String) = s.split('|').map { norm(it) }.filter { it.isNotEmpty() }

        /** Tempowörter mit ungefährer Metronomzahl (Mitte des üblichen Bereichs); das längste passende gilt. */
        val TEMPO_BPM: Map<String, Int> = (
            "larghissimo 36|lentissimo 40|adagissimo 44|grave 40|largo 50|largo assai 44|larghetto 60|lento 56|molto lento 46|adagio 66|molto adagio 54|adagio molto 54|adagietto 72|" +
            "andante 80|andante con moto 88|andante moderato 90|andante sostenuto 72|andantino 92|moderato 108|allegretto 112|allegro moderato 118|allegro ma non troppo 122|allegro non troppo 122|" +
            "allegro 132|allegro con brio 144|allegro con fuoco 150|allegro assai 146|allegro vivace 150|allegro molto 152|molto allegro 152|allegrissimo 160|vivo 156|vivace 156|vivacissimo 172|" +
            "presto 176|presto assai 184|prestissimo 200|tempo di valse 160|tempo di valzer 160|tempo di marcia 112|tempo di menuetto 120|tempo di minuetto 120|tempo di minuetto 120|tempo di polacca 100|" +
            "sehr langsam 48|langsam 60|breit 54|getragen 58|ruhig 76|gehend 84|gemächlich 88|mäßig 100|mäßig bewegt 108|mäßig schnell 120|bewegt 112|fließend 100|munter 126|frisch 126|lebhaft 138|" +
            "sehr lebhaft 152|rasch 144|schnell 144|sehr schnell 176|so schnell wie möglich 200|marschmäßig 112|walzertempo 160|marschtempo 116|" +
            "very slow 48|very slowly 48|slow 60|slowly 60|moderately slow 80|moderately slowly 80|moderate 100|moderately 100|medium 108|medium tempo 108|moderately fast 122|medium fast 126|medium up 150|" +
            "medium slow 84|lively 138|bright 138|brightly 138|quickly 144|quick 144|fast 150|very fast 180|up tempo 160|uptempo 160|with a beat 116|gently 80|flowing 92|flowingly 92|walking tempo 92|march tempo 112|waltz tempo 160|" +
            "très lent 46|lent 56|modéré 100|allant 84|animé 126|assez vif 138|vif 152|très vif 172|rapide 150|assez lent 60|très animé 144|assez animé 118|" +
            "despacio 60|lentamente 56|rápido 150|muy rápido 176|muy lento 46|moderadamente 100|langzaam 60|snel 144|wolno 60|szybko 144"
        ).split('|').associate { norm(it.substringBeforeLast(' ')) to it.substringAfterLast(' ').toInt() }

        /** Tempo gegenüber dem bisherigen. */
        private val RELATIVE: Map<String, Float> = (
            "meno mosso 0.85|poco meno mosso 0.92|poco meno 0.92|un poco meno mosso 0.92|più mosso 1.17|un poco più mosso 1.09|poco più mosso 1.09|più lento 0.85|poco più lento 0.92|più allegro 1.17|più presto 1.2|più vivo 1.17|" +
            "più animato 1.12|più tranquillo 0.9|più sostenuto 0.92|meno allegro 0.88|doppio movimento 2|l'istesso tempo 1|lo stesso tempo 1|listesso tempo 1|istesso tempo 1|" +
            "slower 0.85|a little slower 0.92|much slower 0.72|faster 1.17|a little faster 1.09|much faster 1.35|double time 2|half time 0.5|same tempo 1|" +
            "langsamer 0.85|etwas langsamer 0.92|ruhiger 0.9|etwas ruhiger 0.94|breiter 0.9|schneller 1.17|etwas schneller 1.09|bewegter 1.12|etwas bewegter 1.07|lebhafter 1.15|doppelt so schnell 2|" +
            "plus lent 0.85|un peu plus lent 0.92|moins vite 0.88|plus vite 1.17|un peu plus vite 1.09|plus animé 1.12|même mouvement 1|le double plus vite 2"
        ).split('|').flatMap { val k = norm(it.substringBeforeLast(' ')); val v = it.substringAfterLast(' ').toFloat(); listOf(k to v, k.replace('ù', 'u') to v) }.toMap()

        /** Tempowörter ohne eigene Zahl; sie stehen nur im Notenbild. */
        private val FEEL = words("rubato|tempo rubato|freely|frei|ballad|ad libitum|ad lib|colla parte|colla voce|senza misura|slow ballad|rock ballad|bossa nova|samba|reggae|funk|rock|latin|blues|slow blues|waltz|tango|march|marsch|walzer|valse|menuetto|minuet").toSet()

        private val SWUNG = words("swing|swing feel|shuffle|shuffle feel|medium swing|slow swing|fast swing|easy swing|swung|swung 8ths|swing 8ths|swing eighths|swung eighths|triplet feel|blues shuffle|with a swing|moderate swing|light swing|jazz swing|medium shuffle|bright swing").toSet()
        /** Swing in Sechzehnteln statt in Achteln. */
        fun swings16(text: String): Boolean = norm(text).let { "16" in it || "sixteenth" in it || "sechzehntel" in it }

        private val EVEN = words("straight|straight 8ths|straight eighths|even 8ths|even eighths|straight feel|gerade|gerade achtel|no swing|binär|binary").toSet()

        private val RITS = words("rit|ritard|ritardando|rall|rallent|rallentando|riten|ritenuto|allarg|allargando|slent|slentando|trattenuto|calando|slow down|slowing|slowing down|gradually slower|getting slower|zurückhalten|zurückhaltend|" +
            "langsamer werden|langsamer werdend|breiter werden|breiter werdend|nachlassen|nachlassend|verbreitern|cédez|cedez|en cédant|ralentir|en ralentissant|retenir|retenu|en retenant|en élargissant|élargir|ritardare|rilasciando|tardando").toTypedArray()
        private val ACCELS = words("accel|accelerando|string|stringendo|affrett|affrettando|incalzando|stretto|precipitando|animando|speed up|getting faster|gradually faster|schneller werden|schneller werdend|beschleunigen|beschleunigend|drängend|eilend|" +
            "pressez|en pressant|en accélérant|accélérez|en animant|animez|serrez|en serrant").toTypedArray()
        private val BACK = words("a tempo|tempo i|tempo primo|tempo 1|tempo 1°|tempo io|tempo iº|in tempo|im tempo|im zeitmaß|erstes zeitmaß|tempo wie vorher|wie zuvor|wie anfangs|au mouvement|au mouvt|1er mouvement|mouvt|premier mouvement|original tempo|tempo come prima|come prima").toTypedArray()
        private val LOUDER = words("cresc|crescendo|lauter werden|lauter werdend|anschwellen|anschwellend|en augmentant|augmentez|growing louder|gradually louder|rinforzando|rinforz").toTypedArray()
        private val SOFTER = words("dim|dimin|decresc|diminuendo|decrescendo|morendo|smorz|smorzando|perdendosi|perdendo|perdend|mancando|al niente|estinguendo|leiser werden|leiser werdend|abnehmend|verklingend|verklingen lassen|ersterbend|" +
            "en diminuant|diminuez|fading|fade out|gradually softer|dying away").toTypedArray()

        private val EXPRESSIONS = words("dolce|dolcissimo|dolciss|cantabile|cantab|cantando|espressivo|espress|espr|molto espressivo|legato|legatissimo|sempre legato|leggiero|leggero|legg|leggierissimo|sostenuto|sosten|sost|maestoso|marcato|marc|ben marcato|" +
            "marcatissimo|agitato|animato|appassionato|con brio|con fuoco|con moto|con anima|con espressione|con sentimento|con grazia|con forza|con tutta forza|con spirito|con dolore|con tenerezza|con delicatezza|con bravura|con passione|" +
            "grazioso|giocoso|scherzando|scherzoso|semplice|tranquillo|misterioso|mesto|dolente|doloroso|lacrimoso|lugubre|teneramente|tenero|delicato|risoluto|deciso|energico|brillante|pesante|staccato|sempre staccato|non legato|portato|portamento|" +
            "mezza voce|sotto voce|a mezza voce|g p|gp|generalpause|grand pause|general pause|lunga|lunga pausa|pausa|attacca|attacca subito|segue|volti subito|v s|tacet|tacent|niente|quasi niente|a niente|poco|un poco|assai|subito piano|subito forte|½ ped|1/2 ped|half pedal|halbes pedal|sost ped|sostenuto ped|sostenuto pedal|s p|due pedali|calmo|calmato|sereno|pastorale|religioso|nobile|marziale|alla marcia|eroico|trionfante|furioso|impetuoso|veloce|volante|parlando|recitativo|recit|quasi recitativo|liberamente|capriccioso|" +
            "ten|tenuto|subito|sub|poco a poco|sempre|molto|più|meno|loco|solo|tutti|melodia|il canto|la melodia|ben cantando|cantabile e legato|dolce e legato|dolce cantabile|dolce espressivo|legato e cantabile|" +
            "zart|innig|mit ausdruck|ausdrucksvoll|gesangvoll|sehr zart|mit empfindung|kräftig|feierlich|anmutig|leicht|gebunden|weich|mit humor|einfach|betont|hervortretend|" +
            "doux|très doux|expressif|très expressif|chanté|en dehors|avec expression|légèrement|léger|lié|soutenu|gracieux|tendrement|sans rigueur|mystérieux|lointain|" +
            "expressively|with expression|with feeling|gently flowing|smoothly|sweetly|tenderly|softly|lightly|singing|with energy|majestically|mysteriously|sweet|cantabile ed espressivo|warmly|boldly|playfully|detached").toSet()
        /** Ausdruckswörter, die auch in Liedtexten oder als Name vorkommen: nur als eigene kursive Zeile glaubhaft, nie als einzelnes Wort daraus. */
        private val TOO_COMMON = words("sempre|molto|più|meno|poco|assai|pausa|segue|solo|sub|ten|sost|marc|legg|espr|leicht|einfach|sweet|softly|singing|weich|zart|lié|doux|tutti").toSet()

        private val TECHNIQUES = words("pizz|pizzicato|arco|col legno|sul tasto|sul pont|sul ponticello|ord|ordinario|nat|naturale|modo ordinario|con sord|con sordino|con sordini|senza sord|senza sordino|senza sordini|mit dämpfer|ohne dämpfer|mute|muted|with mute|open|" +
            "no mute|straight mute|harmon mute|cup mute|sourdine|avec sourdine|ôtez la sourdine|sans sourdine|div|divisi|unis|unisono|spiccato|sautillé|martelé|détaché|ricochet|flz|flutter tongue|flatterzunge|frullato|trem|tremolo|let ring|p m|palm mute|" +
            "m d|m s|m g|r h|l h|md|mg|rh|lh|r h only|l h only|r h over|l h over|l h under|r h under|mano destra|mano sinistra|main droite|main gauche|rechte hand|linke hand|gestopft|bouché|offen|vibrato|non vibrato|senza vibrato|molto vibrato|gliss|glissando|arp|arpeggio|arpeggiato|non arpeggio|l v|laissez vibrer|tasto solo|solo violin").toSet()

        private val PED = Regex("(^| )(ped|pedal|pedale|pedals)( |$)|^(senza|sans|ohne|without) \\wed$")   // geschwungenes „Ped.“ liest ML Kit auch als „Sed.“

        /** Formteile, auch mit Nummer („Verse 2“). */
        private val SECTION = Regex("(intro|verse|vers|strophe|chorus|refrain|pre ?chorus|bridge|interlude|outro|ending|solo|vorspiel|zwischenspiel|nachspiel|schlu[sß]s?|couplet|estribillo|estrofa|ritornello|strofa|tag|vamp|trio|minore|maggiore|introduction|einleitung)( ?\\d)?")

        /** Erkennt eine Anweisung (Groß-/Kleinschreibung und Punkte egal); null = keine bekannte. */
        fun of(text: String): WordKind? {
            val t = norm(text)
            if (t.isEmpty()) return null
            fun has(vararg w: String) = w.any { t == it || t.startsWith("$it ") || t.endsWith(" $it") || t.contains(" $it ") }
            return when {
                t.startsWith("d c") || t.startsWith("dc ") || t == "dc" || t.startsWith("da capo") ->
                    if (t.contains("coda") || AL_SIGN.containsMatchIn(t)) DC_AL_CODA else DC
                t.startsWith("d s") || t.startsWith("ds ") || t == "ds" || t.startsWith("dal segno") ->
                    if (t.contains("coda") || AL_SIGN.containsMatchIn(t)) DS_AL_CODA else DS
                t == "fine" -> FINE
                has("to coda", "al coda") && !t.startsWith("d") -> TO_CODA
                NUMBERED.matches(t) -> if (t.startsWith("coda")) CODA else SEGNO
                has(*BACK) -> A_TEMPO
                RELATIVE.containsKey(t) -> TEMPO
                has(*RITS) -> RIT
                has(*ACCELS) -> ACCEL
                has(*LOUDER) -> CRESC
                has(*SOFTER) -> DIM
                PED.containsMatchIn(t) -> when {
                    has("senza", "sinza", "ohne", "without", "no", "sans", "senz") -> SENZA_PED
                    has("sim", "simile") -> PED_SIM
                    has("con", "col", "mit", "with", "avec", "sempre", "ad lib", "legato", "harmonically", "ad libitum") -> CON_PED
                    else -> null   // ein einzelnes „Ped.“ ist ein Zeichen an seiner Stelle (vomblatt_zeichen)
                }
                has("sim", "simile") -> SIM
                has("una corda", "u c", "due corde", "mit verschiebung") -> UNA_CORDA
                has("tre corde", "tutte le corde", "t c", "ohne verschiebung") -> TRE_CORDE
                t in SWUNG -> SWING
                t in EVEN -> STRAIGHT
                t in FEEL -> TEMPO
                SECTION.matches(t) -> REHEARSAL
                tempoOf(text) != null -> TEMPO
                else -> null
            }
        }

        /** Wie [of], dazu Ausdruck und Spielweise. Nur für ganze Zeilen aus Datei oder Foto – im Liedtext stehen solche Wörter auch. */
        fun phrase(text: String, single: Boolean = false): WordKind? {
            of(text)?.let { return it }
            val t = norm(text)
            return when {
                t in TECHNIQUES -> TECHNIQUE
                t in EXPRESSIONS -> if (single && t in TOO_COMMON) null else EXPR
                // „dolce ed espressivo“, „sempre molto legato“: aus bekannten Wörtern zusammengesetzt
                t.split(' ').let { w -> w.size in 2..5 && w.all { it in EXPRESSIONS || it in JOIN } && w.any { it in EXPRESSIONS && it !in TOO_COMMON } } -> EXPR
                else -> null
            }
        }

        private val LEVEL = Regex("p{1,5}|f{1,5}|mp|mf|sfpp|sffz|sfz|sfp|ffp|fpp|pf")
        private val LEVEL_WORDS = words("poco|un poco|più|piu|meno|sempre|molto|subito|sub|quasi|ma|assai|ancora").flatMap { it.split(' ') }.toSet()

        /**
         * „più p“, „sempre pp“, „p subito“, „pppp“: Zusatz und Lautstärke aus gelesenem Text (die Texterkennung schreibt „PPPp“ und „piùp“).
         * Einfache Zeichen ohne Zusatz liest homr sicherer, dafür null.
         */
        fun dynamicOf(text: String): Pair<String, String>? {
            val w = text.trim().replace(Regex("(?i)^(più|piu|poco|sempre|meno|molto)(?=[pf]{1,4}$)"), "$1 ").split(Regex("[\\s.,]+")).filter { it.isNotEmpty() }
            val at = w.indices.filter { LEVEL.matches(w[it].lowercase()) }
            if (at.size != 1 || w.size > 4) return null
            val level = w[at[0]].lowercase(); val rest = w.filterIndexed { i, _ -> i != at[0] }
            if (rest.any { it.lowercase() !in LEVEL_WORDS } || rest.isEmpty() && level.length < 4) return null
            return rest.joinToString(" ").replace(Regex("(?i)\\bpiu\\b"), "più") to level
        }

        private val JOIN = words("e|ed|et|und|and|con|un poco|un|poco|assai|ma|non|troppo|quasi|il|la|basso|ben|sempre|molto|più").flatMap { it.split(' ') }.toSet()

        /** Alltagswörter, die ebenso in Liedtexten stehen („Si-lent“, „slow“, „frei“): einzeln in einer Textzeile keine Anweisung. */
        private val EVERYDAY = words("lent|vif|slow|slowly|slower|faster|fast|quick|quickly|lively|bright|brightly|gently|flowing|moderate|medium|langsam|langsamer|schnell|schneller|ruhig|ruhiger|breit|breiter|getragen|bewegt|bewegter|gehend|munter|frisch|" +
            "lebhaft|lebhafter|rasch|frei|freely|rock|funk|latin|blues|waltz|march|marsch|samba|tango|swing|straight|gerade|fading|solo|bridge|verse|refrain|strophe|vers|trio|tag|snel|retenu|serrez|animé|string|grave|largo|vivo|presto").toSet()

        /** Bedeutung eines einzelnen Worts mitten in einer Textzeile; mit Abkürzungspunkt oder als ganze Zeile gilt [of]. */
        fun word(text: String): WordKind? = if (norm(text) in EVERYDAY) null else of(text)

        private val PLUCKED = words("pizz|pizzicato").toSet()
        private val BOWED = words("arco|ord|ordinario|modo ordinario|nat|naturale|col legno|sul tasto|sul pont|sul ponticello|spiccato|détaché").toSet()
        private val MUTED = words("con sord|con sordino|con sordini|mit dämpfer|mute|muted|with mute|straight mute|harmon mute|cup mute|sourdine|avec sourdine|gestopft|bouché").toSet()
        private val UNMUTED = words("senza sord|senza sordino|senza sordini|ohne dämpfer|open|no mute|ôtez la sourdine|sans sourdine|offen").toSet()

        /** „pizz.“ = true, „arco“ = false, sonst null. */
        fun plucked(text: String): Boolean? = norm(text).let { if (it in PLUCKED) true else if (it in BOWED) false else null }

        /** „con sord.“ = true, „senza sord.“ = false, sonst null. */
        fun muted(text: String): Boolean? = norm(text).let { if (it in MUTED) true else if (it in UNMUTED) false else null }

        fun tempoOf(text: String): Int? {
            val t = norm(text)
            return TEMPO_BPM[t] ?: TEMPO_BPM.entries.filter { it.key !in EVERYDAY && t.startsWith(it.key + " ") }.maxByOrNull { it.key.length }?.value
        }

        /** Faktor zum bisherigen Tempo („meno mosso“ = 0,85); null = keine solche Angabe. */
        fun relativeOf(text: String): Float? = RELATIVE[norm(text)]

        /** „Tempo I“ führt zum Anfangstempo zurück, „a tempo“ zum letzten festen. */
        fun isFirstTempo(text: String): Boolean = norm(text).let { t -> t.startsWith("tempo i") || t.startsWith("tempo 1") || "primo" in t || "erstes" in t || "1er" in t || "premier" in t || "original" in t || "come prima" in t || "anfangs" in t }

        /** Stärke einer allmählichen Änderung: „poco rit.“ weniger, „molto rit.“ mehr als üblich. */
        fun amountOf(text: String): Float = norm(text).split(' ').let { w -> if ("poco" in w && w.count { it == "poco" } == 1 || "peu" in w || "etwas" in w || "little" in w) 0.5f else if ("molto" in w || "sehr" in w || "très" in w || "much" in w) 1.5f else 1f }
    }
}

/** Notenwert vor der Metronomzahl, in Vierteln ([quarters]); [glyph]: Bravura-Zeichen. */
enum class BeatUnit(val quarters: Float, val glyph: String, val dot: Boolean, val xml: String) {
    HALF_DOT(3f, "\uECA3", true, "half"), HALF(2f, "\uECA3", false, "half"), QUARTER_DOT(1.5f, "\uECA5", true, "quarter"), QUARTER(1f, "\uECA5", false, "quarter"),
    EIGHTH_DOT(0.75f, "\uECA7", true, "eighth"), EIGHTH(0.5f, "\uECA7", false, "eighth"), SIXTEENTH(0.25f, "\uECA9", false, "16th"), WHOLE(4f, "\uECA2", false, "whole");

    companion object {
        fun of(quarters: Float): BeatUnit = entries.minBy { kotlin.math.abs(it.quarters - quarters) }
        fun fromXml(type: String?, dots: Int): BeatUnit = entries.firstOrNull { it.xml == type && it.dot == dots > 0 } ?: QUARTER
    }
}

/**
 * Spielanweisung in Worten an einer Taktstelle (Text wie auf dem Blatt).
 * [bpm]: Metronomzahl in Vierteln je Minute, [beat]: der gedruckte Notenwert davor (null = nicht gedruckt).
 * [place]: 0 = über dem System, 1 = zwischen den Systemen, 2 = darunter, −1 = wie bei dieser Anweisung üblich.
 * [beatTo]: „♩. = ♩“ – der Notenwert dahinter dauert jetzt so lange wie [beat] davor.
 * [untilMeasure]/[untilTick]: Ende der Strichelung („cresc. - - -“), −1 = keine.
 */
data class WordMark(
    val measure: Int, val tick: Int, val staff: Int, val text: String, val kind: WordKind,
    val bpm: Float? = null, val beat: BeatUnit? = null, val place: Int = -1, val untilMeasure: Int = -1, val untilTick: Int = 0,
    val beatTo: BeatUnit? = null,
) {
    val above: Boolean get() = if (place >= 0) place == 0 else kind.above
    val belowBass: Boolean get() = if (place >= 0) place == 2 else kind.belowBass
    /** Gedrucktes Swingzeichen „(♫ = ♩³♪)“ statt eines Worts bzw. dahinter. */
    val swingSign: Boolean get() = kind == WordKind.SWING && beat != null && bpm == null
    /** Nur eine Tempoänderung aus einer Datei, ohne etwas Gedrucktes. */
    val hidden: Boolean get() = text.isEmpty() && beat == null
}
