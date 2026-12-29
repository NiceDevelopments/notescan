package com.nicedevelopments.vomblatt.model

import org.w3c.dom.Element

/** Zeichen an einer Note, wie sie in MusicXML unter <notations> stehen – Lesen und Schreiben an einer Stelle. */
internal object NoteSigns {
    /** [spans]: Art, Nummer, „start“/„stop“. */
    data class Read(
        val orn: Set<Orn> = emptySet(), val strokes: Int = 3, val above: Int? = null, val below: Int? = null,
        val finger: Int? = null, val finger2: Int? = null, val spans: List<Triple<SpanKind, String, String>> = emptyList(),
    ) {
        operator fun plus(o: Read) = Read(orn + o.orn, if (o.strokes != 3) o.strokes else strokes, above ?: o.above, below ?: o.below)
    }

    private val TECH = mapOf(
        "up-bow" to Orn.UP_BOW, "down-bow" to Orn.DOWN_BOW, "harmonic" to Orn.HARMONIC, "open-string" to Orn.OPEN, "open" to Orn.OPEN,
        "stopped" to Orn.STOPPED, "snap-pizzicato" to Orn.SNAP_PIZZ, "thumb-position" to Orn.THUMB, "double-tongue" to Orn.DOUBLE_TONGUE, "triple-tongue" to Orn.TRIPLE_TONGUE,
    )
    private val ART = mapOf("falloff" to Orn.FALL, "doit" to Orn.DOIT, "scoop" to Orn.SCOOP, "plop" to Orn.PLOP, "caesura" to Orn.CAESURA)
    private val ALTER = mapOf("sharp" to 1, "flat" to -1, "natural" to 0, "double-sharp" to 2, "sharp-sharp" to 2, "flat-flat" to -2)

    fun read(notations: Element?): Read {
        if (notations == null) return Read()
        val orn = mutableSetOf<Orn>()
        var strokes = 3
        var above: Int? = null
        var below: Int? = null
        val fingers = mutableListOf<Int>()
        val spans = mutableListOf<Triple<SpanKind, String, String>>()
        fun span(kind: SpanKind, e: Element) = spans.add(Triple(kind, e.getAttribute("number").ifEmpty { "1" }, e.getAttribute("type")))
        for (e in notations.kids()) when (e.tagName) {
            "fermata" -> when (e.textContent.trim()) {
                "angled", "double-angled", "half-curve", "curlew" -> orn.add(Orn.FERMATA_SHORT)
                "square", "double-square" -> orn.add(Orn.FERMATA_LONG)
            }
            "arpeggiate" -> if (e.getAttribute("direction") == "down") orn.add(Orn.ARPEGGIO_DOWN)
            "non-arpeggiate" -> orn.add(Orn.NON_ARPEGGIO)
            "glissando" -> span(SpanKind.GLISSANDO, e)
            "slide" -> span(SpanKind.SLIDE, e)
            "tied" -> if (e.getAttribute("type") == "let-ring") orn.add(Orn.LET_RING)
            "ornaments" -> for (x in e.kids()) when (x.tagName) {
                "tremolo" -> {
                    x.textContent.trim().toIntOrNull()?.takeIf { it in 1..5 }?.let { strokes = it }
                    orn.add(when (x.getAttribute("type")) { "start" -> Orn.TREMOLO_TO; "stop" -> Orn.TREMOLO_FROM; else -> Orn.TREMOLO })
                }
                "wavy-line" -> if (x.getAttribute("type") != "continue") span(SpanKind.TRILL, x)
                "accidental-mark" -> ALTER[x.textContent.trim()]?.let { a -> if (x.getAttribute("placement") == "below") below = a else above = a }
                "inverted-mordent" -> if (x.getAttribute("long") == "yes") orn.add(Orn.PRALL_LONG)
                "mordent" -> if (x.getAttribute("long") == "yes") orn.add(Orn.PRALL_LONG)
                "schleifer" -> orn.add(Orn.SCHLEIFER)
                "shake" -> { orn.add(Orn.PRALL); orn.add(Orn.PRALL_LONG) }
                "vertical-turn" -> orn.add(Orn.TURN)
                "delayed-turn" -> orn.add(Orn.TURN); "delayed-inverted-turn" -> orn.add(Orn.TURN_INV)
            }
            "articulations" -> for (x in e.kids()) ART[x.tagName]?.let(orn::add)
            "technical" -> for (x in e.kids()) when (x.tagName) {
                "fingering" -> Regex("\\d").findAll(x.textContent).mapNotNullTo(fingers) { it.value.toInt().takeIf { f -> f in 0..5 } }
                "pluck" -> {}
                "heel" -> orn.add(Orn.HEEL)
                "toe" -> orn.add(Orn.TOE)
                "other-technical" -> if ("pizz" in x.textContent) orn.add(Orn.LH_PIZZ)
                else -> TECH[x.tagName]?.let(orn::add)
            }
        }
        return Read(orn, strokes, above, below, fingers.firstOrNull(), fingers.getOrNull(1), spans)
    }

    fun head(text: String?, paren: String?): Head = when (text?.trim()) {
        "x", "cross" -> Head.CROSS; "circle-x", "circled" -> Head.CIRCLE_X; "diamond" -> Head.DIAMOND
        "triangle", "inverted triangle", "do", "fa", "fa up" -> Head.TRIANGLE; "slash" -> Head.SLASH; "square", "rectangle", "la" -> Head.SQUARE; "cluster" -> Head.CLUSTER
        else -> if (paren == "yes") Head.PAREN else Head.NORMAL
    }

    fun headXml(h: Head): String = when (h) {
        Head.NORMAL -> ""; Head.PAREN -> "<notehead parentheses=\"yes\">normal</notehead>"; Head.CROSS -> "<notehead>x</notehead>"; Head.CIRCLE_X -> "<notehead>circle-x</notehead>"
        else -> "<notehead>${h.name.lowercase()}</notehead>"
    }

    fun fermata(c: Chord) = when { Orn.FERMATA_SHORT in c.orn -> "<fermata>angled</fermata>"; Orn.FERMATA_LONG in c.orn -> "<fermata>square</fermata>"; else -> "<fermata/>" }

    fun lines(spans: List<Triple<SpanKind, Int, String>>) = spans.joinToString("") { (k, n, t) ->
        when (k) { SpanKind.GLISSANDO -> "<glissando type=\"$t\" number=\"$n\"/>"; SpanKind.SLIDE -> "<slide type=\"$t\" number=\"$n\"/>"; SpanKind.TRILL -> "" }
    }

    fun ornaments(c: Chord, spans: List<Triple<SpanKind, Int, String>>) = buildString {
        for ((k, n, t) in spans) if (k == SpanKind.TRILL) append("<wavy-line type=\"$t\" number=\"$n\"/>")
        val type = when { Orn.TREMOLO_TO in c.orn -> "start"; Orn.TREMOLO_FROM in c.orn -> "stop"; Orn.TREMOLO in c.orn -> "single"; else -> null }
        if (type != null) append("<tremolo type=\"$type\">${c.strokes}</tremolo>")
        if (Orn.SCHLEIFER in c.orn) append("<schleifer/>")
        fun mark(a: Int?, place: String) { if (a != null) append("<accidental-mark placement=\"$place\">${ALTER.entries.first { it.value == a }.key}</accidental-mark>") }
        mark(c.ornAbove, "above"); mark(c.ornBelow, "below")
    }

    fun articulations(c: Chord) = ART.entries.joinToString("") { (k, v) -> if (v in c.orn) "<$k/>" else "" }

    fun technical(c: Chord) = buildString {
        for ((k, v) in TECH) if (v in c.orn && k != "open-string") append(if (k == "harmonic") "<harmonic/>" else "<$k/>")
        if (Orn.LH_PIZZ in c.orn) append("<other-technical>left-hand pizzicato</other-technical>")
        if (Orn.HEEL in c.orn || Orn.HEEL_LEFT in c.orn) append("<heel/>")
        if (Orn.TOE in c.orn || Orn.TOE_LEFT in c.orn) append("<toe/>")
    }

    private fun Element.kids(): List<Element> = (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }
}
