package com.nicedevelopments.vomblatt.recognize

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

/**
 * Laufende Erkennungen je Foto. Die Kamera meldet jede Seite schon beim Auslösen an: Während man das Foto prüft oder die
 * nächste Seite fotografiert, wird bereits gelesen; ✓ übernimmt den laufenden Stand, „Nochmal“ verwirft ihn.
 */
class PageReader(private val recognizer: Recognizer) {
    class Page internal constructor(val photo: File) {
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
                recognizer.recognize(photo, { p.progress.value = it }, { p.overlay.value = it }, time)
            }
            p.time = scope.async { runCatching { lastTime(p.result.await().musicXml) }.getOrNull() ?: previous?.time?.await() }
        }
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
        if (p.result.isCompleted && !p.result.isCancelled) p.result.getCompleted().later?.cancel()
    }

    companion object {
        internal fun lastTime(xml: String): String? =
            Regex("""<beats>(\d+)</beats>\s*<beat-type>(\d+)</beat-type>""").findAll(xml).lastOrNull()?.let { "${it.groupValues[1]}/${it.groupValues[2]}" }
    }
}
