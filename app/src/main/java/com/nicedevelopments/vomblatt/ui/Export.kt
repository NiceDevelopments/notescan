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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
}

/** Exportieren (Pro): Notenbild als PDF, MusicXML für Notenprogramme, MIDI – auf dem Handy speichern oder an eine App geben. */
@Composable
fun ExportDialog(score: Score, perf: Performance, tempo: Int, onClose: () -> Unit) {
    val ink = LocalInk.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sel by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val format = Format.entries[sel]
    val name = MidiFile.fileName(score.title).removeSuffix(".mid") + "." + format.ext
    fun bytes(): ByteArray = when (format) {
        Format.PDF -> scorePdf(context, score)
        Format.XML -> MusicXmlWriter.write(score, tempo).toByteArray()
        Format.MIDI -> MidiFile.write(score, perf, tempo)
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
    val saveMime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(format.ext) ?: if (format == Format.PDF) format.mime else "application/octet-stream"
    // Speicherort wählt der Nutzer im Systemdialog – dafür braucht die App keine Berechtigung
    val save = rememberLauncherForActivityResult(remember(saveMime) { ActivityResultContracts.CreateDocument(saveMime) }) { uri ->
        if (uri != null) run(R.string.export_saved) { b -> withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(b) } } }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text(stringResource(R.string.export), style = Type.item) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Segmented(Format.entries.map { it.label }, sel, { if (!busy) sel = it })
                Spacer(Modifier.height(14.dp))
                Text(
                    stringResource(when (format) { Format.PDF -> R.string.export_pdf_desc; Format.XML -> R.string.export_musicxml_desc; Format.MIDI -> R.string.export_midi_desc }),
                    style = Type.body, color = ink.ink2,
                )
            }
        },
        confirmButton = {
            TextButton({ run(null) { b -> share(context, name, b, format.mime) } }, enabled = !busy) { Text(stringResource(R.string.share)) }
        },
        dismissButton = {
            TextButton({ runCatching { save.launch(name) }.onFailure { Toast.makeText(context, R.string.export_failed, Toast.LENGTH_SHORT).show() } }, enabled = !busy) { Text(stringResource(R.string.save)) }
        },
    )
}

private fun share(context: Context, name: String, bytes: ByteArray, mime: String) {
    val dir = File(context.cacheDir, "export").apply { deleteRecursively(); mkdirs() }
    val file = File(dir, name).apply { writeBytes(bytes) }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(name, uri)
    context.startActivity(Intent.createChooser(send, name))
}

/** Notenbild als PDF im Format A4, als Vektoren gesetzt: Titel, Systeme, Seitenzahlen. */
fun scorePdf(context: Context, score: Score): ByteArray {
    val w = 595; val h = 842
    val side = 40f; val head = 40f; val foot = 46f
    val music = Typeface.createFromAsset(context.assets, "fonts/Bravura.otf")
    val ui = ResourcesCompat.getFont(context, R.font.instrument_sans)
    val bold = ui?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
    val sp = 5.2f
    // Maße in hoher Auflösung bestimmen – kleine Schriftgrößen messen ungenau
    val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = music; textSize = 400f }
    val text = Paint(Paint.ANTI_ALIAS_FLAG)
    val engraver = Engraver(sp, { glyph.measureText(it) * sp * 4 / 400f }) { t, size, style ->
        text.typeface = if (style == TextStyle.BOLD || style == TextStyle.BOLD_EXPR) bold else ui
        text.textSize = 100f
        text.measureText(t) * size / 100f
    }
    val inner = w - 2 * side
    val layout = engraver.layout(score, inner, marginX = sp * 1.4f, topPad = 0f)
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
            is Op.Glyph -> op.y; is Op.Label -> op.y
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
            painter.draw(c, layout.ops.filter { yOf(it).let { v -> v >= top && v < bottom } }, sp, Color.rgb(0x5D, 0x63, 0x70)) { Color.BLACK }
            c.restore()
            if (pages.size > 1) c.drawText("${p + 1}", w / 2f, h - 24f, small)
            pdf.finishPage(page)
        }
        return ByteArrayOutputStream().also { pdf.writeTo(it) }.toByteArray()
    } finally { pdf.close() }
}
