package com.nicedevelopments.vomblatt.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.util.Log
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.nicedevelopments.vomblatt.R
import com.nicedevelopments.vomblatt.engrave.Engraver
import com.nicedevelopments.vomblatt.engrave.Op
import com.nicedevelopments.vomblatt.engrave.TextStyle
import com.nicedevelopments.vomblatt.model.ChordSheet
import com.nicedevelopments.vomblatt.model.Divisi
import com.nicedevelopments.vomblatt.model.MidiFile
import com.nicedevelopments.vomblatt.model.MusicXmlWriter
import com.nicedevelopments.vomblatt.model.Performance
import com.nicedevelopments.vomblatt.model.Score
import com.nicedevelopments.vomblatt.ui.theme.LocalInk
import com.nicedevelopments.vomblatt.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/** Ausgabeformate: Endung und Dateityp beim Teilen. */
private enum class Format(val ext: String, val mime: String, val label: String) {
    PDF("pdf", "application/pdf", "PDF"),
    XML("musicxml", "application/vnd.recordare.musicxml+xml", "MusicXML"),
    MIDI("mid", "audio/midi", "MIDI"),
    // Akkordblatt (Liedtext mit Akkorden darüber)
    CHORD_PDF("pdf", "application/pdf", "PDF"),
    CHORD_TEXT("txt", "text/plain", "Text"),
    CHORD_PRO("cho", "text/plain", "ChordPro"),
}

private val NOTES = listOf(Format.PDF, Format.XML, Format.MIDI)
private val CHORDS = listOf(Format.CHORD_PDF, Format.CHORD_TEXT, Format.CHORD_PRO)

/**
 * Exportieren (Pro): Notenbild als PDF, MusicXML für Notenprogramme, MIDI, dazu das Akkordblatt – auf dem Handy speichern
 * oder an eine App geben.
 */
@Composable
fun ExportDialog(score: Score, perf: Performance, tempo: Int, onClose: () -> Unit) {
    val ink = LocalInk.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sel by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var kind by remember { mutableIntStateOf(0) }
    val chords = sel == NOTES.size
    val format = if (chords) CHORDS[kind] else NOTES[sel]
    // Akkorde: die gedruckten, wenn das Blatt welche hat, sonst (oder auf Wunsch) aus den Noten bestimmt
    val printed = score.chordSymbols.isNotEmpty()
    var found by remember { mutableStateOf(!printed) }
    // Liedtext mit den Akkorden über der Silbe – oder nur die Takte mit ihren Akkorden
    var lyrics by remember { mutableStateOf(true) }
    val sheet by produceState<ChordSheet?>(null, score, tempo, found, lyrics, format == Format.CHORD_PRO) {
        value = withContext(Dispatchers.Default) {
            val s = score.copy(tempo = tempo).let { if (found) it.copy(chordSymbols = it.foundChords) else it }
            // ChordPro lesen andere Programme: dort bleibt die Schreibweise, wie sie ist
            ChordSheet.of(if (format == Format.CHORD_PRO) s else MusicNames.chords(s), found = false, lyrics)
        }
    }
    val possible = !chords || sheet != null
    val first = score.measures.firstOrNull()
    val subtitle = listOfNotNull(if (score.keyName.isEmpty()) null else keyLabel(first?.fifths ?: 0, score.minor), first?.let { "${it.timeTop}/${it.beatType}" }, "♩ = $tempo").joinToString(" · ")
    val name = MidiFile.fileName(score.title).removeSuffix(".mid") + (if (format == Format.CHORD_PDF) " - " + stringResource(R.string.chords) else "") + "." + format.ext
    // Zwei Stimmen auf einer Notenzeile: auf Wunsch jede auf ihrer eigenen
    val singers = remember(score) { Divisi.singers(score) }
    val divisible = singers.any { it.bit != 0 }
    var apart by remember { mutableStateOf(false) }
    val names = singers.mapIndexed { i, g -> singerName(g, i) }
    fun bytes(): ByteArray {
        val s = if (apart && divisible && !chords) Divisi.separated(score) { _, i -> names[i] } else score
        return when (format) {
        Format.PDF -> scorePdf(context, s)
        Format.XML -> MusicXmlWriter.write(s, tempo, everyoneSings = s !== score).toByteArray()
        Format.MIDI -> MidiFile.write(s, if (s === score) perf else Performance.build(s), tempo)
        Format.CHORD_PDF -> chordPdf(context, sheet!!, subtitle)
        Format.CHORD_TEXT -> sheet!!.text(subtitle).toByteArray()
        Format.CHORD_PRO -> sheet!!.chordPro().toByteArray()
        }
    }
    fun run(ok: Int?, use: suspend (ByteArray) -> Unit) {
        busy = true
        scope.launch {
            val r = runCatching { use(withContext(Dispatchers.Default) { bytes() }) }
            r.exceptionOrNull()?.let { Log.e("VomBlatt", "Export", it) }
            (if (r.isSuccess) ok else R.string.export_failed)?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
            busy = false
            if (r.isSuccess) onClose()
        }
    }
    // Beim Speichern genau den Typ nennen, den dieses Gerät für die Endung führt – sonst hängt Android eine fremde Endung an
    // (Android 15 machte aus „audio/midi“ die Datei „….mid.rtx“); unbekannte Endungen als neutrale Datei
    val saveMime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(format.ext) ?: if (format.ext == "pdf") format.mime else "application/octet-stream"
    // Speicherort wählt der Nutzer im Systemdialog – dafür braucht die App keine Berechtigung
    val save = rememberLauncherForActivityResult(remember(saveMime) { ActivityResultContracts.CreateDocument(saveMime) }) { uri ->
        if (uri != null) run(R.string.export_saved) { b -> withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(b) } } }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text(stringResource(R.string.export), style = Type.item) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Segmented(NOTES.map { it.label } + stringResource(R.string.chords), sel, { if (!busy) sel = it }, tight = true)
                Spacer(Modifier.height(14.dp))
                Text(
                    stringResource(when (format) { Format.PDF -> R.string.export_pdf_desc; Format.XML -> R.string.export_musicxml_desc; Format.MIDI -> R.string.export_midi_desc
                        else -> if (found) R.string.export_chords_found_desc else R.string.export_chords_desc }),
                    style = Type.body, color = ink.ink2,
                )
                if (divisible && !chords) SettingsSwitch(stringResource(R.string.voices_apart), apart) { if (!busy) apart = it }
                val shown = sheet
                if (chords && shown != null) {
                    Spacer(Modifier.height(14.dp))
                    if (printed) {
                        Segmented(listOf(stringResource(R.string.chords_printed), stringResource(R.string.chords_found)), if (found) 1 else 0, { if (!busy) found = it == 1 })
                        Spacer(Modifier.height(10.dp))
                    }
                    Segmented(CHORDS.map { it.label }, kind, { if (!busy) kind = it })
                    if (score.lyrics.isNotEmpty()) SettingsSwitch(stringResource(R.string.with_lyrics), lyrics) { if (!busy) lyrics = it }
                    Spacer(Modifier.height(10.dp))
                    // Vorschau: Text und Akkorde sind vom Foto gelesen – der Nutzer sieht vor dem Weitergeben, was dasteht
                    Text(
                        if (format == Format.CHORD_PRO) shown.chordPro() else shown.text(subtitle),
                        style = Type.label.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                        color = ink.ink, softWrap = false,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()),
                    )
                }
            }
        },
        confirmButton = {
            TextButton({ run(null) { b -> share(context, name, b, format.mime) } }, enabled = !busy && possible) { Text(stringResource(R.string.share)) }
        },
        dismissButton = {
            TextButton({ runCatching { save.launch(name) }.onFailure { Toast.makeText(context, R.string.export_failed, Toast.LENGTH_SHORT).show() } }, enabled = !busy && possible) { Text(stringResource(R.string.save)) }
        },
    )
}

private fun share(context: Context, name: String, bytes: ByteArray, mime: String) {
    val dir = File(context.cacheDir, "export").apply { deleteRecursively(); mkdirs() }
    shareFile(context, File(dir, name).apply { writeBytes(bytes) }, mime)
}

/** Gibt [file] (aus cache/export) an eine andere App, auf Wunsch mit [message] als Text dazu. */
internal fun shareFile(context: Context, file: File, mime: String, message: String? = null) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    if (message != null) send.putExtra(Intent.EXTRA_TEXT, message)
    send.clipData = ClipData.newRawUri(file.name, uri)
    context.startActivity(Intent.createChooser(send, file.name))
}

/** Notenbild als PDF im Format A4, als Vektoren gesetzt: Titel, Systeme, Seitenzahlen. */
fun scorePdf(context: Context, piece: Score): ByteArray {
    val score = MusicNames.chords(piece)
    val w = 595; val h = 842
    val side = 40f; val head = 40f; val foot = 46f
    val music = Typeface.createFromAsset(context.assets, "fonts/Bravura.otf")
    val ui = ResourcesCompat.getFont(context, R.font.instrument_sans)
    val bold = ui?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
    val sheet = com.nicedevelopments.vomblatt.engrave.SheetEngraver.fits(score)
    val sp = if (sheet) com.nicedevelopments.vomblatt.engrave.SheetEngraver.size(score, w - 2 * side - 8f, 5.2f) else 5.2f
    // Maße in hoher Auflösung bestimmen – kleine Schriftgrößen messen ungenau
    val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = music; textSize = 400f }
    val text = Paint(Paint.ANTI_ALIAS_FLAG)
    val measure = { t: String, size: Float, style: TextStyle ->
        text.typeface = if (style == TextStyle.BOLD || style == TextStyle.BOLD_EXPR) bold else ui
        text.textSize = 100f
        text.measureText(t) * size / 100f
    }
    val inner = w - 2 * side
    val layout = if (sheet) com.nicedevelopments.vomblatt.engrave.SheetEngraver(sp, { glyph.measureText(it) * sp * 4 / 400f }, measure).layout(score, inner, marginX = sp * 1.4f, topPad = 0f)
        else Engraver(sp, { glyph.measureText(it) * sp * 4 / 400f }, measure, { glyphBounds(glyph, it, sp * 4 / 400f) }, NoteNames.of(context)).layout(score, inner, marginX = sp * 1.4f, topPad = 0f)
    val painter = OpPainter(music, ui)
    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bold; textSize = 20f; color = Color.BLACK; textAlign = Paint.Align.CENTER }
    while (titlePaint.measureText(score.title) > inner && titlePaint.textSize > 9f) titlePaint.textSize -= 1f
    val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = ui; textSize = 8.5f; color = Color.rgb(0x5D, 0x63, 0x70); textAlign = Paint.Align.CENTER }
    val pdf = PdfDocument()
    try {
        // Systeme auf Seiten verteilen
        val pages = ArrayList<IntRange>()
        var first = 0
        var room = h - head - foot - 36f
        for (i in layout.systems.indices) {
            if (i > first && layout.systems[i].bottom - layout.systems[first].top > room) { pages.add(first until i); first = i; room = h - head - foot }
        }
        if (layout.systems.isNotEmpty()) pages.add(first..layout.systems.lastIndex)
        fun yOf(op: Op): Float = when (op) {
            is Op.Glyph -> op.y; is Op.Label -> op.y; is Op.Shape -> op.y
            is Op.Line -> (op.y1 + op.y2) / 2; is Op.Curve -> (op.y1 + op.y2) / 2; is Op.Poly -> op.pts[1]
        }
        pages.forEachIndexed { p, range ->
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(w, h, p + 1).create())
            val c = page.canvas
            var y = head
            if (p == 0) { c.drawText(score.title, w / 2f, head + 18f, titlePaint); y += 36f }
            val top = layout.systems[range.first].top; val bottom = layout.systems[range.last].bottom
            c.save()
            c.translate(side, y - top)
            painter.draw(c, layout.ops.filter { yOf(it).let { v -> v >= top && v < bottom } }, sp, Color.rgb(0x5D, 0x63, 0x70)) { if (it is Op.Label && it.style == TextStyle.NAME) Color.rgb(0x3C, 0x42, 0x50) else Color.BLACK }
            c.restore()
            if (pages.size > 1) c.drawText("${p + 1}", w / 2f, h - 24f, small)
            pdf.finishPage(page)
        }
        return ByteArrayOutputStream().also { pdf.writeTo(it) }.toByteArray()
    } finally { pdf.close() }
}

/** Akkordblatt als PDF im Format A4: Akkorde fett über der Silbe, Strophen möglichst nicht über Seiten zerrissen. */
fun chordPdf(context: Context, sheet: ChordSheet, subtitle: String): ByteArray {
    val w = 595; val h = 842
    val side = 48f; val head = 44f; val foot = 46f
    val inner = w - 2 * side
    val ui = ResourcesCompat.getFont(context, R.font.instrument_sans)
    val bold = ui?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
    // ohne Rundung auf ganze Bildpunkte messen und zeichnen – sonst klafft mitten im Wort eine Lücke
    val exact = Paint.ANTI_ALIAS_FLAG or Paint.LINEAR_TEXT_FLAG or Paint.SUBPIXEL_TEXT_FLAG
    val measure = Paint(exact)
    fun paint(face: Typeface?, size: Float, tint: Int = Color.BLACK) = Paint(exact).apply { typeface = face; textSize = size; color = tint }
    fun width(t: String, face: Typeface?, size: Float): Float { measure.typeface = face; measure.textSize = size; return measure.measureText(t) }
    val grey = Color.rgb(0x5D, 0x63, 0x70)

    // Schriftgröße für das ganze Blatt so, dass die längste Zeile passt
    fun spots(l: ChordSheet.Line.Sung, size: Float) = ChordSheet.place(l.segs, width("n", ui, size) * 0.55f) { t, c -> if (c) width(t, bold, size * 0.92f) else width(t, ui, size) }
    // Takte ohne Text: gleich breite Felder, die Taktstriche stehen in allen Zeilen untereinander
    fun chordsOf(b: ChordSheet.Bar) = b.hits.joinToString("   ") { it.chord }.ifEmpty { "%" }
    fun cell(size: Float) = (sheet.lines.filterIsInstance<ChordSheet.Line.Bars>().flatMap { it.bars }.maxOfOrNull { width(chordsOf(it), bold, size * 0.92f) } ?: 0f)
        .coerceAtLeast(size * 4.5f) + size * 1.6f
    fun widest(size: Float) = sheet.lines.maxOfOrNull { l ->
        when (l) {
            is ChordSheet.Line.Sung -> spots(l, size).maxOfOrNull { it.x + width(it.text, if (it.chord) bold else ui, size) } ?: 0f
            is ChordSheet.Line.Bars -> cell(size) * l.bars.size
            else -> 0f
        }
    } ?: 0f
    val size = (12f * inner / widest(12f).coerceAtLeast(1f)).coerceIn(7f, 12f)
    val textPaint = paint(ui, size); val chordPaint = paint(bold, size * 0.92f)
    val headPaint = paint(bold, size, grey); val notePaint = paint(ui, size * 0.9f, grey)
    val barPaint = paint(null, size, Color.rgb(0xB4, 0xB9, 0xC2)).apply { strokeWidth = 0.6f; style = Paint.Style.STROKE }
    fun height(l: ChordSheet.Line) = size * when (l) {
        is ChordSheet.Line.Sung -> if (l.segs.any { it.chord != null }) 2.75f else 1.5f
        is ChordSheet.Line.Bars -> 2.3f
        is ChordSheet.Line.Gap -> 1f
        else -> 1.7f
    }
    // Absätze (zwischen Leerzeilen) zusammenhalten, solange sie auf eine Seite passen
    val paragraphs = ArrayList<ArrayList<ChordSheet.Line>>().apply { add(ArrayList()) }
    for (l in sheet.lines) { if (l is ChordSheet.Line.Gap) paragraphs.add(ArrayList()) else paragraphs.last().add(l) }
    val full = h - head - foot
    val pages = ArrayList<ArrayList<Pair<ChordSheet.Line, Float>>>().apply { add(ArrayList()) }
    var y = 58f
    for (p in paragraphs.filter { it.isNotEmpty() }) {
        val need = p.sumOf { height(it).toDouble() }.toFloat()
        if (y > 0f && pages.last().isNotEmpty()) y += height(ChordSheet.Line.Gap)
        if (y + need > full && need <= full && pages.last().isNotEmpty()) { pages.add(ArrayList()); y = 0f }
        for (l in p) {
            if (y + height(l) > full) { pages.add(ArrayList()); y = 0f }
            pages.last().add(l to y); y += height(l)
        }
    }
    val pdf = PdfDocument()
    try {
        pages.forEachIndexed { i, list ->
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(w, h, i + 1).create())
            val c = page.canvas
            if (i == 0) {
                val t = paint(bold, 20f)
                while (t.measureText(sheet.title) > inner && t.textSize > 9f) t.textSize -= 1f
                c.drawText(sheet.title, side, head + 16f, t)
                c.drawText(subtitle, side, head + 32f, paint(ui, 9.5f, grey))
            }
            for ((l, at) in list) {
                val base = head + at + height(l) - size * 0.45f
                when (l) {
                    is ChordSheet.Line.Head -> c.drawText(l.text, side, base, headPaint)
                    is ChordSheet.Line.Note -> c.drawText(l.text, side, base, notePaint)
                    is ChordSheet.Line.Bars -> {
                        // Taktstriche als feine, hohe, graue Linien – ein Buchstabe „|“ sähe aus wie ein I
                        val wide = cell(size); val y0 = base - size * 1.4f; val y1 = base + size * 0.55f
                        val dots = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = barPaint.color }
                        fun line(x: Float) = c.drawLine(x, y0, x, y1, barPaint)
                        fun repeat(x: Float, dir: Int) { line(x + dir * size * 0.2f); for (d in listOf(-0.25f, 0.25f)) c.drawCircle(x + dir * size * 0.48f, (y0 + y1) / 2 + d * size, size * 0.075f, dots) }
                        l.bars.forEachIndexed { k, b ->
                            val x = side + k * wide
                            line(x)
                            if (b.repeatStart) repeat(x, 1)
                            c.drawText(chordsOf(b), x + size * 0.8f, base, chordPaint)
                            if (b.repeatEnd) repeat(x + wide, -1)
                        }
                        line(side + l.bars.size * wide)
                    }
                    is ChordSheet.Line.Sung -> for (s in spots(l, size)) c.drawText(s.text, side + s.x, if (s.chord) base - size * 1.15f else base, if (s.chord) chordPaint else textPaint)
                    is ChordSheet.Line.Gap -> {}
                }
            }
            if (pages.size > 1) c.drawText("${i + 1}", w / 2f, h - 24f, paint(ui, 8.5f, grey).apply { textAlign = Paint.Align.CENTER })
            pdf.finishPage(page)
        }
        return ByteArrayOutputStream().also { pdf.writeTo(it) }.toByteArray()
    } finally { pdf.close() }
}
