package com.nicedevelopments.vomblatt.bench

import android.app.Activity
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import android.widget.TextView
import com.nicedevelopments.vomblatt.recognize.HomrRecognizer
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.concurrent.thread

/**
 * Messstand der Testfassung: erkennt Bilder aus `files/bench`, ohne ein Stück anzulegen. Start per adb:
 * `am start -n <paket>/com.nicedevelopments.vomblatt.bench.BenchActivity --es imgs a.jpg,b.jpg --ei n 2`
 * → Ergebnis `files/bench/out/<name>.xml`, Zeiten im Protokoll (`-s Bench VomBlatt python.stderr`).
 * `--es probe 1` prüft die eigenen Bildfunktionen (vomblatt_netz.pruefen) gegen OpenCV.
 */
class BenchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true); setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val text = TextView(this).apply { setPadding(60, 200, 60, 60); textSize = 18f; text = "NoteScan misst gerade.\nBitte liegen lassen." }
        setContentView(text)
        val dir = File(filesDir, "bench").apply { mkdirs() }
        val out = File(dir, "out").apply { mkdirs() }
        val imgs = intent.getStringExtra("imgs")?.split(",").orEmpty()
        val n = intent.getIntExtra("n", 1)
        thread(name = "bench") {
            runCatching {
                val rec = HomrRecognizer.createOrNull(this)
                // „--ez folge true“: Die Bilder sind Seiten eines Stücks, Taktart und Figuren gehen von Seite zu Seite weiter
                val folge = if (intent.getBooleanExtra("folge", false)) com.nicedevelopments.vomblatt.recognize.PageReader(rec!!) else null
                var before: File? = null
                repeat(if (imgs.isEmpty()) 0 else n) { k ->
                    for (name in imgs) {
                        val work = File(cacheDir, "bench_$name")
                        File(dir, name).copyTo(work, overwrite = true)
                        val t0 = SystemClock.elapsedRealtime()
                        var first = 0L
                        // wie in der App, samt Teilen eines Blatts mit zwei Hälften
                        val page = com.nicedevelopments.vomblatt.recognize.PageReader(rec!!).let { folge ?: it }.start(work, before)
                        if (folge != null) before = work
                        val r = runBlocking {
                            val seen = launch(kotlinx.coroutines.Dispatchers.Default) { page.overlay.collect { if (it != null && first == 0L) first = SystemClock.elapsedRealtime() - t0 } }
                            page.result.await().also { seen.cancel() }
                        }
                        val open = SystemClock.elapsedRealtime() - t0
                        val later = runBlocking { r.later?.await() }
                        val ms = SystemClock.elapsedRealtime() - t0
                        File(out, "$name.xml").writeText(r.musicXml)
                        File(out, "$name.txt").writeText(listOf(r.title, r.tempo, r.pedalsJson, r.hairpinsJson, (r.text + later?.fingers.orEmpty()).joinToString("\n")).joinToString("\n"))
                        // Akkordsymbole, wie sie im Stück stehen („Takt:Tick Symbol“)
                        val parsed = com.nicedevelopments.vomblatt.model.MusicXml.parse(r.musicXml.byteInputStream(), name)
                        r.overlayJson?.let { com.nicedevelopments.vomblatt.recognize.Overlay.parse(it) }?.let { ov ->
                            val set = com.nicedevelopments.vomblatt.model.HeadMatch.place(parsed, ov.notes, ov.systems(), rest = parsed)
                            val full = com.nicedevelopments.vomblatt.model.PhotoMarks.place(set, r.text, emptyList(), ov.systems(), hasSheetTempo = true)
                            File(out, "$name.chords").writeText(full.chordSymbols.joinToString("\n") { "${it.measure}:${it.tick} ${it.text}" })
                            File(out, "$name.words").writeText(full.words.joinToString("\n") { "${it.measure}:${it.tick} ${it.kind} [${it.text}] ${it.bpm ?: ""} ${it.beat ?: ""} @${it.place}" })
                        }
                        page.second?.let { (_, s) -> File(out, "$name.zweites.txt").writeText("${s.title}\n${s.musicXml}"); runBlocking { s.later?.await() } }
                        later?.notesPng?.copyTo(File(out, "$name.notes.png"), overwrite = true)
                        File(cacheDir, "druck.json").let { if (it.exists()) it.copyTo(File(out, "$name.druck.json"), overwrite = true) }
                        Log.i("Bench", "$name Lauf ${k + 1}: Stück nach %.1f s, alles nach %.1f s, Zeilen nach %.1f s".format(open / 1000f, ms / 1000f, first / 1000f))
                        Log.i("Bench", "$name: Titel ${r.title} (${r.titleAbove}), zweites Lied ${page.second?.second?.title} (${page.second?.second?.titleAbove})")
                        cacheDir.listFiles { f -> f.name.startsWith("bench_") || f.name.startsWith("pages_") }?.forEach { it.delete() }
                    }
                }
                intent.getStringExtra("gold")?.let { gold(File(dir, "g"), it) }
                if (intent.hasExtra("bands")) bands(File(dir, "b"))
                intent.getStringExtra("ocr")?.let { ocr(File(dir, it)) }
                if (intent.hasExtra("probe")) {
                    if (!com.chaquo.python.Python.isStarted()) com.chaquo.python.Python.start(com.chaquo.python.android.AndroidPlatform(this))
                    val py = com.chaquo.python.Python.getInstance()
                    py.getModule("vomblatt_omr").callAttr("configure", "asset:models")
                    Log.i("Bench", "Bildfunktionen gegen OpenCV: ${py.getModule("vomblatt_netz").callAttr("pruefen")} Abweichungen")
                }
            }.onFailure { Log.e("Bench", "FEHLER", it) }
            Log.i("Bench", "FERTIG")
            runOnUiThread { finishAndRemoveTask() }
        }
    }

    /** Alle Blätter aus files/bench/g nur durch den Python-Teil schicken und jedes Ergebnis in den Ordner [tag] schreiben – Gegenprobe mit dem PC. */
    private fun gold(dir: File, tag: String) {
        if (!com.chaquo.python.Python.isStarted()) com.chaquo.python.Python.start(com.chaquo.python.android.AndroidPlatform(this))
        com.nicedevelopments.vomblatt.recognize.ModelFiles.assets = assets
        val m = com.chaquo.python.Python.getInstance().getModule("vomblatt_omr")
        val out = File(dir, tag).apply { mkdirs() }
        for (f in dir.listFiles { x -> x.name.endsWith(".jpg") }!!.sorted()) {
            val name = f.name.removeSuffix(".jpg"); val w = File(cacheDir, f.name).also { f.copyTo(it, overwrite = true) }.absolutePath
            val t0 = SystemClock.elapsedRealtime()
            fun put(e: String, t: String?) { if (t != null) File(out, "$name.$e").writeText(t) }
            val sink = HomrRecognizer.ProgressSink({}, {})
            put("xml", runCatching { m.callAttr("recognize", w, "asset:models", sink, null, w, true).toString() }.getOrElse { "FEHLER $it" })
            put("scale", runCatching { m.callAttr("extract_notes", w, "[]", "$w.notes.png", w, true).toString() }.getOrElse { "FEHLER $it" })
            put("overlay", sink.json); put("pedals", sink.pedals); put("hairpins", sink.hairpins)
            put("signs", runCatching { runBlocking { kotlinx.coroutines.withTimeoutOrNull(100) { sink.signs.await() } } }.getOrNull())
            m.callAttr("page_done")
            for (e in listOf("notes.png", "notes.clean.jpg", "notes.digits.json")) File("$w.$e").let { if (it.exists()) { it.copyTo(File(out, "$name.jpg.$e"), overwrite = true); it.delete() } }
            File(w).delete()
            Log.i("Bench", "$name %.1f s".format((SystemClock.elapsedRealtime() - t0) / 1000f))
        }
    }

    /** Jede Lesung der Texterkennung einzeln festhalten (ganze Seite und je System sechs Streifen) – zum Auswerten am PC. */
    private fun bands(dir: File) {
        val client = com.google.mlkit.vision.text.TextRecognition.getClient(com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS)
        for (f in dir.listFiles { x -> x.name.endsWith(".overlay") }!!.sorted()) {
            val name = f.name.removeSuffix(".overlay"); val bmp = android.graphics.BitmapFactory.decodeFile(File(dir, "$name.jpg").absolutePath)
            val systems = com.nicedevelopments.vomblatt.recognize.Overlay.parse(f.readText()).systems()
            fun read(b: android.graphics.Bitmap, dx: Float, dy: Float, z: Float): org.json.JSONArray {
                fun box(t: String, r: android.graphics.Rect) = org.json.JSONArray(listOf(t, r.left / z + dx, r.top / z + dy, r.right / z + dx, r.bottom / z + dy))
                return org.json.JSONArray(com.google.android.gms.tasks.Tasks.await(client.process(com.google.mlkit.vision.common.InputImage.fromBitmap(b, 0))).textBlocks.flatMap { it.lines }.filter { it.boundingBox != null }
                    .map { l -> box(l.text, l.boundingBox!!).put(org.json.JSONArray(l.elements.filter { it.boundingBox != null }.map { box(it.text, it.boundingBox!!) })) })
            }
            val out = org.json.JSONObject().put("page", read(bmp, 0f, 0f, 1f)); val all = org.json.JSONArray()
            com.nicedevelopments.vomblatt.recognize.Overlay.bands(systems).forEachIndexed { i, b ->
                val l = b.left.toInt().coerceIn(0, bmp.width - 1); val r = b.right.toInt().coerceIn(l + 1, bmp.width)
                val t = b.top.toInt().coerceIn(0, bmp.height - 1); val bt = b.bottom.toInt().coerceIn(t + 1, bmp.height)
                if (r - l < 20 || bt - t < 8) return@forEachIndexed
                val zoom = (160f / (bt - t)).coerceIn(2f, 3.5f).let { z -> minOf(z, 4000f / (r - l)) }
                val big = android.graphics.Bitmap.createScaledBitmap(android.graphics.Bitmap.createBitmap(bmp, l, t, r - l, bt - t), ((r - l) * zoom).toInt(), ((bt - t) * zoom).toInt(), true)
                if (big.height < 32) { Log.i("Bench", "$name: Streifen $i nur ${big.height} px"); return@forEachIndexed }
                val q = SystemClock.elapsedRealtime(); val lines = read(big, l.toFloat(), t.toFloat(), zoom)
                all.put(org.json.JSONObject().put("s", i / 6).put("k", i % 6).put("h", bt - t).put("z", zoom).put("ms", SystemClock.elapsedRealtime() - q).put("lines", lines))
            }
            File(dir, "$name.json").writeText(out.put("bands", all).toString())
            Log.i("Bench", "$name ${systems.size} Systeme")
        }
        client.close()
    }

    /** Was kostet die Texterkennung je nach Bildgröße und Inhalt? (Wartezeit und Rechenzeit aller Kerne) */
    private fun ocr(f: File) {
        val page = android.graphics.BitmapFactory.decodeFile(f.absolutePath).let { android.graphics.Bitmap.createScaledBitmap(it, 1952, 2600, true) }
        val c = com.google.mlkit.vision.text.TextRecognition.getClient(com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS)
        fun read(name: String, b: android.graphics.Bitmap) {
            val w = ArrayList<Long>(); val p = ArrayList<Long>(); var chars = 0
            repeat(4) {
                val t = SystemClock.elapsedRealtime(); val q = android.os.Process.getElapsedCpuTime()
                chars = com.google.android.gms.tasks.Tasks.await(c.process(com.google.mlkit.vision.common.InputImage.fromBitmap(b, 0))).text.length
                w.add(SystemClock.elapsedRealtime() - t); p.add(android.os.Process.getElapsedCpuTime() - q)
            }
            Log.i("Bench", "%-26s %4d×%4d: %4d ms, alle Kerne %5d ms, %d Zeichen".format(name, b.width, b.height, w.sorted()[1], p.sorted()[1], chars))
        }
        fun cut(y: Int, h: Int, z: Float) = android.graphics.Bitmap.createBitmap(page, 0, y, page.width, h).let { android.graphics.Bitmap.createScaledBitmap(it, (it.width * z).toInt(), (it.height * z).toInt(), true) }
        fun white(w: Int, h: Int) = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(-1) }
        read("Seite", page); read("Seite halb", android.graphics.Bitmap.createScaledBitmap(page, 976, 1300, true))
        read("weiß", white(1952, 2600)); read("weiß", white(3900, 320)); read("weiß", white(500, 320))
        for (y in listOf(300, 700, 1100)) { read("Streifen 160 ×2", cut(y, 160, 2f)); read("Streifen 160 ×1", cut(y, 160, 1f)); read("Streifen 66 ×2", cut(y, 66, 2f)) }
        read("Streifen 480 ×2", cut(300, 480, 2f)); read("Streifen 960 ×2", cut(300, 960, 2f)); read("Seite ×2", cut(0, 2600, 2f))
        c.close()
    }
}
