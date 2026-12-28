package com.nicedevelopments.vomblatt.model

/**
 * Akkordbezeichnungen, wie Verlage sie drucken, in der Schreibweise der App: „C(SUS4)“ → „Csus4“, „A-7“ und „Ami7“ → „Am7“, „CΔ“, „CM7“ und
 * „Cj7“ → „Cmaj7“, „C7(♭9)“ → „C7b9“, „C6/9“ → „C69“, „Am(maj7)“ → „Ammaj7“. Groß- und Kleinschreibung verwechselt die Texterkennung bei
 * hochgestellten Zusätzen ständig; auch Zeichen, die sie nicht kennt, liest sie immer gleich falsch (♭9 als „69“, ♯9 als „*9“/„89“, Δ7 als „A7“).
 */
object ChordText {
    /** „N.C.“ (no chord): Hier schweigt die Begleitung bis zum nächsten Akkord. */
    const val NO_CHORD = "N.C."
    private val NONE = Regex("^\\(?N[.,]?C[.,]?\\)?$")
    private val CHORD = Regex("""^([A-H])([b#])?(mmaj|m|maj|min|dim|aug|sus|add|\+|°|ø)?(\d{1,2})?((sus|add|b|#)\d{1,2})*(/[A-H][b#]?)?$""")
    private val NUMBER = "(?:69|11|13|[24-79])"
    private val PARTS = listOf<Pair<Regex, (MatchResult) -> String>>(
        Regex("^[6oO]/[9ag4]") to { _ -> "69" },
        Regex("^[AW](?=[7?])") to { _ -> "maj" },
        Regex("^[?Tz]") to { _ -> "7" },
        Regex("^(?:[Mm][Aa][Jj]|M[Aa]|ma|[jJ](?=7|9)|M(?=7|9|11|13))") to { _ -> "maj" },
        Regex("^(?:[Mm][Ii][Nn]?|m)") to { _ -> "m" },
        Regex("^(?:[Dd][Ii][Mm]|[oO](?=7))") to { _ -> "dim" },
        Regex("^[Aa][Uu][Gg]") to { _ -> "aug" },
        Regex("^[sS5][uUlLiI][sSeE5]([24A])?") to { m -> "sus" + (if (m.groupValues[1] == "2") "2" else "4") },
        Regex("^[aA][dD][dD][agq?]") to { _ -> "add9" },
        Regex("^[aA][dD][dD]($NUMBER)") to { m -> "add" + m.groupValues[1] },
        Regex("^[b-](5|9|13|6)(?!\\d)") to { m -> "b" + m.groupValues[1] },
        Regex("^[#+](5|9|11)(?!\\d)") to { m -> "#" + m.groupValues[1] },
        Regex("^[+°ø]") to { m -> m.value },
        Regex("^$NUMBER") to { m -> m.value },
    )

    private fun plain(raw: String) = raw.trim().replace('♭', 'b').replace('♯', '#').replace("þ", "b").replace(" ", "")
        .replace(Regex("[Δ△∆]7?"), "maj7").replace('º', '°').replace('Ø', 'ø').replace('−', '-').replace('–', '-')

    /** Schreibweise der App oder null, wenn [raw] kein Akkordsymbol ist. */
    fun of(raw: String): String? {
        val t = plain(raw)
        if (t.isEmpty() || t.length > 16) return null
        if (NONE.matches(t)) return NO_CHORD
        if (t.length <= 9 && CHORD.matches(t)) return t
        return read(t)?.takeIf { it.second.isEmpty() }?.first
    }

    /** Anfang von [raw], der sich als Akkord lesen lässt, wenn der Zusatz dahinter unlesbar ist („C7alt“ → „C7“). Wörter („Demo“) ergeben null. */
    fun start(raw: String): String? {
        val (chord, rest) = read(plain(raw)) ?: return null
        return chord.takeIf { rest.isNotEmpty() && (chord.length > 1 || rest.any { !it.isLetter() }) && !(chord.length == 1 && rest[0].isLowerCase()) }
    }

    /** Akkord und was davon übrig blieb. */
    private fun read(t: String): Pair<String, String>? {
        val head = Regex("^[A-H][b#]?").find(t)?.value ?: return null
        val slash = Regex("/([A-H][b#]?)\\)?$").find(t)
        var rest = (if (slash != null) t.substring(head.length.coerceAtMost(slash.range.first), slash.range.first) else t.drop(head.length)).filter { it !in "()[]{}|,." }
        val out = StringBuilder(head)
        fun full(s: String) = s + (slash?.let { "/" + it.groupValues[1] } ?: "")
        var first = true
        while (rest.isNotEmpty()) {
            var hit: Pair<String, Int>? = null
            // „A-7“ = Am7; ein „-5“ weiter hinten ist ♭5
            if (first && rest.length > 1 && rest[0] == '-' && rest[1].isDigit()) hit = "m" to 1
            // „C+9“ ist übermäßig mit 9, „C7+9“ hat eine ♯9
            else if (first && rest[0] == '+') hit = "+" to 1
            // hinter der 7 ist „69“ eine ♭9, „65“ eine ♭5, „*9“ und „89“ eine ♯9
            else if (out.endsWith("7") && Regex("^(6[95]|b4)$").matches(rest)) hit = (if (rest == "65") "b5" else "b9") to 2
            else if (out.endsWith("7") && Regex("^[*84x][95]$").matches(rest)) hit = "#${rest[1]}" to 2
            else for ((r, to) in PARTS) { val m = r.find(rest) ?: continue; hit = to(m) to m.value.length; break }
            val (add, n) = hit ?: break
            if (!CHORD.matches(out.toString() + add) && !(add == "maj" && CHORD.matches("$out${add}7"))) break
            out.append(add); rest = rest.drop(n); first = false
        }
        return full(out.toString()).takeIf { CHORD.matches(it) }?.let { it to rest }
    }
}
