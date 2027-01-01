package com.nicedevelopments.vomblatt.recognize

import android.content.Context
import java.io.File

/** Fortschritt der Erkennung, in Schritten, die homr tatsächlich durchläuft. */
data class Progress(val phase: Phase, val done: Int = 0, val total: Int = 0) {
    enum class Phase(@androidx.annotation.StringRes val label: Int) {
        PREPARE(com.nicedevelopments.vomblatt.R.string.phase_prepare),
        SEGMENT(com.nicedevelopments.vomblatt.R.string.phase_segment),
        STAFFS(com.nicedevelopments.vomblatt.R.string.phase_staffs),
        READ(com.nicedevelopments.vomblatt.R.string.phase_read),
        WRITE(com.nicedevelopments.vomblatt.R.string.phase_write),
    }
}

/** Was die Erkennung auf dem Foto gefunden hat (Fotokoordinaten), für die Live-Ansicht. */
class Overlay(val staffLines: List<List<FloatArray>>, val staffBoxes: List<android.graphics.RectF>, val notes: FloatArray, val bars: List<FloatArray> = emptyList(),
    /** Kästen der Tabulatur-Zeilen (TAB) und Griffbilder: Was darin steht, ist kein Text. */
    val blank: List<android.graphics.RectF> = emptyList()) {
    fun inBlank(x: Float, y: Float) = blank.any { it.contains(x, y) }

    val noteCount: Int get() = notes.size / 2

    /** Lage der Klaviersysteme aus den erkannten Notenlinien (je System 5 oder 10 Linien). */
    fun systems(): List<com.nicedevelopments.vomblatt.model.SystemGeom> =
        staffLines.mapIndexedNotNull { i, lines ->
            if (lines.size < 5) return@mapIndexedNotNull null
            val ys = lines.map { l -> (1 until l.size step 2).map { l[it] }.average().toFloat() }
            val ls = (1 until minOf(5, ys.size)).map { ys[it] - ys[it - 1] }.sorted().let { it[it.size / 2] }
            val box = staffBoxes.getOrNull(i)
            com.nicedevelopments.vomblatt.model.SystemGeom(
                ys[0], ys[4], if (ys.size >= 10) ys[5] else ys[4], ys.last(),
                box?.left ?: 0f, box?.right ?: Float.MAX_VALUE, ls, lines[0], bars.getOrNull(i) ?: FloatArray(0),
            )
        }

    companion object {
        /** Streifen, in denen Akkordsymbole und Anweisungen stehen: über, zwischen und unter den Systemen. */
        fun bands(systems: List<com.nicedevelopments.vomblatt.model.SystemGeom>): List<android.graphics.RectF> =
            systems.flatMap { g ->
                val lift = g.topLine.filterIndexed { i, _ -> i % 2 == 1 }.minOrNull()?.let { it - g.top0 } ?: 0f
                val drop = g.topLine.filterIndexed { i, _ -> i % 2 == 1 }.maxOrNull()?.let { it - g.top0 } ?: 0f
                listOf(
                    android.graphics.RectF(g.left - 6 * g.ls, g.top0 + lift - 7 * g.ls, g.right + 2 * g.ls, g.top0 + drop + g.ls),
                    // nur die Akkordzeile (ohne Fingersätze darunter, die einzelne Buchstaben verdecken)
                    android.graphics.RectF(g.left - 6 * g.ls, g.top0 + lift - 6.5f * g.ls, g.right + 2 * g.ls, g.top0 + drop - 3.2f * g.ls),
                    android.graphics.RectF(g.left - 2 * g.ls, g.bot0 + lift, g.right + 2 * g.ls, g.top1 + drop),
                    // dicht über dem System (einzelne Akkordbuchstaben, die in den größeren Streifen untergehen)
                    android.graphics.RectF(g.left - 2 * g.ls, g.top0 + lift - 4.5f * g.ls, g.right + 2 * g.ls, g.top0 + drop + 0.5f * g.ls),
                    android.graphics.RectF(g.left - 2 * g.ls, g.bot1 + lift, g.right + 2 * g.ls, g.bot1 + drop + 5 * g.ls),
                )
            }

        /** Namen der Stimmen links neben den Systemen eines mehrstimmigen Satzes. */
        fun names(systems: List<com.nicedevelopments.vomblatt.model.SystemGeom>): List<android.graphics.RectF> {
            val single = systems.filter { it.top1 - it.bot0 <= 0.5f * it.ls }
            return if (single.size < 2) emptyList() else systems.filter { it.left > 5 * it.ls }.sortedBy { it.top0 }.take(16).map { g ->
                android.graphics.RectF(g.left - 22 * g.ls, g.top0 - g.ls, g.left - 0.6f * g.ls, g.bot1 + g.ls)
            }
        }

        fun parse(json: String): Overlay {
            val o = org.json.JSONObject(json)
            val st = o.getJSONArray("staffs")
            val lines = mutableListOf<List<FloatArray>>()
            val boxes = mutableListOf<android.graphics.RectF>()
            val bars = mutableListOf<FloatArray>()
            for (i in 0 until st.length()) {
                val s = st.getJSONObject(i)
                val ba = s.optJSONArray("bars")
                bars.add(if (ba == null) FloatArray(0) else FloatArray(ba.length()) { ba.getDouble(it).toFloat() })
                val ls = s.getJSONArray("lines")
                lines.add((0 until ls.length()).map { k ->
                    val a = ls.getJSONArray(k); FloatArray(a.length()) { a.getDouble(it).toFloat() }
                })
                val b = s.getJSONArray("box")
                boxes.add(android.graphics.RectF(b.getDouble(0).toFloat(), b.getDouble(1).toFloat(), b.getDouble(2).toFloat(), b.getDouble(3).toFloat()))
            }
            val n = o.getJSONArray("notes")
            val blank = o.optJSONArray("leer")?.let { a -> (0 until a.length()).map { i -> a.getJSONArray(i).let { b -> android.graphics.RectF(b.getDouble(0).toFloat(), b.getDouble(1).toFloat(), b.getDouble(2).toFloat(), b.getDouble(3).toFloat()) } } }.orEmpty()
            return Overlay(lines, boxes, FloatArray(n.length()) { n.getDouble(it).toFloat() }, bars, blank)
        }
    }
}

/** Ergebnis: MusicXML, falls lesbar Titel und Tempo vom Blatt, dazu die gefundenen Zeilen/Noten im Foto. */
class Recognition(
    val musicXml: String, val title: String?, val tempo: Int?, val overlayJson: String?,
    /** Gefundene Pedalstellen in Fotokoordinaten (JSON aus vomblatt_omr._detect_pedals). */
    val pedalsJson: String? = null,
    /** Gefundene Gabeln in Fotokoordinaten (JSON aus vomblatt_omr._detect_hairpins). */
    val hairpinsJson: String? = null,
    /** Gelesener Text des Blatts (Akkordsymbole, Spielanweisungen). */
    val text: List<com.nicedevelopments.vomblatt.model.OcrText> = emptyList(),
    /** Freigestellte Notizen (PNG mit Transparenz) und ihr Maßstab gegenüber dem Foto. */
    val notesPng: java.io.File? = null,
    val notesScale: Float = 1f,
    /** Fingersätze und Notizen, die noch gelesen werden (null als Ergebnis: nichts) – sonst sind sie oben schon enthalten. */
    val later: kotlinx.coroutines.Deferred<Later?>? = null,
    /** Schrifthöhe des Titels und sein Abstand zur ersten Notenzeile, in Linienabständen. */
    val titleSize: Float = 0f, val titleAbove: Float = 0f,
) {
    /** Wartet auf den Nachtrag und liefert das vollständige Ergebnis. */
    suspend fun whole(): Recognition {
        val l = (later ?: return this).await()
        return Recognition(musicXml, title, tempo, overlayJson, pedalsJson, hairpinsJson, l?.printed(text) ?: text, l?.notesPng, l?.notesScale ?: 1f, null, titleSize, titleAbove)
    }

    /** Dasselbe Ergebnis mit dem Titel [head] (er steht auf der anderen Hälfte des Blatts). */
    fun titled(head: TitleReader.Head?): Recognition =
        if (head?.title == null) this
        else Recognition(musicXml, head.title, tempo ?: head.tempo, overlayJson, pedalsJson, hairpinsJson, text, notesPng, notesScale, later, head.size, head.above)

    /** Nachtrag: Fingersatz-Ziffern als Text und die Notiz-Ebene. */
    class Later(
        val fingers: List<com.nicedevelopments.vomblatt.model.OcrText>, val notesPng: java.io.File?, val notesScale: Float,
        /** Gelesene Wörter, die Handschrift sind (Rahmen im Foto): Sie stehen in der Notiz-Ebene und gelten nicht als Akkord, Anweisung … */
        val hand: List<FloatArray> = emptyList(),
    ) {
        fun printed(text: List<com.nicedevelopments.vomblatt.model.OcrText>) = com.nicedevelopments.vomblatt.model.PhotoMarks.withoutHand(text, hand) + fingers
    }
}

/** [blank]: Auf dem Bild waren keine Notenzeilen zu finden. */
class RecognitionException(message: String, cause: Throwable? = null, val blank: Boolean = false) : Exception(message, cause)

/** Liest ein Notenblatt-Foto und liefert MusicXML. Läuft vollständig auf dem Gerät. */
interface Recognizer {
    val available: Boolean
    /** Gleich wird fotografiert oder ausgewählt: alles laden, was die Erkennung braucht. */
    fun prepare() {}

    /** Nach einem Auftrag (auch abgebrochen): Modelle freigeben, sobald alles gelesen ist. */
    fun release() {}

    /**
     * [inheritedTime]: Taktart am Ende der vorigen Seite („12/8“) – gilt, wenn die Seite ohne eigene Taktart beginnt.
     * Kehrt zurück, sobald Noten und Text gelesen sind; Fingersätze und Bleistiftnotizen folgen in [Recognition.later].
     */
    suspend fun recognize(photo: File, onProgress: (Progress) -> Unit, onOverlay: (Overlay) -> Unit = {}, inheritedTime: String? = null): Recognition

    /** Ein Blatt ohne gefundene Notenzeilen liegt quer im Bild: Foto drehen (Datei wird ersetzt); false, wenn es nichts zu drehen gibt. */
    suspend fun turn(photo: File): Boolean = false

    /** Foto aufrichten, wenn es quer oder auf dem Kopf liegt (Datei wird ersetzt). Querformat-Blatt mit zwei Hälften (Liederbuch): in voller Auflösung geteilt; null bei einem gewöhnlichen Blatt. */
    suspend fun split(photo: File): Halves? = null

    /** Hälften eines Blatts, von denen mindestens eine Noten trägt. */
    class Halves(val left: File, val right: File, val notesLeft: Boolean, val notesRight: Boolean)

    /** Titel eines Blatts ohne Noten (Liedtextseite). */
    suspend fun title(photo: File): TitleReader.Head? = null

    companion object {
        fun create(context: Context): Recognizer = HomrRecognizer.createOrNull(context) ?: Unavailable(context.applicationContext)
    }

    class Unavailable(private val context: Context) : Recognizer {
        override val available = false
        override suspend fun recognize(photo: File, onProgress: (Progress) -> Unit, onOverlay: (Overlay) -> Unit, inheritedTime: String?): Recognition =
            throw RecognitionException(context.getString(com.nicedevelopments.vomblatt.R.string.err_16k))
    }
}
