package com.nicedevelopments.vomblatt.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.PathParser
import com.nicedevelopments.vomblatt.R
import com.nicedevelopments.vomblatt.audio.PianoEngine
import com.nicedevelopments.vomblatt.audio.SoundFile
import com.nicedevelopments.vomblatt.model.MidiFile
import com.nicedevelopments.vomblatt.ui.theme.LocalInk
import com.nicedevelopments.vomblatt.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Die Adresse, die beim Verschicken im Text steht – nur hier. Die Kurzadresse gilt genau in dieser Schreibweise. */
private const val APP_LINK = "https://cutt.ly/notescan"

/**
 * Stück zum Anhören verschicken (Pro, Gideon 31.12.2026): genau das, was man gerade hört. [heard]: welche Stimmen und Takte, leer = alles.
 * Als Video ([ListenVideo]), weil WhatsApp bei reinen Tondateien den mitgeschickten Text weglässt; auf Wunsch nur der Ton. Dort steht der Name
 * der App deshalb wenigstens im Dateinamen.
 */
@Composable
fun ListenDialog(engine: PianoEngine, title: String, heard: String, onClose: () -> Unit) {
    val ink = LocalInk.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var kind by remember { mutableIntStateOf(0) }
    var job by remember { mutableStateOf<Job?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    val busy = job != null
    val shown by androidx.compose.animation.core.animateFloatAsState(progress, androidx.compose.animation.core.tween(200, easing = androidx.compose.animation.core.LinearEasing), label = "Fortschritt")
    val video = kind == 0
    val mime = if (video) "video/mp4" else "audio/mp4"
    val name = MidiFile.fileName(listOf(title, heard).filter { it.isNotEmpty() }.joinToString(" - ") + " - NoteScan").removeSuffix(".mid") + if (video) ".mp4" else ".m4a"
    val message = stringResource(R.string.made_with, APP_LINK)

    fun run(use: suspend (File) -> Unit) {
        engine.pause(); progress = 0f
        job = scope.launch {
            val r = runCatching {
                val file = withContext(Dispatchers.Default) {
                    val dir = File(context.cacheDir, "export").apply { deleteRecursively(); mkdirs() }
                    val f = File(dir, name)
                    val out = SoundFile()
                    try {
                        val t0 = System.nanoTime()
                        val share = if (video) 0.3f else 1f   // die Bilder brauchen länger als der Ton
                        val tones = engine.record(context, { isActive }, { progress = it * share }, out::add)
                        val t1 = System.nanoTime()
                        val film = if (!video || !isActive) null
                            // Schlagzeug allein hat keine Tasten: dann bleibt es beim Standbild
                            else if (tones.isEmpty()) card(context, title, heard).let { SoundFile.Film(it.width, it.height, 5, false) { _ -> it } }
                            else ListenVideo(context, title, heard, tones).let { SoundFile.Film(ListenVideo.WIDTH, ListenVideo.HEIGHT, 30, true, it::frame) }
                        if (isActive) out.write(f, film, { progress = share + (1 - share) * it }) { isActive }
                        if (com.nicedevelopments.vomblatt.BuildConfig.DEBUG) Log.d("VomBlatt", "Zum Anhören: Ton %.1f s, Datei %.1f s, %d KB".format((t1 - t0) / 1e9, (System.nanoTime() - t1) / 1e9, f.length() / 1024))
                    } finally { out.close() }
                    f
                }
                use(file)
            }
            job = null
            val e = r.exceptionOrNull()
            if (e is kotlinx.coroutines.CancellationException) throw e
            if (e != null) { Log.e("VomBlatt", "Zum Anhören", e); Toast.makeText(context, R.string.export_failed, Toast.LENGTH_SHORT).show() } else onClose()
        }
    }
    val save = rememberLauncherForActivityResult(remember(mime) { ActivityResultContracts.CreateDocument(mime) }) { uri ->
        if (uri != null) run { f ->
            withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri, "wt")!!.use { o -> f.inputStream().use { it.copyTo(o) } } }
            Toast.makeText(context, R.string.export_saved, Toast.LENGTH_SHORT).show()
        }
    }
    DisposableEffect(Unit) { onDispose { job?.cancel() } }
    KeepAwake(busy)
    AlertDialog(
        // Während gerechnet wird, bricht nur der Knopf ab – kein Tipp daneben
        onDismissRequest = { if (!busy) onClose() },
        title = { Text(stringResource(R.string.send_listen), style = Type.item) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.send_listen_desc), style = Type.body, color = ink.ink2)
                if (heard.isNotEmpty()) { Spacer(Modifier.height(10.dp)); Text(heard, style = Type.body, color = ink.ink) }
                Spacer(Modifier.height(16.dp))
                Segmented(listOf(stringResource(R.string.kind_video), stringResource(R.string.kind_audio)), kind, { if (!busy) kind = it })
                Spacer(Modifier.height(10.dp))
                Text(stringResource(if (video) R.string.kind_video_desc else R.string.kind_audio_desc), style = Type.body, color = ink.ink2)
                Spacer(Modifier.height(14.dp))
                // Platz bleibt immer frei, damit der Dialog beim Rechnen nicht springt
                if (busy) LinearProgressIndicator({ shown }, Modifier.fillMaxWidth().height(4.dp), color = ink.accent, trackColor = ink.line, drawStopIndicator = {}) else Spacer(Modifier.height(4.dp))
            }
        },
        confirmButton = { TextButton({ run { shareFile(context, it, mime, message) } }, enabled = !busy) { Text(stringResource(R.string.share)) } },
        dismissButton = {
            if (busy) TextButton({ job?.cancel(); job = null }) { Text(stringResource(R.string.cancel)) }
            else TextButton({ runCatching { save.launch(name) }.onFailure { Toast.makeText(context, R.string.export_failed, Toast.LENGTH_SHORT).show() } }) { Text(stringResource(R.string.save)) }
        },
    )
}

/** Standbild, wenn es keine Tasten zu zeigen gibt: Titel, darunter die Stimme, unten das Logo. Kein Notenbild – das Blatt ist oft geschützt. */
internal fun card(context: Context, title: String, heard: String): Bitmap {
    val size = 720; val side = 64
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp); c.drawColor(Color.rgb(0xFC, 0xFC, 0xFC))
    val ui = ResourcesCompat.getFont(context, R.font.instrument_sans)
    val bold = ui?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
    fun block(text: String, face: Typeface?, big: Float, small: Float, lines: Int, tint: Int): StaticLayout {
        var px = big
        while (true) {
            val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = px; color = tint }
            val l = StaticLayout.Builder.obtain(text, 0, text.length, p, size - 2 * side).setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(if (px > small) Int.MAX_VALUE else lines).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
            if (l.lineCount <= lines || px <= small) return l
            px -= 2f
        }
    }
    val head = block(title, bold, 64f, 34f, 3, Color.rgb(0x0D, 0x0D, 0x0D))
    val sub = heard.ifEmpty { null }?.let { block(it, ui, 34f, 24f, 2, Color.rgb(0x5D, 0x63, 0x70)) }
    val gap = 24f
    var y = (size - 110f - head.height - (sub?.let { it.height + gap } ?: 0f)) / 2f
    for (l in listOfNotNull(head, sub)) { c.save(); c.translate(side.toFloat(), y); l.draw(c); c.restore(); y += l.height + gap }
    val h = 58f; val s = h / LogoPaths.HEIGHT
    c.translate((size - LogoPaths.WIDTH * s) / 2, size - 56f - h); c.scale(s, s)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.color = Color.rgb(0x0D, 0x0D, 0x0D); for (d in LogoPaths.ink) c.drawPath(PathParser.createPathFromPathData(d), p)
    p.color = Color.rgb(0x0C, 0x3B, 0xE6); for (d in LogoPaths.accent) c.drawPath(PathParser.createPathFromPathData(d), p)
    return bmp
}
