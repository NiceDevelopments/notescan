package com.nicedevelopments.vomblatt.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.util.Log
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import com.nicedevelopments.vomblatt.R
import com.nicedevelopments.vomblatt.model.MidiFile
import com.nicedevelopments.vomblatt.model.Performance
import com.nicedevelopments.vomblatt.model.Score
import com.nicedevelopments.vomblatt.ui.theme.LocalInk
import com.nicedevelopments.vomblatt.ui.theme.Type
import java.io.File

private const val MIDI_MIME = "audio/midi"

/** MIDI-Export (Pro, Wunsch aus dem Musiker-Board 23.12.2026): auf dem Handy speichern oder an eine andere App geben. */
@Composable
fun MidiExportDialog(score: Score, perf: Performance, tempo: Int, onClose: () -> Unit) {
    val ink = LocalInk.current
    val context = LocalContext.current
    val name = MidiFile.fileName(score.title)
    // Beim Speichern genau den Typ nennen, den dieses Gerät für „.mid“ führt – sonst hängt Android eine fremde Endung an
    // (Android 15 machte aus „audio/midi“ die Datei „….mid.rtx“)
    val saveMime = MimeTypeMap.getSingleton().getMimeTypeFromExtension("mid") ?: MIDI_MIME
    // Speicherort wählt der Nutzer im Systemdialog – dafür braucht die App keine Berechtigung
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(saveMime)) { uri ->
        if (uri != null) report(context, runCatching {
            context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(MidiFile.write(score, perf, tempo)) }
        }, R.string.export_saved)
        if (uri != null) onClose()
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.export_midi), style = Type.item) },
        text = { Text(stringResource(R.string.export_midi_desc), style = Type.body, color = ink.ink2) },
        confirmButton = {
            TextButton({ report(context, runCatching { share(context, name, MidiFile.write(score, perf, tempo)) }, null); onClose() }) {
                Text(stringResource(R.string.share))
            }
        },
        dismissButton = {
            TextButton({ report(context, runCatching { save.launch(name) }, null) }) { Text(stringResource(R.string.save)) }
        },
    )
}

private fun share(context: Context, name: String, bytes: ByteArray) {
    val dir = File(context.cacheDir, "export").apply { deleteRecursively(); mkdirs() }
    val file = File(dir, name).apply { writeBytes(bytes) }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND).setType(MIDI_MIME).putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(name, uri)
    context.startActivity(Intent.createChooser(send, name))
}

private fun report(context: Context, result: Result<*>, ok: Int?) {
    result.exceptionOrNull()?.let { Log.e("VomBlatt", "MIDI-Export", it) }
    (if (result.isSuccess) ok else R.string.export_failed)?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
}
