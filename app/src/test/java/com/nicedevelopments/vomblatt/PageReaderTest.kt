package com.nicedevelopments.vomblatt

import com.nicedevelopments.vomblatt.recognize.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Erkennung schon beim Auslösen: übernehmen, verwerfen, Taktart an die nächste Seite weitergeben. */
class PageReaderTest {
    private class Fake : Recognizer {
        override val available = true
        val started = ConcurrentHashMap<String, Int>()
        val times = ConcurrentHashMap<String, String>()
        val cancelled = ConcurrentHashMap.newKeySet<String>()
        val gates = ConcurrentHashMap<String, CompletableDeferred<Recognition>>()
        fun gate(f: String) = gates.getOrPut(f) { CompletableDeferred() }
        val halves = ConcurrentHashMap<String, Recognizer.Halves>()
        override suspend fun split(photo: File) = halves[photo.name]
        val turned = ConcurrentHashMap.newKeySet<String>(); var sideways = false
        override suspend fun turn(photo: File) = sideways.also { if (it) { turned.add(photo.name); gates.remove(photo.name) } }
        override suspend fun title(photo: File) = TitleReader.Head("Titel von ${photo.name}", null, 2f, 5f)
        override suspend fun recognize(photo: File, onProgress: (Progress) -> Unit, onOverlay: (Overlay) -> Unit, inheritedTime: String?): Recognition {
            started.merge(photo.name, 1, Int::plus)
            times[photo.name] = inheritedTime ?: "-"
            onProgress(Progress(Progress.Phase.READ, 1, 2))
            try { return gate(photo.name).await() } catch (e: CancellationException) { cancelled.add(photo.name); throw e }
        }
    }
    private fun page(beats: Int?) = Recognition(if (beats == null) "<x/>" else "<beats>$beats</beats><beat-type>4</beat-type>", null, null, null)
    private fun until(f: () -> Boolean) = runBlocking { withTimeout(5000) { while (!f()) delay(5) } }
    private val a = File("a"); private val b = File("b"); private val c = File("c")

    @Test fun laufende_erkennung_wird_uebernommen() = runBlocking {
        val rec = Fake(); val r = PageReader(rec)
        val first = r.start(a)
        until { rec.started["a"] == 1 }
        assertSame(first, r.start(a))
        until { first.progress.value?.done == 1 }
        rec.gate("a").complete(page(3))
        assertEquals("3/4", PageReader.lastTime(first.result.await().musicXml))
        assertEquals(1, rec.started["a"])
    }

    @Test fun taktart_geht_an_die_naechste_seite_auch_ueber_leere_seiten() = runBlocking {
        val rec = Fake(); val r = PageReader(rec)
        r.start(a); r.start(b, a); val last = r.start(c, b)
        rec.gate("a").complete(page(5))
        rec.gate("b").completeExceptionally(RecognitionException("keine Noten"))
        rec.gate("c").complete(page(null))
        last.result.await()
        assertEquals(listOf("-", "5/4", "5/4"), listOf("a", "b", "c").map { rec.times[it] })
    }

    /** Keine Notenzeilen gefunden: Liegt das Blatt quer, wird gedreht und genau einmal neu gelesen. */
    @Test fun quer_liegendes_blatt_wird_gedreht_und_neu_gelesen() = runBlocking {
        val rec = Fake().apply { sideways = true }
        val p = PageReader(rec).start(a)
        rec.gate("a").completeExceptionally(RecognitionException("keine Zeilen", blank = true))
        until { rec.started["a"] == 2 }
        rec.gate("a").complete(page(3))
        assertEquals("3/4", PageReader.lastTime(p.result.await().musicXml))
        assertEquals(setOf("a"), rec.turned.toSet())
        val upright = Fake(); val q = PageReader(upright).start(b)
        upright.gate("b").completeExceptionally(RecognitionException("keine Zeilen", blank = true))
        assertTrue(runCatching { q.result.await() }.exceptionOrNull() is RecognitionException)
        assertEquals(1, upright.started["b"])
    }

    private val l = File("l"); private val q = File("r")
    private fun song(title: String?, above: Float, xml: String = "<x/>") = Recognition(xml, title, null, null, titleSize = 2f, titleAbove = above)

    /** Querformat-Blatt, Lied läuft über beide Hälften: ein Stück, Taktart geht mit nach rechts. */
    @Test fun zwei_haelften_werden_ein_stueck() = runBlocking {
        val rec = Fake(); rec.halves["a"] = Recognizer.Halves(l, q, true, true)
        val r = PageReader(rec) { p, _ -> File("zusammen") to Recognition(p.joinToString("+") { it.first.name }, p[0].second.title, null, null) }
        rec.gate("l").complete(song("Spanish Train", 5f, "<beats>3</beats><beat-type>4</beat-type>")); rec.gate("r").complete(song("Am C7", 1f))
        val p = r.start(a)
        assertEquals("l+r", p.result.await().musicXml)
        assertEquals("zusammen", p.photo.name)
        assertEquals("3/4", rec.times["r"])
        assertNull(p.second)
    }

    @Test fun textseite_links_gibt_nur_den_titel() = runBlocking {
        val rec = Fake(); rec.halves["a"] = Recognizer.Halves(l, q, false, true)
        rec.gate("r").complete(song("Slower", 1f))
        val p = PageReader(rec).start(a)
        assertEquals("Titel von l", p.result.await().title)
        assertEquals("r", p.photo.name)
        assertNull(rec.started["l"])
    }

    @Test fun zwei_eigene_titel_sind_zwei_stuecke() = runBlocking {
        val rec = Fake(); rec.halves["a"] = Recognizer.Halves(l, q, true, true)
        rec.gate("l").complete(song("Silent Night", 6f)); rec.gate("r").complete(song("Stille Nacht", 6f))
        val p = PageReader(rec).start(a)
        assertEquals("Silent Night", p.result.await().title)
        assertEquals("Stille Nacht", p.second?.second?.title)
        // derselbe Titel als Kopfzeile auf beiden Hälften ist ein Lied
        assertFalse(PageReader.twoSongs(song("Silent Night", 6f), song("SILENT NIGHT", 6f)))
        // Schrift einer anderen Seite, die weiter oben ins Bild ragt
        assertFalse(PageReader.twoSongs(song("Stan", 6f), Recognition("<x/>", "NELS", null, null, titleSize = 2f, titleAbove = 20f)))
        assertFalse(PageReader.twoSongs(song("Stan", 6f), song("Refrain", 6f)))
    }

    @Test fun nochmal_bricht_nur_dieses_foto_ab() = runBlocking {
        val rec = Fake(); val r = PageReader(rec)
        val first = r.start(a); val second = r.start(b, a)
        rec.gate("a").complete(page(4))
        until { rec.started["b"] == 1 }
        r.drop(b)
        until { "b" in rec.cancelled }
        assertTrue(second.result.isCancelled)
        assertFalse(first.result.isCancelled)
        // neues Foto, gleiche Seite davor
        r.start(c, a)
        until { rec.times["c"] == "4/4" }
    }

    @Test fun verworfener_nachtrag_wird_abgebrochen_uebernommener_nicht() = runBlocking {
        val rec = Fake(); val r = PageReader(rec)
        val x = CompletableDeferred<Recognition.Later?>(); val y = CompletableDeferred<Recognition.Later?>()
        fun with(l: Deferred<Recognition.Later?>) = Recognition("<x/>", null, null, null, later = l)
        rec.gate("a").complete(with(x)); rec.gate("b").complete(with(y))
        r.start(a).result.await(); r.clear()
        r.start(b).result.await(); r.dropAll()
        assertFalse(x.isCancelled)
        assertTrue(y.isCancelled)
    }
}
