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
