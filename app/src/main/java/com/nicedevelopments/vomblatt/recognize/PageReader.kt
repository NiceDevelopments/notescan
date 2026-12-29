package com.nicedevelopments.vomblatt.recognize

import com.nicedevelopments.vomblatt.model.WordKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

/**
 * Laufende Erkennungen je Foto. Die Kamera meldet jede Seite schon beim Auslösen an: Während man das Foto prüft oder die
 * nächste Seite fotografiert, wird bereits gelesen; ✓ übernimmt den laufenden Stand, „Nochmal“ verwirft ihn.
 */
class PageReader(
    private val recognizer: Recognizer,
    private val merge: (List<Pair<File, Recognition>>, File) -> Pair<File, Recognition> = com.nicedevelopments.vomblatt.data.PageMerge::merge,
) {
    class Page internal constructor(photo: File) {
        /** Bild, das gerade gelesen wird (bei einem Blatt mit zwei Hälften eine davon). */
        val showing = MutableStateFlow(photo)
        /** Foto zum Ergebnis; steht fest, sobald [result] da ist. */
        @Volatile var photo: File = photo
            internal set
        /** Zweites Lied auf der rechten Hälfte des Blatts: Foto und Ergebnis. */
        @Volatile var second: Pair<File, Recognition>? = null
            internal set
        val progress = MutableStateFlow<Progress?>(null)
        val overlay = MutableStateFlow<Overlay?>(null)
        lateinit var result: Deferred<Recognition> internal set
        /** Taktart am Ende dieser Seite – eine Folgeseite ohne eigene Taktart am Anfang setzt sie fort. */
        internal lateinit var time: Deferred<String?>
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pages = LinkedHashMap<File, Page>()

    /** Beginnt mit [photo] (oder liefert die schon laufende Erkennung); [before]: die Seite davor. */
    @Synchronized
    fun start(photo: File, before: File? = null): Page = pages.getOrPut(photo) {
        val previous = before?.let { pages[it] }
        Page(photo).also { p ->
            p.result = scope.async {
                // sonst schätzt homr die Taktart aus den Taktlängen – Bohemian Seite 4/5: 2/4 und 6/4 statt 4/4 und 2/4
                val time = previous?.time?.await()
                suspend fun once(): Recognition {
                    val halves = recognizer.split(photo)
                    return if (halves == null) read(p, photo, time) else readHalves(p, halves, time)
                }
                try { once() } catch (e: RecognitionException) {
                    // keine Notenzeilen: vielleicht liegt das Blatt quer im Bild; gedreht kann es auch zwei Hälften haben
                    if (!e.blank || !recognizer.turn(photo)) throw e
                    once()
                }
            }
            p.time = scope.async { runCatching { lastTime(p.result.await().musicXml) }.getOrNull() ?: previous?.time?.await() }
        }
    }

    private suspend fun read(p: Page, photo: File, time: String?): Recognition {
        p.overlay.value = null
        p.showing.value = photo
        return recognizer.recognize(photo, { p.progress.value = it }, { p.overlay.value = it }, time)
    }

    /**
     * Blatt mit zwei Hälften nebeneinander: Das Lied läuft links → rechts weiter und wird ein Stück. Trägt nur eine Hälfte Noten (die andere
     * den Text der Strophen), zählt sie allein, der Titel darf von der anderen kommen. Zwei Stücke nur, wenn beide Hälften einen eigenen Titel haben.
     */
    private suspend fun readHalves(p: Page, h: Recognizer.Halves, time: String?): Recognition = coroutineScope {
        if (!h.notesLeft || !h.notesRight) return@coroutineScope one(p, h, time)
        val open = ArrayList<Recognition>()
        try {
            val a = try { read(p, h.left, time).also { open += it } } catch (e: RecognitionException) { return@coroutineScope one(p, Recognizer.Halves(h.left, h.right, false, true), time) }
            val b = try { read(p, h.right, lastTime(a.musicXml) ?: time).also { open += it } } catch (e: RecognitionException) { p.photo = h.left; open.clear(); return@coroutineScope a }
            if (twoSongs(a, b)) {
                p.photo = h.left; p.second = h.right to b
                open.clear()
                return@coroutineScope a
            }
            val parts = listOf(h.left to a.whole(), h.right to b.whole())
            val (file, whole) = withContext(Dispatchers.IO) { merge(parts, h.left.absoluteFile.parentFile!!) }
            open.clear()
            p.photo = file
            whole
        } finally { open.forEach { it.later?.cancel() } }
    }

    private suspend fun one(p: Page, h: Recognizer.Halves, time: String?): Recognition = coroutineScope {
        val (notes, other) = if (h.notesRight) h.right to h.left else h.left to h.right
        val title = async { recognizer.title(other) }
        val r = read(p, notes, time)
        p.photo = notes
        // steht über den Noten selbst ein Titel, gilt der; sonst der von der Textseite (Titel links oben, Noten rechts)
        if (h.notesRight || r.title == null) r.titled(title.await()) else { title.cancel(); r }
    }

    /** Foto verworfen. */
    @Synchronized
    fun drop(photo: File) { pages.remove(photo)?.let { cancel(it) } }

    /** Alles abbrechen, was noch läuft. */
    @Synchronized
    fun dropAll() { pages.values.forEach { cancel(it) }; pages.clear() }

    /** Ergebnisse sind übernommen: vergessen, ohne einen laufenden Nachtrag ([Recognition.later]) abzubrechen. */
    @Synchronized
    fun clear() { pages.clear() }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun cancel(p: Page) {
        p.result.cancel(); p.time.cancel()
        p.second?.second?.later?.cancel()
        if (p.result.isCompleted && p.result.getCompletionExceptionOrNull() == null) p.result.getCompleted().later?.cancel()
    }

    companion object {
        /**
         * Rechts beginnt ein anderes Lied: eigener Titel, ähnlich groß und ähnlich weit über den Noten wie der linke. Im Zweifel ist es ein Lied –
         * „Refrain“ steht dichter an den Noten, und bei Ringbüchern ragt oben die Seite dahinter ins Bild („Stan“: „…NELS“ über der Spirale).
         */
        internal fun twoSongs(a: Recognition, b: Recognition): Boolean {
            val (x, y) = listOf(a, b).map { r -> r.title?.lowercase()?.filter(Char::isLetterOrDigit).orEmpty() }
            return x.length >= 3 && y.length >= 3 && x != y && WordKind.of(b.title.orEmpty()) == null &&
                a.titleSize >= 1.2f && b.titleSize in 0.7f * a.titleSize..1.6f * a.titleSize &&
                b.titleAbove >= 5f && kotlin.math.abs(a.titleAbove - b.titleAbove) <= 5f
        }

        internal fun lastTime(xml: String): String? =
            Regex("""<beats>([\d+]+)</beats>\s*<beat-type>(\d+)</beat-type>""").findAll(xml).lastOrNull()?.let { "${it.groupValues[1]}/${it.groupValues[2]}" }
    }
}
