package com.nicedevelopments.vomblatt

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.nicedevelopments.vomblatt.ui.theme.LocalInk
import com.nicedevelopments.vomblatt.ui.theme.Type
import com.nicedevelopments.vomblatt.data.PieceInfo
import com.nicedevelopments.vomblatt.recognize.Overlay
import com.nicedevelopments.vomblatt.recognize.Progress
import com.nicedevelopments.vomblatt.ui.LibraryScreen
import com.nicedevelopments.vomblatt.ui.LicensesScreen
import com.nicedevelopments.vomblatt.ui.PieceScreen
import com.nicedevelopments.vomblatt.ui.RecognizeScreen
import com.nicedevelopments.vomblatt.ui.CaptureScreen
import com.nicedevelopments.vomblatt.ui.theme.VomBlattTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.ui.res.stringResource

sealed interface Screen {
    data object Library : Screen
    data class Piece(val info: PieceInfo) : Screen
    data class Recognize(val photo: File, val page: Int = 1, val pages: Int = 1) : Screen
    data object Capture : Screen
    data object Licenses : Screen
}

class MainActivity : ComponentActivity() {
    /** Aus einer anderen App geteilte oder geöffnete Dateien, noch nicht verarbeitet. */
    private val incoming = mutableStateOf<List<Uri>>(emptyList())

    @Suppress("DEPRECATION")
    private fun takeFiles(i: android.content.Intent?) {
        // beim Zurückholen aus der Übersicht liefert Android den alten Auftrag noch einmal
        if (i == null || i.flags and android.content.Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val uris = when (i.action) {
            android.content.Intent.ACTION_VIEW -> listOfNotNull(i.data)
            android.content.Intent.ACTION_SEND -> listOfNotNull(i.getParcelableExtra(android.content.Intent.EXTRA_STREAM) as? Uri)
            android.content.Intent.ACTION_SEND_MULTIPLE -> i.getParcelableArrayListExtra<Uri>(android.content.Intent.EXTRA_STREAM).orEmpty()
            else -> emptyList()
        }
        // nur Dateien, die andere Apps ausdrücklich freigeben – keine Pfade in den eigenen App-Speicher
        incoming.value = uris.filter { it.scheme == "content" && it.authority != "$packageName.files" }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeFiles(intent)
    }

    /** Dateiname, wie ihn die Dateien-App zeigt. */
    private fun displayName(uri: Uri): String = runCatching {
        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment ?: "MusicXML"

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        com.nicedevelopments.vomblatt.ui.MusicNames.load(this)
        if (savedInstanceState == null) takeFiles(intent)
        // Testfassung: mit „--ez wach true“ per adb gestartet auch bei gesperrtem Handy zu sehen
        if (BuildConfig.DEBUG && intent.getBooleanExtra("wach", false)) { setShowWhenLocked(true); setTurnScreenOn(true) }
        val app = application as VomBlattApp
        val prefs = getSharedPreferences("app", MODE_PRIVATE)
        setContent {
            var dark by remember { mutableStateOf(prefs.getBoolean("dark", false)) }
            val view = androidx.compose.ui.platform.LocalView.current
            androidx.compose.runtime.SideEffect {
                androidx.core.view.WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            VomBlattTheme(dark) {
                App(app, dark) { dark = it; prefs.edit().putBoolean("dark", it).apply() }
            }
        }
    }

    /** PDF-Seiten als JPEG in den Aufnahmeordner rendern (höchstens 20 Seiten); liefert auch die Seitenzahl der Datei. */
    private fun renderPdf(uri: Uri): Pair<List<File>, Int> {
        val dir = File(cacheDir, "capture").apply { mkdirs() }
        val out = ArrayList<File>()
        var total = 0
        contentResolver.openFileDescriptor(uri, "r")?.use { fd ->
            android.graphics.pdf.PdfRenderer(fd).use { pdf ->
                val stamp = System.currentTimeMillis()
                total = pdf.pageCount
                for (i in 0 until minOf(total, 20)) {
                    pdf.openPage(i).use { page ->
                        val longSide = 3300f
                        val s = longSide / maxOf(page.width, page.height)
                        val bmp = android.graphics.Bitmap.createBitmap((page.width * s).toInt(), (page.height * s).toInt(), android.graphics.Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val f = File(dir, "pdf_${stamp}_${i + 1}.jpg")
                        f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 94, it) }
                        bmp.recycle()
                        out.add(f)
                    }
                }
            }
        }
        return out to total
    }

    @Composable
    private fun App(app: VomBlattApp, dark: Boolean, onDark: (Boolean) -> Unit) {
        val scope = rememberCoroutineScope()
        var screen by remember { mutableStateOf<Screen>(Screen.Library) }
        var pieces by remember { mutableStateOf(app.library.list()) }
        var progress by remember { mutableStateOf<Progress?>(null) }
        var overlay by remember { mutableStateOf<Overlay?>(null) }
        var error by remember { mutableStateOf<String?>(null) }
        var job by remember { mutableStateOf<Job?>(null) }
        // Laufende Erkennung nur nach Rückfrage abbrechen: was danach geschehen soll
        var confirmCancel by remember { mutableStateOf<(() -> Unit)?>(null) }
        var loading by remember { mutableStateOf(false) }
        fun toast(text: String) = android.widget.Toast.makeText(this@MainActivity, text, android.widget.Toast.LENGTH_LONG).show()

        fun refresh() { pieces = app.library.list() }

        fun startRecognition(photos: List<File>, retry: Boolean = false) {
            if (photos.isEmpty()) return
            error = null; progress = null; overlay = null
            screen = Screen.Recognize(photos.first(), 1, photos.size)
            job?.cancel()
            if (retry) app.reader.dropAll()
            job = scope.launch {
                try {
                    // Seite für Seite erkennen, dann zu einem Stück zusammenführen
                    // Seiten ohne Notenzeilen (Deckblatt, Text, leere Seite – v. a. in PDFs) werden übersprungen,
                    // solange mindestens eine Seite Noten hat
                    val results = ArrayList<Pair<File, com.nicedevelopments.vomblatt.recognize.Recognition>>()
                    val skipped = ArrayList<Int>()
                    var second: Pair<File, com.nicedevelopments.vomblatt.recognize.Recognition>? = null
                    var lastError: Throwable? = null
                    // Alle Seiten anmelden (die Kamera hat das schon beim Auslösen getan), dann der Reihe nach abholen
                    val pages = photos.mapIndexed { i, photo -> app.reader.start(photo, photos.getOrNull(i - 1)) }
                    for ((i, page) in pages.withIndex()) {
                        progress = null; overlay = null
                        val shown = launch { launch { page.showing.collect { screen = Screen.Recognize(it, i + 1, photos.size) } }; launch { page.progress.collect { progress = it } }; page.overlay.collect { overlay = it } }
                        // eine Seite: Das Stück öffnet, sobald Noten und Text da sind; Fingersätze und Notizen folgen
                        val r = try { page.result.await().let { if (photos.size > 1) it.whole() else it } }
                        catch (e: com.nicedevelopments.vomblatt.recognize.RecognitionException) {
                            if (photos.size == 1) throw e
                            android.util.Log.w("VomBlatt", "Seite ${i + 1} übersprungen", e)
                            skipped.add(i + 1); lastError = e
                            continue
                        } finally { shown.cancel() }
                        results.add(page.photo to r)
                        // Blatt mit zwei Liedern nebeneinander: einzeln fotografiert werden es zwei Stücke, zwischen anderen Seiten geht es der Reihe nach weiter
                        page.second?.let { (f, s) -> if (photos.size > 1) results.add(f to s.whole()) else second = f to s }
                    }
                    app.reader.clear()
                    app.recognizer.release()
                    if (results.isEmpty()) throw lastError ?: IllegalStateException("keine Seite")
                    if (skipped.isNotEmpty()) android.widget.Toast.makeText(
                        this@MainActivity,
                        resources.getQuantityString(R.plurals.pages_skipped, skipped.size, skipped.joinToString(", ")),
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                    val t0 = android.os.SystemClock.elapsedRealtime()
                    val (photo, result) = withContext(Dispatchers.IO) {
                        com.nicedevelopments.vomblatt.data.PageMerge.merge(results, File(cacheDir, "capture").apply { mkdirs() })
                    }
                    if (results.size > 1) android.util.Log.d("VomBlatt", "Seiten zusammengefügt in ${android.os.SystemClock.elapsedRealtime() - t0} ms")
                    fun create(photo: File, result: com.nicedevelopments.vomblatt.recognize.Recognition) = app.library.create(
                        result.musicXml, photo,
                        result.title ?: getString(R.string.untitled_fmt, java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), "dMMM"), java.util.Locale.getDefault()).format(java.util.Date())),
                        tempo = result.tempo, overlayJson = result.overlayJson, pedalsJson = result.pedalsJson,
                        hairpinsJson = result.hairpinsJson, text = result.text,
                        notesPng = result.notesPng, notesScale = result.notesScale,
                    ).also { app.library.completeLater(it, result) }
                    val info = withContext(Dispatchers.IO) { second?.let { (f, s) -> create(f, s) }; create(photo, result) }
                    refresh()
                    android.util.Log.d("VomBlatt", "Stück angelegt in ${android.os.SystemClock.elapsedRealtime() - t0} ms")
                    screen = Screen.Piece(info)
                    // zählt für die Bitte um eine Bewertung (Regeln in ui/PlayReview.kt)
                    com.nicedevelopments.vomblatt.ui.PlayReview.afterRecognition(this@MainActivity)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    photos.forEach { app.reader.drop(it) }
                    app.recognizer.release()
                    throw e
                } catch (e: Throwable) {
                    app.reader.dropAll()
                    app.recognizer.release()
                    android.util.Log.e("VomBlatt", "Erkennung", e)
                    error = if (e is com.nicedevelopments.vomblatt.recognize.RecognitionException) e.message
                    else getString(R.string.err_generic_short)
                }
            }
        }
        var lastPhotos by remember { mutableStateOf<List<File>>(emptyList()) }

        fun newCaptureFile(): File = File(cacheDir, "capture").apply { mkdirs() }.let { File(it, "blatt_${System.currentTimeMillis()}.jpg") }

        fun openPhotos(uris: List<Uri>) = scope.launch {
            loading = true
            val stamp = System.currentTimeMillis()
            val files = withContext(Dispatchers.IO) {
                val dir = File(cacheDir, "capture").apply { mkdirs() }
                uris.mapIndexed { i, uri ->
                    runCatching { File(dir, "blatt_${stamp}_$i.jpg").also { f -> contentResolver.openInputStream(uri)!!.use { inp -> f.outputStream().use { inp.copyTo(it) } } } }.getOrNull()
                }
            }.let { all ->
                // nicht ladbare Bilder (z. B. nur in der Cloud) nicht stillschweigend auslassen
                val lost = all.indices.filter { all[it] == null }
                if (lost.isNotEmpty() && lost.size < all.size) toast(getString(R.string.err_import) + lost.joinToString(", ", " (", ")") { "${it + 1}" })
                all.filterNotNull()
            }
            loading = false
            // Mehrere Seiten auf einmal gehören zu Pro
            if (files.isEmpty()) toast(getString(R.string.err_import))
            else if (files.size > 1 && !app.pro.isPro.value) app.pro.require {}
            else { lastPhotos = files; startRecognition(files) }
        }
        // PDF: jede Seite als Bild rendern (weißer Grund, lange Seite 3300 px) und wie Fotos erkennen
        fun openPdfFile(uri: Uri) = scope.launch {
            loading = true
            val r = withContext(Dispatchers.IO) {
                runCatching { renderPdf(uri) }.onFailure { android.util.Log.w("VomBlatt", "PDF", it) }.getOrNull()
            }
            loading = false
            if (r == null || r.first.isEmpty()) toast(getString(R.string.err_pdf))
            else {
                if (r.second > r.first.size) toast(getString(R.string.pdf_truncated, r.first.size, r.second))
                lastPhotos = r.first; startRecognition(r.first)
            }
        }
        fun openMusicXml(uri: Uri) = scope.launch {
            loading = true
            val info = withContext(Dispatchers.IO) {
                runCatching { contentResolver.openInputStream(uri)!!.use { app.library.importStream(it, displayName(uri)) } }
                    .onFailure { android.util.Log.w("VomBlatt", "MusicXML", it) }.getOrNull()
            }
            loading = false
            refresh()
            if (info != null) screen = Screen.Piece(info) else toast(getString(R.string.err_import))
        }
        /** Datei aus einer anderen App: Art nach den ersten Bytes bestimmen, nicht nach Endung oder Typangabe. */
        fun openShared(uris: List<Uri>) = scope.launch {
            val head = withContext(Dispatchers.IO) {
                runCatching { contentResolver.openInputStream(uris.first())!!.use { i -> ByteArray(16).also { b -> var n = 0; while (n < 16) { val r = i.read(b, n, 16 - n); if (r < 0) break; n += r } } } }.getOrNull()
            }
            val text = head?.let { String(it, Charsets.ISO_8859_1) }.orEmpty()
            val image = text.startsWith("\u00FF\u00D8") || text.startsWith("\u0089PNG") || text.startsWith("RIFF") || text.drop(4).startsWith("ftyp")
            app.engine.pause()
            when {
                image -> openPhotos(uris.take(12))
                text.startsWith("%PDF") -> app.pro.require { openPdfFile(uris.first()) }
                text.startsWith("PK") || text.filter { it != '\u0000' }.trimStart('\u00EF', '\u00BB', '\u00BF', '\u00FE', '\u00FF', ' ', '\n', '\r').startsWith("<") -> openMusicXml(uris.first())
                else -> toast(getString(if (head == null) R.string.err_import else R.string.err_file_type))
            }
        }
        fun recognizing() = screen is Screen.Recognize && error == null
        LaunchedEffect(incoming.value) {
            val uris = incoming.value
            if (uris.isEmpty()) return@LaunchedEffect
            incoming.value = emptyList()
            if (recognizing()) confirmCancel = { openShared(uris) } else openShared(uris)
        }

        // Galerie: eine oder mehrere Seiten (in der gewählten Reihenfolge)
        val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(12)) { uris: List<Uri> -> if (uris.isNotEmpty()) openPhotos(uris) else app.recognizer.release() }
        val openXml = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> if (uri != null) openMusicXml(uri) }
        val openPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> if (uri != null) openPdfFile(uri) }

        // Sicherung der ganzen Bibliothek als ZIP; Speicherort wählt der Nutzer
        val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
            if (uri != null) scope.launch {
                loading = true
                val ok = withContext(Dispatchers.IO) {
                    runCatching { contentResolver.openOutputStream(uri, "wt")!!.use { app.library.backup(it) } }.onFailure { android.util.Log.e("VomBlatt", "Sicherung", it) }.isSuccess
                }
                loading = false
                toast(getString(if (ok) R.string.backup_saved else R.string.export_failed))
            }
        }
        val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) scope.launch {
                loading = true
                val n = withContext(Dispatchers.IO) {
                    runCatching { contentResolver.openInputStream(uri)!!.use { app.library.restore(it) } }.onFailure { android.util.Log.e("VomBlatt", "Wiederherstellen", it) }.getOrNull()
                }
                loading = false
                refresh()
                toast(if (n == null) getString(R.string.err_restore) else getString(R.string.restore_done, n))
            }
        }

        /** Vom Stück zurück in die Bibliothek; ist sie da, darf die Bitte um eine Bewertung kommen. */
        fun leavePiece() {
            app.engine.pause()
            refresh(); screen = Screen.Library
            scope.launch {
                kotlinx.coroutines.delay(600)
                if (screen == Screen.Library) com.nicedevelopments.vomblatt.ui.PlayReview.afterListening(this@MainActivity)
            }
        }
        BackHandler(screen != Screen.Library) {
            if (recognizing()) confirmCancel = {}
            else if (screen is Screen.Piece) leavePiece()
            else { refresh(); screen = Screen.Library }
        }
        if (com.nicedevelopments.vomblatt.ui.PlayReview.dialog.value) com.nicedevelopments.vomblatt.ui.RatingDialog(
            onRate = { com.nicedevelopments.vomblatt.ui.PlayReview.dialog.value = false; com.nicedevelopments.vomblatt.ui.PlayReview.rate(this@MainActivity) },
            onDismiss = { com.nicedevelopments.vomblatt.ui.PlayReview.dialog.value = false },
        )

        com.nicedevelopments.vomblatt.pro.ProSheet(app.pro, this@MainActivity)
        confirmCancel?.let { then ->
            // Ist die Erkennung inzwischen fertig, gibt es nichts mehr abzubrechen
            if (!recognizing()) LaunchedEffect(Unit) { confirmCancel = null; then() }
            else AlertDialog(
                onDismissRequest = { confirmCancel = null },
                title = { Text(stringResource(R.string.cancel_recognition), style = Type.item) },
                text = { Text(stringResource(R.string.cancel_recognition_body), style = Type.body) },
                confirmButton = { TextButton({ confirmCancel = null; job?.cancel(); refresh(); screen = Screen.Library; then() }) { Text(stringResource(R.string.cancel_recognition_yes), color = LocalInk.current.warn) } },
                dismissButton = { TextButton({ confirmCancel = null }) { Text(stringResource(R.string.cancel_recognition_no)) } },
            )
        }
        if (loading) Dialog({}) {
            Row(
                Modifier.clip(RoundedCornerShape(24.dp)).background(LocalInk.current.surface).padding(horizontal = 24.dp, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(26.dp), color = LocalInk.current.accent, strokeWidth = 2.5.dp)
                Spacer(Modifier.width(16.dp))
                Text(stringResource(R.string.reading_file), style = Type.body, color = LocalInk.current.ink)
            }
        }
        // Bildschirmwechsel: tiefer hinein kommt von rechts, zurück von links; der alte geht schneller, als der neue kommt
        AnimatedContent(
            screen,
            transitionSpec = {
                val dir = if (targetState == Screen.Library) -1 else 1
                (fadeIn(tween(240, 60)) + slideInHorizontally(tween(280)) { dir * it / 14 }) togetherWith fadeOut(tween(120)) using null
            },
            contentKey = { sc -> when (sc) { is Screen.Piece -> "piece " + sc.info.id; is Screen.Recognize -> "recognize"; else -> sc.toString() } },
            label = "screen",
        ) { sc -> when (sc) {
            Screen.Library -> LibraryScreen(
                pieces = pieces,
                onOpen = { screen = Screen.Piece(it) },
                onDelete = { list ->
                    // sofort aus der Liste (die Lücke schließt sich weich), die Dateien danach
                    pieces = pieces.filter { p -> list.none { it.id == p.id } }
                    app.library.deleteLater(list) { refresh() }
                },
                onCamera = { app.recognizer.prepare(); screen = Screen.Capture },
                onGallery = { app.recognizer.prepare(); gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onImportXml = { openXml.launch(arrayOf("application/vnd.recordare.musicxml+xml", "application/xml", "text/xml", "*/*")) },
                onBackup = { backup.launch("NoteScan ${java.time.LocalDate.now()}.zip") },
                onRestore = { restore.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
                onImportPdf = { app.pro.require { openPdf.launch(arrayOf("application/pdf")) } },
                isPro = app.pro.isPro.value,
                onPro = { app.pro.require {}; app.pro.sheet.value = true },
                onLicenses = { screen = Screen.Licenses },
                dark = dark,
                onDark = onDark,
            )
            // Notenbild, Klaviatur und Handknöpfe bleiben auch in Arabisch links → rechts (Musik läuft immer so).
            is Screen.Piece -> androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr,
            ) { PieceScreen(
                sc.info, app.library, app.engine,
                onBack = { leavePiece() },
                onDeleted = {
                    pieces = pieces.filter { it.id != sc.info.id }; screen = Screen.Library
                    app.library.deleteLater(listOf(sc.info)) { refresh() }
                },
                dark = dark, onDark = onDark,
            ) }
            is Screen.Recognize -> RecognizeScreen(
                sc.photo, progress, overlay, error,
                onBack = { if (recognizing()) confirmCancel = {} else { screen = Screen.Library } },
                onRetry = { startRecognition(lastPhotos.ifEmpty { listOf(sc.photo) }, retry = true) },
                pageLabel = if (sc.pages > 1) stringResource(R.string.page_of, sc.page, sc.pages) else null,
            )
            Screen.Capture -> CaptureScreen(
                newFile = { newCaptureFile() },
                onDone = { files -> lastPhotos = files; startRecognition(files) },
                onCancel = { app.reader.dropAll(); app.recognizer.release(); screen = Screen.Library },
                onShot = { f, before -> app.reader.start(f, before) },
                onRetake = { app.reader.drop(it) },
            )
            Screen.Licenses -> LicensesScreen(onBack = { screen = Screen.Library })
        } }
        // Nur Testfassung: Erkennung per adb starten (am start … --es pages "/pfad/a.jpg,/pfad/b.jpg")
        LaunchedEffect(Unit) {
            if (BuildConfig.DEBUG) intent?.getStringExtra("pages")?.split(",")?.map { File(it) }?.filter { it.exists() }
                ?.takeIf { it.isNotEmpty() }?.let { lastPhotos = it; startRecognition(it) }
            // … und eine MusicXML-Datei aus dem App-Speicher öffnen (--es open "/pfad/a.musicxml")
            if (BuildConfig.DEBUG) intent?.getStringExtra("open")?.let { File(it) }?.takeIf { it.exists() }?.let { openMusicXml(Uri.fromFile(it)) }
        }
        val libVersion by app.libraryVersion.collectAsState()
        LaunchedEffect(libVersion) { refresh() }
    }
}
