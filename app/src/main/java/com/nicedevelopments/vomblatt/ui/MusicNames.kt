package com.nicedevelopments.vomblatt.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.nicedevelopments.vomblatt.R
import com.nicedevelopments.vomblatt.model.NoteType
import com.nicedevelopments.vomblatt.model.Pitch

/**
 * Ton- und Tonartnamen in der Schreibweise des jeweiligen Landes: Deutsch und der Norden mit H und
 * „-is/-es“, romanische Sprachen mit Do-Re-Mi, Japanisch/Koreanisch mit eigenen Silben, sonst
 * Buchstaben mit ♯/♭. Die Daten hier statt in strings.xml, weil es Regeln sind, keine Sätze.
 */
object MusicNames {
    /**
     * Von Hand gewählte Schreibweise (Gideon 01.01.2027): true = H und B, false = international B und B♭, null = nicht gewählt, dann gilt die
     * Landessitte und auf Deutsch steht das internationale Zeichen dabei. Gilt nur in Sprachen, die H schreiben ([choice]).
     */
    var useH: Boolean? by androidx.compose.runtime.mutableStateOf(null)
        internal set

    /** Gibt es in dieser Sprache etwas zu wählen? */
    fun choice(lang: String) = lang in GERMANIC

    private fun prefs(c: android.content.Context) = c.getSharedPreferences("app", android.content.Context.MODE_PRIVATE)
    fun load(c: android.content.Context) {
        useH = if (choice(c.getString(R.string.ui_language)) && prefs(c).contains("noteH")) prefs(c).getBoolean("noteH", true) else null
    }
    fun choose(c: android.content.Context, h: Boolean) { prefs(c).edit().putBoolean("noteH", h).apply(); useH = h }

    /** Akkordsymbole in der gewählten Schreibweise, nur zum Anzeigen; ohne Wahl bleiben sie, wie sie gedruckt sind. */
    fun chords(s: com.nicedevelopments.vomblatt.model.Score): com.nicedevelopments.vomblatt.model.Score {
        val h = useH ?: return s
        return s.copy(
            chordSymbols = com.nicedevelopments.vomblatt.model.Transpose.spelled(s.chordSymbols, h),
            ensemble = s.ensemble?.let { e -> e.copy(lines = e.lines.map { it.copy(name = instrument(it.name)) }) },
        )
    }

    private val TUNED_B = Regex("(?<![\\p{L}♭])(?:B(?:b|♭|[- ]?[Ff]lat)?|H)(?![\\p{L}♭♯#.])")

    /**
     * Gedruckter Instrumentname in der gewählten Schreibweise, nur zum Anzeigen: „B♭ Trompete“ heißt mit H „B Trompete“, „Horn in H“ mit B „Horn in B“.
     * Gelesen und transponiert wird immer nach dem gedruckten Namen. Ohne Wahl bleibt er, wie er auf dem Blatt steht.
     */
    fun instrument(name: String): String {
        val h = useH ?: return name
        val alter = com.nicedevelopments.vomblatt.model.PartNames.bTuning(name) ?: return name
        return TUNED_B.find(name)?.let { name.replaceRange(it.range, if (alter == 0) (if (h) "H" else "B") else if (h) "B" else "B♭") } ?: name
    }

    /** Dur-Tonarten von 7 ♭ bis 7 ♯ als (Stammton 0–6, Vorzeichen). */
    private val KEYS = arrayOf(0 to -1, 4 to -1, 1 to -1, 5 to -1, 2 to -1, 6 to -1, 3 to 0, 0 to 0, 4 to 0, 1 to 0, 5 to 0, 2 to 0, 6 to 0, 3 to 1, 0 to 1)

    /** Gespeicherte Tonart der Bibliothek (deutsch, z. B. „Fis-Dur“, „fis-Moll“) → (Zahl der Vorzeichen, Moll). */
    private val STORED = arrayOf("Ces", "Ges", "Des", "As", "Es", "B", "F", "C", "G", "D", "A", "E", "H", "Fis", "Cis")
    private val STORED_MINOR = arrayOf("as", "es", "b", "f", "c", "g", "d", "a", "e", "h", "fis", "cis", "gis", "dis", "ais")
    fun keyOfStored(key: String): Pair<Int, Boolean>? = when {
        key.endsWith("-Moll") -> STORED_MINOR.indexOf(key.removeSuffix("-Moll")).takeIf { it >= 0 }?.let { (it - 7) to true }
        else -> STORED.indexOf(key.removeSuffix("-Dur")).takeIf { it >= 0 }?.let { (it - 7) to false }
    }

    private val GERMANIC = setOf("de", "pl", "cs", "da", "nb", "no", "fi", "sv")
    private val SOLFEGE = mapOf(
        "fr" to arrayOf("Do", "Ré", "Mi", "Fa", "Sol", "La", "Si"),
        "es" to arrayOf("Do", "Re", "Mi", "Fa", "Sol", "La", "Si"),
        "it" to arrayOf("Do", "Re", "Mi", "Fa", "Sol", "La", "Si"),
        "pt" to arrayOf("Dó", "Ré", "Mi", "Fá", "Sol", "Lá", "Si"),
        "ru" to arrayOf("до", "ре", "ми", "фа", "соль", "ля", "си"),
        "ar" to arrayOf("دو", "ري", "مي", "فا", "صول", "لا", "سي"),
    )
    private const val LETTERS = "CDEFGAB"

    private fun accSymbol(alter: Int) = when (alter) { -2 -> "𝄫"; -1 -> "♭"; 1 -> "♯"; 2 -> "𝄪"; else -> "" }

    /** Deutsche Schreibweise (Fis, Es, As, B, H); Schwedisch verdoppelt das s (Fiss, Ess, Ass). */
    private fun germanic(step: Int, alter: Int, lang: String): String {
        if (step == 6 && useH == false) return "B" + accSymbol(alter)
        val base = "CDEFGAH"[step].toString()
        if (step == 6 && alter == -1) return "B"
        val acc = when (alter) {
            -2 -> "eses"; -1 -> if (step == 2 || step == 5) "s" else "es"; 1 -> "is"; 2 -> "isis"; else -> ""
        }
        val sv = if (lang == "sv" && acc.endsWith("s")) acc + "s" else acc
        return base + sv
    }

    private fun dutch(step: Int, alter: Int): String {
        val base = LETTERS[step].toString()
        val acc = when (alter) { -2 -> "eses"; -1 -> if (step == 2 || step == 5) "s" else "es"; 1 -> "is"; 2 -> "isis"; else -> "" }
        return base + acc
    }

    fun pitch(p: Pitch, lang: String): String = note(p, lang) + (if (lang == "fr" || lang == "it") p.octave - 1 else p.octave)

    /** Ton ohne Oktave: „Es“, „E♭“, „mi♭“. */
    fun note(p: Pitch, lang: String): String = when {
        lang in GERMANIC -> germanic(p.step, p.alter, lang)
        lang == "nl" -> dutch(p.step, p.alter)
        // hinter dem ♭ ein unsichtbares Richtungszeichen, sonst rutscht es in arabischen Sätzen ans andere Ende
        lang in SOLFEGE -> SOLFEGE.getValue(lang)[p.step] + accSymbol(p.alter) + (if (lang == "ar" && p.alter != 0) "\u200F" else "")
        else -> LETTERS[p.step] + accSymbol(p.alter)
    }

    /** Silben für Länder, die sonst Buchstaben schreiben: In Japan und Korea lernt man Noten so. */
    private val SYLLABLES = mapOf(
        "ja" to arrayOf("ド", "レ", "ミ", "ファ", "ソ", "ラ", "シ"),
        "ko" to arrayOf("도", "레", "미", "파", "솔", "라", "시"),
        "th" to arrayOf("โด", "เร", "มี", "ฟา", "ซอล", "ลา", "ที"),
        "en" to arrayOf("Do", "Re", "Mi", "Fa", "Sol", "La", "Ti"),
    )

    /** Schreiben hier die meisten Do Re Mi über die Noten? */
    fun usesSyllables(lang: String) = lang in SOLFEGE || lang == "ja" || lang == "ko"

    /** Name über der Note: C D E in der Schreibweise des Landes ([syllables] = false) oder Do Re Mi mit fester Lage (C = Do). */
    fun above(p: Pitch, lang: String, syllables: Boolean): String = when {
        syllables -> (SOLFEGE[lang] ?: SYLLABLES[lang] ?: SOLFEGE.getValue("it"))[p.step] + accSymbol(p.alter)
        lang in SOLFEGE -> LETTERS[p.step] + accSymbol(p.alter)
        else -> note(p, lang)
    }

    /** Deutsch: B und H verwechselt man leicht mit dem internationalen B, deshalb steht es dabei (Gideon, 31.12.2026): „ (int. B♭)“, „ (int. B)“, sonst leer. */
    fun world(p: Pitch, lang: String): String = if (useH == null && lang == "de" && p.step == 6 && p.alter in -1..0) " (int. ${note(p, "en")})" else ""

    fun key(fifths: Int, lang: String, minor: Boolean = false): String {
        if (minor) return minorKey(fifths, lang)
        val (step, alter) = KEYS.getOrNull(fifths + 7) ?: return "?"
        return when (lang) {
            "de" -> germanic(step, alter, lang) + "-Dur"
            "pl", "da", "nb", "no", "sv" -> germanic(step, alter, lang) + "-dur"
            "cs" -> germanic(step, alter, lang) + " dur"
            "fi" -> germanic(step, alter, lang) + "-duuri"
            "nl" -> dutch(step, alter) + " groot"
            "fr" -> SOLFEGE.getValue(lang)[step] + accSymbol(alter) + " majeur"
            "es" -> SOLFEGE.getValue(lang)[step] + accSymbol(alter) + " mayor"
            "it" -> SOLFEGE.getValue(lang)[step] + accSymbol(alter) + " maggiore"
            "pt" -> SOLFEGE.getValue(lang)[step] + accSymbol(alter) + " maior"
            "ru" -> SOLFEGE.getValue(lang)[step] + (when (alter) { -1 -> "-бемоль"; 1 -> "-диез"; else -> "" }) + " мажор"
            "ar" -> SOLFEGE.getValue(lang)[step] + accSymbol(alter) + " الكبير"
            "ja" -> (when (alter) { -1 -> "変"; 1 -> "嬰"; else -> "" }) + "ハニホヘトイロ"[step] + "長調"
            "ko" -> (when (alter) { -1 -> "내림"; 1 -> "올림"; else -> "" }) + "다라마바사가나"[step] + "장조"
            "zh" -> (when (alter) { -1 -> "降"; 1 -> "升"; else -> "" }) + LETTERS[step] + "大调"
            "hi" -> LETTERS[step] + accSymbol(alter) + " मेजर"
            "th" -> LETTERS[step] + accSymbol(alter) + " เมเจอร์"
            "id", "in" -> LETTERS[step] + accSymbol(alter) + " mayor"
            else -> LETTERS[step] + accSymbol(alter) + " major"
        }
    }

    /** Moll-Tonart mit [fifths] Vorzeichen (a-Moll bei 0), in der Schreibweise des Landes. */
    fun minorKey(fifths: Int, lang: String): String {
        if (fifths !in -7..7) return "?"
        val (step, alter) = com.nicedevelopments.vomblatt.model.KeyMode.minorTonic(fifths)
        return when (lang) {
            "de" -> germanic(step, alter, lang).lowercase() + "-Moll"
            "pl", "nb", "no", "sv" -> germanic(step, alter, lang).lowercase() + "-moll"
            "da" -> germanic(step, alter, lang).lowercase() + "-mol"
            "cs" -> germanic(step, alter, lang).lowercase() + " moll"
            "fi" -> germanic(step, alter, lang).lowercase() + "-molli"
            "nl" -> dutch(step, alter) + " klein"
            "fr" -> SOLFEGE.getValue(lang)[step].lowercase() + accSymbol(alter) + " mineur"
            "es" -> SOLFEGE.getValue(lang)[step] + accSymbol(alter) + " menor"
            "it" -> SOLFEGE.getValue(lang)[step] + accSymbol(alter) + " minore"
            "pt" -> SOLFEGE.getValue(lang)[step] + accSymbol(alter) + " menor"
            "ru" -> SOLFEGE.getValue(lang)[step] + (when (alter) { -1 -> "-бемоль"; 1 -> "-диез"; else -> "" }) + " минор"
            "ar" -> SOLFEGE.getValue(lang)[step] + accSymbol(alter) + " الصغير"
            "ja" -> (when (alter) { -1 -> "変"; 1 -> "嬰"; else -> "" }) + "ハニホヘトイロ"[step] + "短調"
            "ko" -> (when (alter) { -1 -> "내림"; 1 -> "올림"; else -> "" }) + "다라마바사가나"[step] + "단조"
            "zh" -> (when (alter) { -1 -> "降"; 1 -> "升"; else -> "" }) + LETTERS[step].lowercase() + "小调"
            "hi" -> LETTERS[step] + accSymbol(alter) + " माइनर"
            "th" -> LETTERS[step] + accSymbol(alter) + " ไมเนอร์"
            "id", "in" -> LETTERS[step] + accSymbol(alter) + " minor"
            else -> LETTERS[step] + accSymbol(alter) + " minor"
        }
    }
}

/** Sprache der angezeigten Texte, nicht die des Geräts: Auf Handys mit traditionellem Chinesisch ist die App englisch. */
@Composable
private fun lang(): String = stringResource(R.string.ui_language)

@Composable
fun keyLabel(fifths: Int?, minor: Boolean = false): String = if (fifths == null) "?" else MusicNames.key(fifths, lang(), minor)

@Composable
fun noteLabel(p: Pitch): String = MusicNames.note(p, lang())

/** Zusatz hinter dem Tonnamen auf Deutsch: „ (int. B♭)“ hinter B, „ (int. B)“ hinter H. */
@Composable
fun worldLabel(p: Pitch): String = MusicNames.world(p, lang())

@Composable
fun pitchLabel(p: Pitch): String = MusicNames.pitch(p, lang())

@Composable
fun noteTypeLabel(t: NoteType, dotted: Boolean): String {
    val name = stringResource(
        when (t) {
            NoteType.WHOLE -> R.string.note_whole
            NoteType.HALF -> R.string.note_half
            NoteType.QUARTER -> R.string.note_quarter
            NoteType.EIGHTH -> R.string.note_eighth
            NoteType.SIXTEENTH -> R.string.note_sixteenth
            NoteType.THIRTY_SECOND -> R.string.note_32nd
            NoteType.SIXTY_FOURTH -> R.string.note_64th
            NoteType.HUNDRED_28TH -> R.string.note_128th
            NoteType.BREVE -> R.string.note_breve
        }
    )
    return if (dotted) stringResource(R.string.dotted_fmt, name) else name
}
