package com.nicedevelopments.vomblatt.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.nicedevelopments.vomblatt.model.OcrText
import com.nicedevelopments.vomblatt.recognize.Recognition
import org.json.JSONArray
import org.json.JSONObject
import com.nicedevelopments.vomblatt.model.MusicXml
import com.nicedevelopments.vomblatt.model.Sheet
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import java.io.StringWriter
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

/**
 * Mehrere Seiten zu einem Stück: die Fotos untereinander zu einem langen Blatt (alle auf die Breite der ersten Seite
 * gebracht), alle Koordinaten (Notenpositionen, Notenzeilen, Pedal, Gabeln, Text, Notizen) entsprechend versetzt,
 * die Takte der Folgeseiten hinten angehängt. Danach verhält sich das Stück wie eine einzige, lange Seite.
 */
object PageMerge {
    private class Place(val s: Float, val dy: Float)

    /** [pages]: Foto (aufrecht, wie von der Erkennung neu geschrieben) und Erkennungsergebnis je Seite. */
    fun merge(pages: List<Pair<File, Recognition>>, dir: File): Pair<File, Recognition> {
        require(pages.isNotEmpty())
        if (pages.size == 1) return pages.first()
        // Maße und Lage jeder Seite im langen Blatt
        val dims = pages.map { (f, _) ->
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, o); o.outWidth to o.outHeight
        }
        // JPEG endet bei 65 535 Punkten Höhe: sehr lange Stücke (20 PDF-Seiten) etwas schmaler
        val tall = dims.sumOf { (pw, ph) -> ph.toDouble() / pw } * dims.first().first
        val w = (dims.first().first * minOf(1.0, 64_000 / tall)).toInt()
        val places = ArrayList<Place>()
        var y = 0f
        for ((pw, ph) in dims) { val s = w.toFloat() / pw; places.add(Place(s, y)); y += ph * s }
        val totalH = kotlin.math.ceil(y).toInt()

        // langes Foto. Bilder zusammensetzen und packen kostet am meisten Zeit: bei wenigen Seiten Foto, Notizen und aufgehelltes
        // Foto nebeneinander, sonst der Reihe nach (Speicher)
        val photo = File(dir, "pages_${System.currentTimeMillis()}.jpg")
        fun <T> work(block: () -> T) = java.util.concurrent.FutureTask(block).also { if (pages.size <= 6) kotlin.concurrent.thread { it.run() } else it.run() }
        val photoDone = work {
            val big = Bitmap.createBitmap(w, totalH, Bitmap.Config.RGB_565)
            val c = Canvas(big)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            pages.forEachIndexed { i, (f, _) ->
                val b = BitmapFactory.decodeFile(f.absolutePath) ?: return@forEachIndexed
                val p = places[i]
                c.drawBitmap(b, null, RectF(0f, p.dy, w.toFloat(), p.dy + b.height * p.s), paint)
                b.recycle()
            }
            photo.outputStream().use { big.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            big.recycle()
        }

        // Notizen und aufgehelltes Foto: im Maßstab der ersten Seite untereinander
        val ns = (pages.firstOrNull { it.second.notesPng?.exists() == true } ?: pages.first()).second.notesScale
            // lange PDFs: Die Ebene liegt beim Anzeigen als Ganzes im Speicher
            .let { s -> minOf(s, kotlin.math.sqrt(24e6f / (w * totalH.toFloat()))) }
        val notesDone = work {
            if (pages.none { it.second.notesPng?.exists() == true }) null else runCatching {
                val nf = File(dir, photo.name + ".notes.png")
                val nw = (w * ns).toInt(); val nh = (totalH * ns).toInt(); val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                fun sheet(config: Bitmap.Config, of: (File) -> File, write: (Bitmap) -> Unit) {
                    val out = Bitmap.createBitmap(nw, nh, config)
                    if (config == Bitmap.Config.RGB_565) out.eraseColor(android.graphics.Color.WHITE)
                    val c = Canvas(out)
                    pages.forEachIndexed { i, (_, r) ->
                        val p = places[i]
                        r.notesPng?.let { BitmapFactory.decodeFile(of(it).absolutePath) }?.let { b ->
                            c.drawBitmap(b, null, RectF(0f, p.dy * ns, nw.toFloat(), p.dy * ns + b.height * (ns * p.s / r.notesScale)), paint); b.recycle()
                        }
                    }
                    write(out); out.recycle()
                }
                fun clean(f: File) = File(f.absolutePath.removeSuffix(".png") + ".clean.jpg")
                val light = work { if (pages.all { it.second.notesPng?.let(::clean)?.exists() == true }) sheet(Bitmap.Config.RGB_565, ::clean) { b -> clean(nf).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) } } }
                sheet(Bitmap.Config.ARGB_8888, { it }) { b -> nf.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
                light.get()
                nf
            }.onFailure { android.util.Log.w("VomBlatt", "Seiten: Notizen", it) }.getOrNull()
        }

        // Notenzeilen, Pedal, Gabeln: je Seite versetzen, Systemnummern fortzählen
        var sysOffset = 0
        val staffs = JSONArray(); val notes = JSONArray(); val pedals = JSONArray(); val pins = JSONArray()
        pages.forEachIndexed { i, (_, r) ->
            val p = places[i]
            val ov = r.overlayJson?.let { runCatching { JSONObject(it) }.getOrNull() }
            var count = 0
            if (ov != null) {
                val st = ov.getJSONArray("staffs")
                count = st.length()
                for (k in 0 until st.length()) {
                    val s = st.getJSONObject(k)
                    val lines = s.getJSONArray("lines")
                    val nl = JSONArray()
                    for (li in 0 until lines.length()) nl.put(pointsXY(lines.getJSONArray(li), p))
                    val b = s.getJSONArray("box")
                    val o = JSONObject().put("lines", nl).put("box", JSONArray().apply {
                        put(b.getDouble(0) * p.s); put(b.getDouble(1) * p.s + p.dy); put(b.getDouble(2) * p.s); put(b.getDouble(3) * p.s + p.dy)
                    })
                    s.optJSONArray("bars")?.let { bars -> o.put("bars", JSONArray().apply { for (q in 0 until bars.length()) put(bars.getDouble(q) * p.s) }) }
                    staffs.put(o)
                }
                val n = ov.getJSONArray("notes")
                val moved = pointsXY(n, p)
                for (q in 0 until moved.length()) notes.put(moved.get(q))
            }
            r.pedalsJson?.let { runCatching { JSONArray(it) }.getOrNull() }?.let { a ->
                for (q in 0 until a.length()) {
                    val e = a.getJSONObject(q)
                    pedals.put(JSONObject(e.toString()).put("x", e.getDouble("x") * p.s).put("y", e.getDouble("y") * p.s + p.dy)
                        .put("system", e.optInt("system", -1).let { if (it >= 0) it + sysOffset else it }))
                }
            }
            r.hairpinsJson?.let { runCatching { JSONArray(it) }.getOrNull() }?.let { a ->
                for (q in 0 until a.length()) {
                    val e = a.getJSONObject(q)
                    pins.put(JSONObject(e.toString()).put("x0", e.getDouble("x0") * p.s).put("x1", e.getDouble("x1") * p.s)
                        .put("y", e.getDouble("y") * p.s + p.dy).put("system", e.optInt("system", -1).let { if (it >= 0) it + sysOffset else it }))
                }
            }
            sysOffset += count
        }
        val overlay = JSONObject().put("staffs", staffs).put("notes", notes).toString()

        // Text
        val text = pages.flatMapIndexed { i, (_, r) -> r.text.map { moveText(it, places[i]) } }

        // MusicXML: Takte der Folgeseiten anhängen, Fotopositionen (imgpos) versetzen
        val xml = mergeXml(pages.mapIndexed { i, (_, r) -> r.musicXml to places[i] })

        val notesFile = notesDone.get()
        photoDone.get()

        val first = pages.first().second
        val merged = Recognition(
            xml, first.title, first.tempo, overlay, pedals.toString(), pins.toString(), text, notesFile, ns,
        )
        android.util.Log.d("VomBlatt", "Seiten zusammengeführt: ${pages.size} Seiten, Foto ${w}×$totalH, $sysOffset Notenzeilen")
        return photo to merged
    }

    private fun pointsXY(a: JSONArray, p: Place): JSONArray {
        val out = JSONArray()
        var k = 0
        while (k + 1 < a.length()) { out.put(a.getDouble(k) * p.s); out.put(a.getDouble(k + 1) * p.s + p.dy); k += 2 }
        return out
    }

    private fun moveText(t: OcrText, p: Place): OcrText =
        t.copy(l = t.l * p.s, t = t.t * p.s + p.dy, r = t.r * p.s, b = t.b * p.s + p.dy, words = t.words.map { moveText(it, p) })

    private val IMGPOS = Regex("""imgpos:\s*(-?[\d.]+)\s*,\s*(-?[\d.]+)""")

    private fun mergeXml(parts: List<Pair<String, Place>>): String {
        val f = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = false; isValidating = false }
        val b = f.newDocumentBuilder()
        b.setEntityResolver { _, _ -> org.xml.sax.InputSource(java.io.StringReader("")) }
        val docs = parts.map { (x, _) -> b.parse(org.xml.sax.InputSource(java.io.StringReader(x))) }
        val main = docs.first()
        fun partsOf(d: org.w3c.dom.Document) = d.getElementsByTagName("part").let { l -> (0 until l.length).map { l.item(it) as Element } }
        fun measuresOf(p: Element) = (0 until p.childNodes.length).map { p.childNodes.item(it) }.filterIsInstance<Element>().filter { it.tagName == "measure" }
        val mainParts = partsOf(main).toMutableList()
        /** Leerer Takt: hält die Stimmen im Gleichschritt, wenn eine auf einer Seite fehlt. */
        fun blank(page: Int, number: Int) = main.createElement("measure").apply { setAttribute("number", number.toString()); setAttribute(MusicXml.PAGE, page.toString()) }
        var count = 0 // bisherige Takte
        docs.forEachIndexed { i, d ->
            val p = parts[i].second
            val here = partsOf(d)
            if (here.isEmpty()) return@forEachIndexed
            val n = here.maxOf { measuresOf(it).size }
            here.forEachIndexed { k, part ->
                if (i > 0 || p.s != 1f || p.dy != 0f) moveComments(part, p)
                if (i > 0 && k >= mainParts.size) {
                    // Stimme, die es auf den Seiten davor nicht gab
                    val np = main.createElement("part").apply { setAttribute("id", "P${k + 1}") }
                    main.documentElement.appendChild(np)
                    for (q in 1..count) np.appendChild(blank(0, q))
                    mainParts.add(np)
                }
                measuresOf(part).forEachIndexed { q, m ->
                    val e = if (i == 0) m else main.importNode(m, true) as Element
                    e.setAttribute("number", (count + q + 1).toString())
                    e.setAttribute(MusicXml.PAGE, i.toString())
                    e.getAttribute(Sheet.ATTRIBUTE).takeIf { it.isNotEmpty() && (p.s != 1f || p.dy != 0f) }?.let { e.setAttribute(Sheet.ATTRIBUTE, Sheet.move(it, p.s, p.dy)) }
                    if (i > 0) mainParts[k].appendChild(e)
                }
            }
            count += n
            for (mp in mainParts) for (q in measuresOf(mp).size until count) mp.appendChild(blank(i, q + 1))
        }
        val tf = TransformerFactory.newInstance().newTransformer().apply { setOutputProperty(OutputKeys.INDENT, "no") }
        val sw = StringWriter()
        tf.transform(DOMSource(main), StreamResult(sw))
        return sw.toString()
    }

    private fun moveComments(n: Node, p: Place) {
        val kids = n.childNodes
        for (k in 0 until kids.length) {
            val c = kids.item(k)
            if (c.nodeType == Node.COMMENT_NODE) {
                val v = c.nodeValue
                val m = IMGPOS.find(v)
                if (m != null) {
                    val x = m.groupValues[1].toFloat() * p.s; val y = m.groupValues[2].toFloat() * p.s + p.dy
                    c.nodeValue = v.replaceRange(m.range, "imgpos: %.1f, %.1f".format(java.util.Locale.ROOT, x, y))
                }
            } else if (c.hasChildNodes()) moveComments(c, p)
        }
    }
}
