package com.nicedevelopments.vomblatt.audio

import com.nicedevelopments.vomblatt.model.Performance
import com.nicedevelopments.vomblatt.model.TPQ

/**
 * Nächster Schlag ab [t] (inklusive), passend zur Taktart des jeweiligen Takts. Nach dem Stückende kommt keiner mehr: Käme
 * dort immer wieder der letzte, suchte das Metronom endlos weiter und der Audio-Thread nähme keinen Befehl mehr an (30.12.2026).
 */
internal fun nextBeatAfter(p: Performance, t: Double): Double {
    if (t >= p.totalTicks) return Double.POSITIVE_INFINITY
    val pm = p.playedAt(t.toInt()) ?: return Double.POSITIVE_INFINITY
    // In notierter Zeit rechnen, damit Schläge bei Fermaten mit warten
    val rel = pm.toNotated(kotlin.math.ceil(t - pm.tick).toInt())
    val every = pm.beatTicks.coerceAtLeast(1)
    // im Auftakt liegen die Schläge so, dass der nächste volle Takt mit einer Eins beginnt
    val shift = pm.lead % every
    val k = (rel + shift + every - 1) / every
    var notated = k * every - shift
    // In gedehnten Abschnitten können mehrere gespielte Ticks auf denselben notierten fallen
    while (notated < pm.notatedLength && pm.tick + pm.toPlayed(notated) < t) notated += every
    val beat = if (notated >= pm.notatedLength) (pm.tick + pm.length).toDouble() else (pm.tick + pm.toPlayed(notated)).toDouble()
    // nie zurück, auch nicht bei Rundung oder einem leeren Takt
    return maxOf(beat, t)
}

/**
 * Angezeigte Stelle im nächsten Bild: von [shown] um [step] Ticks weiter, sanft an die gehörte Stelle [heard] angeglichen.
 * [waiting]: Das Stück steht noch (Vorzählen, Ausgabeverzögerung beim Start) – dann rührt sich der Balken nicht (Gideon, 30.12.2026).
 */
internal fun shownNext(shown: Double, heard: Double, step: Double, waiting: Boolean): Double {
    val predicted = shown + step
    return when {
        // Sprung (Spulen, Schleife) – zurück auch bei ganz kurzen Schleifen erkennen
        heard - predicted > TPQ * 1.5 || heard < shown - TPQ / 2.0 -> heard
        waiting -> shown
        // nur ganz sanft nachführen und nie rückwärts – sonst wackelt der Balken; nie dem Gehörten vorauslaufen
        else -> maxOf(shown, minOf(predicted + (heard - predicted) * 0.02, heard + TPQ / 12.0))
    }
}
