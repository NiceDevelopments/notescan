package com.nicedevelopments.vomblatt.recognize

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.chaquo.python.PyException
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import com.nicedevelopments.vomblatt.BuildConfig
import com.nicedevelopments.vomblatt.R
import com.nicedevelopments.vomblatt.data.Library
import com.nicedevelopments.vomblatt.model.ChordEye
import com.nicedevelopments.vomblatt.model.OcrText
import com.nicedevelopments.vomblatt.model.PhotoMarks
import com.nicedevelopments.vomblatt.model.SystemGeom
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Notenerkennung mit homr (AGPL-3.0) direkt auf dem Gerät: Python-Teil über Chaquopy,
 * die neuronalen Netze über den eigenen Rechenkern (src/main/cpp, vomblatt_netz.py).
 */
class HomrRecognizer private constructor(private val context: Context) : Recognizer {
    override val available = true

    /** Wird aus Python aufgerufen (vomblatt_omr.recognize). */
    class ProgressSink(private val onProgress: (Progress) -> Unit, private val onOverlay: (Overlay) -> Unit, private val isCancelled: () -> Boolean = { false }) {
        /** Wird aus Python bei jedem Fortschritt gefragt: hat der Nutzer abgebrochen? */
        @Suppress("unused")
        fun cancelled(): Boolean = isCancelled()

        // geschrieben aus Python (auch aus dessen Nebenarbeiten), gelesen im Erkenner
        @Volatile var json: String? = null
        @Volatile var pedals: String? = null
        @Volatile var hairpins: String? = null

        @Suppress("unused")
        fun hairpins(json: String) { hairpins = json }

        /** Segno-/Coda-Zeichen (vomblatt_signs): [{"type","l","t","r","b","system"}] in Fotopixeln. */
        val signs = CompletableDeferred<String?>()

        @Suppress("unused")
        fun signs(json: String) { signs.complete(json) }

        @Suppress("unused")
        fun pedals(json: String) { pedals = json }

        @Suppress("unused")
        fun overlay(json: String) {
            this.json = json
            runCatching { Overlay.parse(json) }.onSuccess(onOverlay)
                .onFailure { android.util.Log.w("VomBlatt", "Overlay", it) }
        }

        @Suppress("unused")
        fun update(phase: String, done: Int, total: Int) {
            val p = runCatching { Progress.Phase.valueOf(phase) }.getOrNull() ?: return
            onProgress(Progress(p, done, total))
        }
    }

    // Erkennungen laufen hier zu Ende, auch wenn der Aufrufer sein (vorläufiges) Ergebnis schon hat
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Nach einem Auftrag: Modelle schließen – unter derselben Sperre wie die Erkennung, also nach einem laufenden Nachtrag. */
    override fun release() {
        scope.launch { busy.withLock { if (Python.isStarted()) runCatching { Python.getInstance().getModule("vomblatt_omr").callAttr("release") } } }
    }

    override fun prepare() { scope.launch { busy.withLock { runCatching { load() }.onFailure { android.util.Log.w("VomBlatt", "Vorladen", it) } } } }

    /** Python starten und Modelle laden (geht nur einmal wirklich los; dauert kalt gut eine Sekunde). */
    private fun load(): PyObject {
        if (!Python.isStarted()) Python.start(AndroidPlatform(context))
        val module = Python.getInstance().getModule("vomblatt_omr")
        // Absturzbericht für Abstürze in nativen Bibliotheken (OpenCV): Python-Aufrufstelle in eine Datei schreiben
        if (!faultInstalled) runCatching {
            module.callAttr("install_faulthandler", File(context.filesDir, "python_fault.txt").absolutePath)
            faultInstalled = true
        }
        ModelFiles.assets = context.assets
        module.callAttr("prepare", "asset:models")
        return module
    }

    override suspend fun recognize(photo: File, onProgress: (Progress) -> Unit, onOverlay: (Overlay) -> Unit, inheritedTime: String?): Recognition {
        val result = CompletableDeferred<Recognition>()
        // Nie zwei Erkennungen gleichzeitig: eine abgebrochene läuft in Python noch bis zur nächsten Prüfstelle weiter
        // und teilt sich die Modelle mit der neuen
        val job = scope.launch {
            try { busy.withLock { recognizeLocked(photo, onProgress, onOverlay, inheritedTime, result) } }
            catch (e: Throwable) { if (!result.completeExceptionally(e)) android.util.Log.w("VomBlatt", "Nachtrag", e) }
        }
        try { return result.await() } catch (e: kotlinx.coroutines.CancellationException) { job.cancel(); throw e }
    }

    override suspend fun split(photo: File): Recognizer.Halves? = withContext(Dispatchers.Default) {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(photo.absolutePath, o)
        if (minOf(o.outWidth, o.outHeight) <= 0) return@withContext null
        val (left, right) = listOf("links", "rechts").map { File(photo.parentFile, "${photo.nameWithoutExtension}_$it.jpg") }
        runCatching {
            val t0 = android.os.SystemClock.elapsedRealtime()
            val json = busy.withLock { load().callAttr("teilen", photo.absolutePath, left.absolutePath, right.absolutePath).toString() }
            android.util.Log.d("VomBlatt", "Zwei Hälften: ${json.ifEmpty { "nein" }} (${android.os.SystemClock.elapsedRealtime() - t0} ms)")
            if (json.isEmpty()) null else org.json.JSONObject(json).let { Recognizer.Halves(left, right, it.getBoolean("links"), it.getBoolean("rechts")) }
        }.onFailure { android.util.Log.w("VomBlatt", "Teilen", it) }.getOrNull()
    }

    override suspend fun turn(photo: File): Boolean = withContext(Dispatchers.Default) {
        runCatching { busy.withLock { load().callAttr("aufrichten", photo.absolutePath).toInt() } != 0 }
            .onFailure { android.util.Log.w("VomBlatt", "Aufrichten", it) }.getOrDefault(false)
            .also { android.util.Log.d("VomBlatt", "Keine Notenzeilen, gedreht: $it") }
    }

    override suspend fun title(photo: File): TitleReader.Head? = withContext(Dispatchers.Default) {
        runCatching { TitleReader.open(photo)?.let { s -> TitleReader.heading(s).also { s.bmp.recycle() } } }
            .onFailure { android.util.Log.w("VomBlatt", "Titel", it) }.getOrNull()
    }

    /** Legt das Ergebnis in [result] ab, sobald Noten und Text gelesen sind, und liest danach Fingersätze und Notizen. */
    private suspend fun recognizeLocked(
        photo: File, onProgress: (Progress) -> Unit, onOverlay: (Overlay) -> Unit, inheritedTime: String?, result: CompletableDeferred<Recognition>,
    ): Unit = withContext(Dispatchers.Default) {
        val job = coroutineContext[kotlinx.coroutines.Job]
        val isCancelled = { job?.isCancelled == true }
        onProgress(Progress(Progress.Phase.PREPARE))
        val clock = Clock()
        val loading = async { clock.run("laden") { load() } }
        // Aufrecht drehen und auf vernünftige Größe bringen; die Datei wird ersetzt,
        // damit Notenpositionen und gespeichertes Foto dasselbe Koordinatensystem haben.
        // Original in voller Auflösung behalten: winzige Fingersatz-Ziffern liest man dort besser
        val original = File(photo.parentFile, photo.name + ".orig")
        runCatching { photo.copyTo(original, overwrite = true) }
        val bmp = Library.decodeUpright(photo, 2600)
        // daneben schreiben und umbenennen: Die Oberfläche zeigt das Foto vielleicht gerade
        File(photo.parentFile, photo.name + ".tmp").let { t -> t.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }; if (!t.renameTo(photo)) { t.copyTo(photo, overwrite = true); t.delete() } }
        bmp.recycle()
        // Schief aufgenommene Blätter dreht Python in beiden Dateien gerade, bevor irgendwer Lagen darin misst (kleine Drehungen lässt es)
        if (!photo.name.startsWith("pdf_")) runCatching {
            val turned = loading.await().callAttr("gerade_ruecken", photo.absolutePath, original.absolutePath).toDouble()
            if (turned != 0.0) android.util.Log.d("VomBlatt", "Blatt gerade gedreht: %.1f Grad".format(turned))
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; android.util.Log.w("VomBlatt", "Gerade drehen", it) }
        val workWidth = BitmapFactory.Options().apply { inJustDecodeBounds = true; BitmapFactory.decodeFile(photo.absolutePath, this) }.outWidth
        val overlay = CompletableDeferred<Overlay?>()
        val sink = ProgressSink(onProgress, { o -> overlay.complete(o); onOverlay(o) }, isCancelled)
        // PDF-Seiten (gerendert, „pdf_…“) enthalten keine Bleistift-Notizen: nur Fingersatz-Kandidaten suchen
        val withNotes = !photo.name.startsWith("pdf_")
        val out = File(photo.parentFile, photo.name + ".notes.png")
        val later = CompletableDeferred<Recognition.Later?>()
        // Wer den Nachtrag nicht mehr braucht, bricht ihn ab
        later.invokeOnCompletion { if (it != null) job?.cancel() }
        clock.lap("Foto")
        try {
            // Neben dem Notenlesen läuft das Lesen von Titel und Text (hier) und das Suchen von Pedal, Gabeln und Sprungzeichen
            // (vomblatt_omr._nebenher). Was dort schiefgeht, kostet nur das jeweilige Ergebnis, nicht die Noten.
            val page = async {
                try {
                    val sheet = clock.run("Seite lesen") { TitleReader.open(photo) } ?: return@async null
                    val ov = overlay.await() ?: return@async null
                    readText(sheet, ov, sink, clock)
                }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { android.util.Log.w("VomBlatt", "Text", e); null }
            }
            val xml = try {
                val module = loading.await()
                module.callAttr("recognize", photo.absolutePath, "asset:models", sink, inheritedTime, original.absolutePath, withNotes).toString()
            } finally { overlay.complete(null); sink.signs.complete(null) }
            clock.lap("Noten")
            val p = page.await()
            ensureActive()
            val systems = overlay.await()?.systems().orEmpty()
            val lines = p?.lines.orEmpty()
            result.complete(Recognition(xml, p?.head?.title, p?.head?.tempo, sink.json, sink.pedals, sink.hairpins, lines, later = later, titleSize = p?.head?.size ?: 0f, titleAbove = p?.head?.above ?: 0f))
            android.util.Log.d("VomBlatt", "Zeit bis zum Stück: $clock")
            // Danach Fingersätze und Bleistiftnotizen
            val rest = try { readRest(photo, original, workWidth, lines, p?.head?.title, systems, loading.await(), out, withNotes, clock) }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { android.util.Log.w("VomBlatt", "Fingersätze und Notizen", e); null }
            android.util.Log.d("VomBlatt", "Zeit je Schritt: $clock")
            later.complete(rest)
        } catch (e: PyException) {
            // abgebrochen: keine Fehlermeldung, die Erkennung endet einfach
            if (isCancelled()) throw kotlinx.coroutines.CancellationException("abgebrochen")
            android.util.Log.e("VomBlatt", "homr", e)
            throw RecognitionException(explain(e.message ?: ""), e, blank = "No staffs" in e.message.orEmpty() || "No noteheads" in e.message.orEmpty())
        } finally {
            later.complete(null)
            // beendet noch laufende Nebenarbeiten und wartet auf sie
            withContext(kotlinx.coroutines.NonCancellable) {
                runCatching { loading.await().callAttr("page_done") }.onFailure { android.util.Log.w("VomBlatt", "page_done", it) }
            }
            original.delete()
            System.gc() // Bitmaps und Tensor-Puffer der Seite freigeben, bevor die nächste beginnt
        }
    }

    /** Zeit je Schritt fürs Protokoll: Dauer und Ende seit Beginn (die Schritte laufen teils gleichzeitig). */
    private class Clock {
        private val start = android.os.SystemClock.elapsedRealtime()
        private val text = StringBuilder()

        @Synchronized
        fun lap(name: String, from: Long = start) {
            val n = android.os.SystemClock.elapsedRealtime()
            text.append("$name %.1f s (bis %.1f), ".format((n - from) / 1000f, (n - start) / 1000f))
        }

        inline fun <T> run(name: String, block: () -> T): T { val t = android.os.SystemClock.elapsedRealtime(); try { return block() } finally { lap(name, t) } }
        @Synchronized
        override fun toString() = text.toString() + "gesamt %.1f s".format((android.os.SystemClock.elapsedRealtime() - start) / 1000f)
    }

    /** Titel, Tempo und Text einer Seite. */
    private class Page(val head: TitleReader.Head?, val lines: List<OcrText>)

    /** Titel, Tempo, Akkorde, Anweisungen und Liedtext einer Seite. */
    private suspend fun readText(sheet: TitleReader.Sheet, ov: Overlay, sink: ProgressSink, clock: Clock): Page = coroutineScope {
        val systems = ov.systems()
        val head = clock.run("Titel") {
            TitleReader.read(
                sheet, ov.staffBoxes.minOfOrNull { it.top }, systems.minByOrNull { it.top0 }?.ls,
                ov.staffBoxes.takeIf { it.isNotEmpty() }?.let { bx ->
                    val l = bx.minOf { it.left }; val r = bx.maxOf { it.right }; val m = (r - l) * 0.08f
                    (l - m)..(r + m)
                },
            )
        }
        ensureActive()
        // Text um die Systeme gründlich lesen (auch vergrößert) – für Akkordsymbole und um Druck von Notizen zu trennen
        var lines = sheet.lines
        var signs = emptyList<OcrText>()
        val b = if (ov.blank.isEmpty()) sheet.bmp else whitened(sheet.bmp, ov.blank)
        runCatching {
            clock.run("Text") {
                lines = TitleReader.linesWithBands(b, 1f, Overlay.bands(systems), lines)
                lines = TitleReader.names(b, 1f, Overlay.names(systems), lines)
                if (ov.blank.isNotEmpty()) lines = lines.filterNot { ov.inBlank(it.cx, it.cy) }
            }
            ensureActive()
            clock.run("Liedtext/Akkorde") {
                lines = lines + TitleReader.lyrics(b, 1f, systems, lines)
                val eye = runCatching { ChordEye(context.assets.open("chords.bin").use { it.readBytes() }) }.onFailure { android.util.Log.w("VomBlatt", "Akkordbild", it) }.getOrNull()
                if (eye != null) lines = TitleReader.looks(b, 1f, lines, eye)
                lines = com.nicedevelopments.vomblatt.model.Frames.mark(lines, systems, TitleReader.gray(b))
                lines = lines + TitleReader.chords(b, 1f, systems, lines, eye)
                lines = TitleReader.beats(b, lines)
                if (ov.blank.isNotEmpty()) lines = lines.filterNot { ov.inBlank(it.cx, it.cy) }
            }
            signs = signWords(sink.signs.await(), b, lines)
            b.recycle()
        }.onFailure { android.util.Log.w("VomBlatt", "Text", it) }
        ensureActive()
        if (BuildConfig.DEBUG) lines.chunked(40).forEach { part ->
            android.util.Log.d("VomBlatt", "Text: " + part.joinToString(" | ") { "%s@%.0f,%.0f".format(it.text, it.cx, it.cy) })
        }
        // Segno/Coda als Grafik gefunden: wie gelesene Wörter weiterreichen (Zuordnung zum Takt, Druck-Rahmen,
        // mehrere Seiten – alles wie bei Text)
        Page(head, lines + signs)
    }

    /** Griffbilder und Tabulatur vor dem Nachlesen weiß übermalen: ML Kit hält das Gitter für Buchstaben und übersieht dafür das Akkordsymbol darunter. */
    private fun whitened(bmp: android.graphics.Bitmap, boxes: List<android.graphics.RectF>): android.graphics.Bitmap {
        val out = if (bmp.isMutable) bmp else (bmp.copy(android.graphics.Bitmap.Config.ARGB_8888, true) ?: return bmp).also { bmp.recycle() }
        val canvas = android.graphics.Canvas(out)
        val paint = android.graphics.Paint()
        for (r in boxes) {
            // Papierfarbe gleich neben dem Kasten
            val x = (r.left - 3).toInt().coerceIn(0, out.width - 1); val y = r.centerY().toInt().coerceIn(0, out.height - 1)
            paint.color = out.getPixel(x, y)
            canvas.drawRect(r, paint)
        }
        return out
    }

    /** Fingersätze und Notiz-Ebene; Python hat damit schon begonnen (vomblatt_omr._nachher) und braucht dafür den gelesenen Text. */
    private suspend fun readRest(
        photo: File, original: File, workWidth: Int, lines: List<OcrText>, title: String?, systems: List<SystemGeom>, module: PyObject, out: File, withNotes: Boolean, clock: Clock,
    ): Recognition.Later = coroutineScope {
        val printed = PhotoMarks.printBoxes(lines, systems) + PhotoMarks.titleBoxes(lines, title, systems)
        android.util.Log.d("VomBlatt", "Liedtext-Zeilen je System: " + PhotoMarks.lyricRows(lines, systems).map { it.second.size })
        // Textzeilen (fünfter Wert 1): nur Druck, wenn sie so schwarz sind wie die Noten – das sieht Python im Bild
        val rows = PhotoMarks.textRows(lines, systems).map { it + 1f }
        // jedes gelesene Wort als Frage (fünfter Wert 2): Druck oder Handschrift?
        val words = if (withNotes) lines.filterNot { it.checked }.flatMap { t -> t.words.ifEmpty { listOf(t) } } else emptyList()
        val boxes = org.json.JSONArray((printed + rows + words.map { floatArrayOf(it.l, it.t, it.r, it.b, 2f) }).map { org.json.JSONArray(it.toList()) }).toString()
        val unread = org.json.JSONArray(PhotoMarks.unreadText(lines, systems).map { org.json.JSONArray(it.toList()) }).toString()
        val full = if (original.exists()) original.absolutePath else ""
        val digits = clock.run("Ziffern suchen") {
            runCatching { module.callAttr("find_digits", photo.absolutePath, boxes, full).toString() }.onFailure { android.util.Log.w("VomBlatt", "Ziffern", it) }.getOrDefault("[]")
        }
        if (BuildConfig.DEBUG) runCatching { File(context.cacheDir, "druck.json").writeText("[$boxes,$unread]") }
        ensureActive()
        // Kleine gedruckte Ziffern (Fingersätze), die die Texterkennung übersehen hat, gezielt nachlesen
        val fingers = async { clock.run("Fingersätze") { runCatching { readFingers(digits, photo, original, workWidth) }.onFailure { android.util.Log.w("VomBlatt", "Fingersätze", it) }.getOrDefault(emptyList()) } }
        val scale = clock.run("Notizen") {
            runCatching { module.callAttr("extract_notes", photo.absolutePath, boxes, out.absolutePath, full, withNotes, unread).toFloat() }
                .onFailure { android.util.Log.w("VomBlatt", "Notizen", it) }.getOrDefault(-1f)
        }
        val notes = out.takeIf { scale > 0 && it.exists() }
        File(out.absolutePath.removeSuffix(".png") + ".digits.json").delete()
        val hand = File(out.absolutePath.removeSuffix(".png") + ".hand.json")
        val (written, spots) = runCatching {
            val o = org.json.JSONObject(hand.readText())
            val t = o.getJSONArray("texte"); val p = o.getJSONArray("stellen")
            (0 until t.length()).map { words[t.getInt(it)] } to (0 until p.length()).map { i -> p.getJSONArray(i).let { a -> FloatArray(4) { a.getDouble(it).toFloat() } } }
        }.getOrDefault(emptyList<OcrText>() to emptyList())
        hand.delete()
        if (written.isNotEmpty()) android.util.Log.d("VomBlatt", "Handschrift, kein Druck: " + written.joinToString(" | ") { it.text })
        if (notes == null) return@coroutineScope Recognition.Later(fingers.await(), null, 1f)
        Recognition.Later(
            // eine handgeschriebene Ziffer steht schon in der Notiz-Ebene
            fingers.await().filterNot { d -> spots.any { d.cx in it[0]..it[2] && d.cy in it[1]..it[3] } },
            notes, scale, written.map { floatArrayOf(it.l, it.t, it.r, it.b) },
        )
    }

    /** Fingersatz-Kandidaten aus Python ([json]) mit der Texterkennung abgleichen; Ergebnis in Koordinaten des Arbeitsfotos. */
    private fun readFingers(json: String, photo: File, original: File, workWidth: Int): List<OcrText> {
        val arr = org.json.JSONArray(json)
        // [x0, y0, x1, y1, ziffer, wert, abstand, an_linie, beste_ziffer, größe_passt]; nur ziffernähnliche Stücke lesen
        val raw = (0 until arr.length()).map { i -> arr.getJSONArray(i).let { a -> FloatArray(a.length()) { a.getDouble(it).toFloat() } } }
            .filter { it.size >= 9 && (it[4] > 0f || it[5] >= 0.75f) }
        if (raw.isEmpty()) return emptyList()
        // aus dem Original lesen (größer), Ergebnis zurück auf das Arbeitsfoto umrechnen
        val b = runCatching { if (original.exists()) Library.decodeUpright(original, 4200) else null }.getOrNull()
            ?: BitmapFactory.decodeFile(photo.absolutePath) ?: return emptyList()
        val f = b.width.toFloat() / workWidth
        if (BuildConfig.DEBUG) TitleReader.debugDir = context.cacheDir
        val read = TitleReader.readDigits(b, raw.map { v ->
            TitleReader.DigitCandidate(FloatArray(4) { v[it] * f }, v[4].toInt(), v[8].toInt(), v[5], v[6], v.size < 10 || v[9] > 0f)
        })
        android.util.Log.d("VomBlatt", "Fingersätze aus Bild ${b.width} px (Faktor %.2f)".format(f))
        b.recycle()
        return read.map { it.copy(l = it.l / f, t = it.t / f, r = it.r / f, b = it.b / f) }
    }

    /** Gefundene Sprungzeichen als Text „Segno“/„Coda“ (WordKind.of erkennt beide; gezeichnet wird das Zeichen). */
    private fun signWords(json: String?, bmp: android.graphics.Bitmap, lines: List<OcrText>): List<OcrText> = runCatching {
        val a = org.json.JSONArray(json ?: return emptyList())
        (0 until a.length()).mapNotNull { i ->
            val o = a.getJSONObject(i)
            var beat: Float? = null
            val text = when (o.optString("type")) {
                "segno" -> "Segno"; "schlange" -> "Segno 2"
                "coda" -> "Coda" + (signNumber(o, lines)?.let { " $it" } ?: "")
                "strich" -> PhotoMarks.DASHES; "swing" -> PhotoMarks.SWING_SIGN
                "gleich" -> {
                    // „♩. = ♩“: beide Notenwerte im Bild ansehen; steht rechts eine Zahl, ist es eine gewöhnliche Metronomangabe
                    val (l, r) = listOf("links", "rechts").map { k -> o.getJSONArray(k).let { q -> TitleReader.valueAt(bmp, q.getDouble(0).toFloat(), q.getDouble(1).toFloat(), q.getDouble(2).toFloat(), q.getDouble(3).toFloat()) } }
                    val e = o.getJSONArray("mitte").let { q -> (q.getDouble(0) + q.getDouble(2)).toFloat() / 2 to (q.getDouble(1) + q.getDouble(3)).toFloat() / 2 }
                    if (l == null || r == null || lines.any { PhotoMarks.metronome(it.text) != null && e.first in it.l..it.r && e.second in it.t..it.b }) return@mapNotNull null
                    beat = l
                    // die Texterkennung lässt „♩ =“ manchmal weg und liest nur „ca. 94“
                    val size = (o.getDouble("b") - o.getDouble("t")).toFloat()
                    val number = lines.firstNotNullOfOrNull { t -> if (e.second in t.t - 0.2f * size..t.b + 0.2f * size && t.l > e.first && t.l < o.getDouble("r").toFloat()) PhotoMarks.metronome("= " + t.text.trim()) else null }
                    if (number != null) "= " + number.toInt() else PhotoMarks.EQUATION + r
                }
                else -> return@mapNotNull null
            }
            OcrText(
                text, o.getDouble("l").toFloat(), o.getDouble("t").toFloat(), o.getDouble("r").toFloat(), o.getDouble("b").toFloat(), beat = beat,
            )
        }.also { if (it.isNotEmpty()) android.util.Log.d("VomBlatt", "Sprungzeichen: ${it.map { w -> w.text }}") }
    }.getOrElse { android.util.Log.w("VomBlatt", "Sprungzeichen", it); emptyList() }

    /** „𝄌1“, „𝄌2“: kleine Zahl gleich rechts neben dem Coda-Zeichen. Oft liest ML Kit das Zeichen als 0 davor („01“) oder den Akkord dahinter mit („2 E“). */
    private fun signNumber(o: org.json.JSONObject, lines: List<OcrText>): Int? {
        val (l, t, r, b) = listOf("l", "t", "r", "b").map { o.getDouble(it).toFloat() }
        val h = b - t
        return lines.flatMap { it.words.ifEmpty { listOf(it) } }.filter { it.cy in t..b + 0.2f * h && it.b - it.t < 1.1f * h && it.l > l - 0.3f * h && it.l < r + 0.6f * h && it.r > r }
            .firstNotNullOfOrNull { Regex("^[0OoQ@DΦφ⊕©]?\\s*([1-4])(?![0-9.,:])").find(it.text.trim())?.groupValues?.get(1)?.toInt() }
    }

    private fun explain(msg: String): String = when {
        "Only tablature" in msg -> context.getString(R.string.err_tab)
        "No noteheads or clefs" in msg -> context.getString(R.string.err_no_notes)
        "staff" in msg.lowercase() -> context.getString(R.string.err_staff)
        "MemoryError" in msg || "OutOfMemory" in msg -> context.getString(R.string.err_memory)
        // technische Einzelheiten stehen im Protokoll, nicht in der Meldung
        else -> context.getString(R.string.err_generic)
    }

    companion object {
        private val busy = kotlinx.coroutines.sync.Mutex()
        @Volatile private var faultInstalled = false

        /**
         * Chaquopys OpenCV/numpy-Bausteine sind nur für 4-KB-Speicherseiten gebaut. Auf Geräten mit
         * 16-KB-Seiten lädt Android sie ab 16 (API 36) im Kompatibilitätsmodus (`pageSizeCompat` im Manifest), davor nicht.
         */
        val pageSizeSupported: Boolean
            get() = runCatching { android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE) <= 4096L || android.os.Build.VERSION.SDK_INT >= 36 }.getOrDefault(true)

        fun createOrNull(context: Context): Recognizer? =
            if (pageSizeSupported) HomrRecognizer(context.applicationContext) else null
    }
}
