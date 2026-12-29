package com.nicedevelopments.vomblatt.model

/**
 * Generalbass: Ziffern unter einem Basston, von oben nach unten ([rows]: „6“, „#6“, „b“, „4+“, „6\“ = durchgestrichen).
 * Sie werden gezeigt und gespeichert; die Wiedergabe spielt nur, was als Note dasteht.
 */
data class FiguredBass(val measure: Int, val tick: Int, val rows: List<String>) {
    companion object {
        private val SIGN = mapOf("sharp" to "#", "flat" to "b", "natural" to "n", "double-sharp" to "x", "flat-flat" to "bb", "sharp-sharp" to "x", "plus" to "+", "cross" to "+",
            "slash" to "\\", "back-slash" to "\\", "backslash" to "\\", "vertical" to "|")

        fun row(prefix: String?, number: String?, suffix: String?): String =
            (SIGN[prefix?.trim()] ?: "") + (number?.trim() ?: "") + (SIGN[suffix?.trim()] ?: "")

        /** <figure> für eine Zeile. */
        fun xml(row: String): String {
            val m = Regex("^(bb|b|#|n|x|\\+)?(\\d*)(.*)$").find(row) ?: return ""
            val (pre, num, suf) = m.destructured
            fun name(s: String) = when (s) { "#" -> "sharp"; "b" -> "flat"; "n" -> "natural"; "x" -> "double-sharp"; "bb" -> "flat-flat"; "+" -> "plus"; "\\" -> "slash"; "|" -> "vertical"; else -> "" }
            return "<figure>" + (if (name(pre).isNotEmpty()) "<prefix>${name(pre)}</prefix>" else "") + (if (num.isNotEmpty()) "<figure-number>$num</figure-number>" else "") +
                (if (name(suf).isNotEmpty()) "<suffix>${name(suf)}</suffix>" else "") + "</figure>"
        }

        /** Bravura-Zeichen einer Zeile; „6\“, „5\“ … haben eigene durchgestrichene Formen. */
        fun glyphs(row: String): String {
            val out = StringBuilder()
            var i = 0
            while (i < row.length) {
                val c = row[i]
                val struck = row.getOrNull(i + 1) == '\\'
                when {
                    row.startsWith("bb", i) -> { out.append('\uEA63'); i++ }
                    c == 'b' -> out.append('\uEA64'); c == 'n' -> out.append('\uEA65'); c == '#' -> out.append('\uEA66'); c == 'x' -> out.append('\uEA67'); c == '+' -> out.append('\uEA6C')
                    struck && c in "24567" + "9" -> { out.append(when (c) { '2' -> '\uEA53'; '4' -> '\uEA56'; '5' -> '\uEA58'; '6' -> '\uEA5C'; '7' -> '\uEA5E'; else -> '\uEA62' }); i++ }
                    c in '0'..'9' -> out.append("\uEA50\uEA51\uEA52\uEA54\uEA55\uEA57\uEA5B\uEA5D\uEA60\uEA61"[c - '0'])
                }
                i++
            }
            return out.toString()
        }
    }
}
