package com.nicedevelopments.vomblatt.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import com.nicedevelopments.vomblatt.model.MusicXml
import com.nicedevelopments.vomblatt.model.Orn
import com.nicedevelopments.vomblatt.model.Score
import com.nicedevelopments.vomblatt.model.ScoreJson
import com.nicedevelopments.vomblatt.model.PedalMark
import com.nicedevelopments.vomblatt.model.PedalType
import com.nicedevelopments.vomblatt.recognize.Overlay
import org.json.JSONObject
import java.io.File
import kotlinx.coroutines.launch
import java.io.InputStream

data class PieceInfo(
    val id: String,
    val title: String,
    val created: Long,
    val measures: Int,
    val key: String,
    val time: String,
    /** Größe des Originalfotos, auf die sich die Notenpositionen beziehen. */
    val sourceW: Int,
    val sourceH: Int,
    val dir: File,
    /** Maßstab der Notiz-Ebene gegenüber dem Originalfoto. */
    val notesScale: Float = 1f,
) {
    /** Freigestellte Bleistift-Notizen (PNG mit Transparenz), falls vorhanden. */
    val notes: File get() = File(dir, "notes.png")
    /** Weißabgeglichenes Foto (Papier weiß, Wesentliches dunkel), falls vorhanden. */
    val clean: File get() = File(dir, "clean.jpg")
    val photo: File get() = File(dir, "photo.jpg")
    val thumb: File get() = File(dir, "thumb.jpg")
    /** Erkannte Notenzeilen und Notenköpfe im Foto (aus der Erkennung), für Zeitbalken und Markierung. */
    val layout: File get() = File(dir, "layout.json")
    val hasPhoto: Boolean get() = photo.exists()
}

/** Eine Datei konnte nicht als Noten gelesen werden. */
class ImportException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Erst vollständig daneben schreiben, dann umbenennen: ein Abbruch mittendrin hinterlässt nie eine halbe Datei. */
internal fun File.put(text: String) {
    val tmp = File(parentFile, "$name.tmp")
    tmp.writeText(text)
    if (!tmp.renameTo(this)) { delete(); if (!tmp.renameTo(this)) { writeText(text); tmp.delete() } }
}

/** Beim letzten Üben eingestellt: Tempo, stumme Stimmen, Klänge. */
data class PlayState(
    val tempo: Int?, val right: Boolean = true, val left: Boolean = true, val voice: Boolean = true,
    val sounds: com.nicedevelopments.vomblatt.model.Sounds = com.nicedevelopments.vomblatt.model.Sounds(),
    /** Stumme Stimmen eines mehrstimmigen Satzes. */
    val muted: Set<Int> = emptySet(),
    /** Feinstimmung in Cent. */
    val tuning: Int = 0,
    /** Handschriftliche Notizen in diesem Stück zeigen; null = wie in den Einstellungen. */
    val notes: Boolean? = null,
)

/** Ablage im App-Speicher: je Stück ein Ordner mit Foto, Original-MusicXML und bearbeiteter Fassung. */
class Library(context: Context) {
    private val root = File(context.filesDir, "pieces").apply { mkdirs() }

    // Speichern läuft der Reihe nach auf einem eigenen Faden und auch dann zu Ende, wenn das Stück schon geschlossen ist
    private val saver = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO.limitedParallelism(1))
    private val writing = Any()

    private val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
    // Mit welcher Einstellung „Mein Instrument“ ein Stück angelegt wurde: Der Nachtrag muss dieselbe nehmen, auch wenn sie inzwischen geändert ist
    private val mineOf = java.util.concurrent.ConcurrentHashMap<String, com.nicedevelopments.vomblatt.model.Shift>()

    fun saveLater(info: PieceInfo, score: Score, done: (PieceInfo) -> Unit = {}) {
        saver.launch {
            runCatching { synchronized(writing) { if (info.dir.exists()) saveScore(info, score) else null } }
                .onFailure { android.util.Log.e("VomBlatt", "Speichern", it) }
                .getOrNull()?.let { r -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { done(r) } }
        }
    }

    /** Löschen – nach allen noch ausstehenden Speicherungen dieser Stücke. */
    fun deleteLater(list: List<PieceInfo>, done: () -> Unit) {
        saver.launch {
            synchronized(writing) { list.forEach { runCatching { delete(it) } } }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { done() }
        }
    }

    /** Korrekturen verwerfen – nach allen noch ausstehenden Speicherungen. Der Titel bleibt, wie er in der Bibliothek steht. */
    fun resetLater(info: PieceInfo, done: (Score, PieceInfo) -> Unit) {
        saver.launch {
            runCatching {
                synchronized(writing) {
                    val title = readInfo(info.dir)?.title ?: info.title
                    resetEdits(info)
                    // auch die Angaben für die Liste (Tonart, Takte) zurücksetzen
                    loadScore(info).copy(title = title).let { it to saveScore(info, it) }
                }
            }.onFailure { android.util.Log.e("VomBlatt", "Zurücksetzen", it) }
                .getOrNull()?.let { (s, i) -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { done(s, i) } }
        }
    }

    fun playState(info: PieceInfo): PlayState = runCatching {
        val o = JSONObject(File(info.dir, "play.json").readText())
        fun sound(k: String) = com.nicedevelopments.vomblatt.model.Instrument.entries.firstOrNull { it.folder == o.optString(k) }
        val piano = com.nicedevelopments.vomblatt.model.Instrument.PIANO
        PlayState(
            if (o.has("tempo")) o.getInt("tempo") else null, o.optBoolean("right", true), o.optBoolean("left", true), o.optBoolean("voice", true),
            com.nicedevelopments.vomblatt.model.Sounds(sound("rightSound") ?: piano, sound("leftSound") ?: piano, sound("voiceSound") ?: piano, sound("band"), o.optBoolean("bandFull"),
                o.optJSONObject("parts")?.let { p -> p.keys().asSequence().mapNotNull { k -> com.nicedevelopments.vomblatt.model.Instrument.entries.firstOrNull { it.folder == p.optString(k) }?.let { i -> k.toInt() to i } }.toMap() } ?: emptyMap(),
                o.optJSONArray("lower")?.let { a -> (0 until a.length()).map { a.getInt(it) }.toSet() } ?: emptySet()),
            o.optJSONArray("muted")?.let { a -> (0 until a.length()).map { a.getInt(it) }.toSet() } ?: emptySet(),
            o.optInt("tuning").coerceIn(-com.nicedevelopments.vomblatt.model.Sounds.MAX_TUNING, com.nicedevelopments.vomblatt.model.Sounds.MAX_TUNING),
            if (o.has("notes")) o.optBoolean("notes", true) else null,
        )
    }.getOrDefault(PlayState(null))

    fun savePlayState(info: PieceInfo, st: PlayState) {
        saver.launch {
            if (info.dir.exists()) runCatching {
                File(info.dir, "play.json").put(JSONObject().apply { st.tempo?.let { put("tempo", it) }; put("right", st.right); put("left", st.left); put("voice", st.voice)
                    val s = st.sounds
                    put("rightSound", s.right.folder); put("leftSound", s.left.folder); put("voiceSound", s.voice.folder); s.band?.let { put("band", it.folder) }; put("bandFull", s.bandFull)
                    if (s.parts.isNotEmpty()) put("parts", JSONObject().apply { for ((k, i) in s.parts) put("$k", i.folder) })
                    if (s.lower.isNotEmpty()) put("lower", org.json.JSONArray(s.lower.toList()))
                    if (st.tuning != 0) put("tuning", st.tuning)
                    st.notes?.let { put("notes", it) }
                    if (st.muted.isNotEmpty()) put("muted", org.json.JSONArray(st.muted.toList()))
                }.toString())
            }
        }
    }

    fun list(): List<PieceInfo> = root.listFiles()?.mapNotNull { readInfo(it) }?.sortedByDescending { it.created } ?: emptyList()

    fun get(id: String): PieceInfo? = readInfo(File(root, id))

    private fun readInfo(dir: File): PieceInfo? {
        val f = File(dir, "meta.json")
        if (!f.exists()) return null
        return runCatching {
            val o = JSONObject(f.readText())
            PieceInfo(
                id = dir.name, title = o.getString("title"), created = o.getLong("created"),
                measures = o.optInt("measures"), key = o.optString("key"), time = o.optString("time"),
                sourceW = o.optInt("sourceW"), sourceH = o.optInt("sourceH"), dir = dir,
                notesScale = o.optDouble("notesScale", 1.0).toFloat(),
            )
        }.getOrNull()
    }

    /** Das Stück, wie es gespeichert ist – ohne auf die Texterkennung zu warten (siehe [readTextLater]). */
    fun loadScore(info: PieceInfo): Score = com.nicedevelopments.vomblatt.model.PhotoMarks.withoutVoltaDigits(checkOrnamentsLater(info, loadStored(info))).also { keyLater(info, it) }

    /** Ältere Stücke: Tonart in meta.json nachziehen (seit 29.11. auch Moll – „a-Moll“ statt „C-Dur“). */
    private fun keyLater(info: PieceInfo, score: Score) {
        if (info.key == score.keyName) return
        runCatching {
            val f = File(info.dir, "meta.json")
            f.put(JSONObject(f.readText()).put("key", score.keyName).toString())
        }.onFailure { android.util.Log.w("VomBlatt", "Tonart nachziehen", it) }
    }

    /** Stücke aus älteren Fassungen: einmalig Zeichen aus Bleistift verwerfen ([dropPencilOrnaments]). */
    private fun checkOrnamentsLater(info: PieceInfo, score: Score): Score {
        val metaFile = File(info.dir, "meta.json")
        val meta = runCatching { JSONObject(metaFile.readText()) }.getOrNull() ?: return score
        if (meta.optInt("ornCheck") >= 1) return pairLater(info, score, meta, metaFile)
        val notes = File(info.dir, "notes.png")
        val result = if (notes.exists() && info.layout.exists()) runCatching {
            val systems = Overlay.parse(info.layout.readText()).systems()
            com.nicedevelopments.vomblatt.model.PhotoMarks.rebaseFingers(dropPencilOrnaments(score, notes, info.notesScale, systems), systems)
        }.onFailure { android.util.Log.w("VomBlatt", "Zeichen prüfen", it) }.getOrNull() ?: score else score
        meta.put("ornCheck", 1)
        metaFile.put(meta.toString())
        if (result !== score) File(info.dir, "score.json").put(ScoreJson.write(result))
        return result
    }

    /**
     * Bis 0.1.29 lagen bei Chorsätzen auf zwei Systemen die Noten des unteren im Foto auf den Köpfen des oberen ([SystemGeom.paired]):
     * einmalig nachholen. Töne und Korrekturen bleiben, nur die Lage im Foto ändert sich.
     */
    private fun pairLater(info: PieceInfo, score: Score, meta: JSONObject, metaFile: File): Score {
        if (meta.optInt("pairCheck") >= 2) return score
        val source = File(info.dir, "source.musicxml")
        val result = if (!info.layout.exists() || !source.exists() || score.ensemble != null) score else runCatching {
            val ov = Overlay.parse(info.layout.readText())
            val raw = source.inputStream().use { MusicXml.parse(it, info.title) }
            val systems = com.nicedevelopments.vomblatt.model.SystemGeom.paired(raw, ov.systems()).first
            if (systems.size == ov.systems().size) score else {
                val at = com.nicedevelopments.vomblatt.model.HeadMatch.place(raw, ov.notes, systems, rest = snapToHeads(raw, ov.notes, info.sourceW))
                    .measures.flatMap { it.chords }.associateBy { it.id }
                fun moved(sc: Score) = sc.copy(measures = sc.measures.map { m ->
                    m.copy(chords = m.chords.map { c ->
                        val o = at[c.id]?.takeIf { it.staff == c.staff && it.notes.size == c.notes.size } ?: return@map c
                        c.copy(notes = c.notes.mapIndexed { i, n -> n.copy(imgX = o.notes[i].imgX, imgY = o.notes[i].imgY) })
                    })
                })
                // auch der Stand vor den Korrekturen, sonst gälte das Stück als geändert und käme beim Verwerfen falsch zurück
                val f = File(info.dir, RECOGNIZED)
                if (f.exists()) runCatching { f.put(ScoreJson.write(moved(ScoreJson.read(f.readText())))) }
                moved(score)
            }
        }.onFailure { android.util.Log.w("VomBlatt", "Lage im Foto nachholen", it) }.getOrDefault(score)
        metaFile.put(meta.put("pairCheck", 2).toString())
        if (result !== score) File(info.dir, "score.json").put(ScoreJson.write(result))
        return result
    }

    private fun loadStored(info: PieceInfo): Score {
        val source = File(info.dir, "source.musicxml")
        // Bearbeitete Fassung; ist sie beschädigt, der Stand nach der Erkennung, zuletzt das rohe Erkennungsergebnis
        for (name in listOf("score.json", RECOGNIZED)) {
            val f = File(info.dir, name)
            if (!f.exists()) continue
            val text = f.readText()
            val saved = runCatching { ScoreJson.read(text) }.onFailure { android.util.Log.e("VomBlatt", "$name nicht lesbar", it) }.getOrNull() ?: continue
            if (name == RECOGNIZED && File(info.dir, "score.json").exists()) File(info.dir, "score.json").renameTo(File(info.dir, "score.defekt.json"))
            if (ScoreJson.version(text) >= ScoreJson.VERSION) return saved
            // Gespeichert mit älterer App: vor 3 fehlen Zeichen (aus dem Erkennungsergebnis nachtragen), vor 4 die Auftakte,
            // vor 5 der Liedtext (nur aus MusicXML-Dateien; bei Fotos liest ihn [readTextLater])
            val upgraded = runCatching {
                if (ScoreJson.version(text) >= 3 || !source.exists()) saved
                else com.nicedevelopments.vomblatt.model.ScoreEdit.upgradeFrom(saved, source.inputStream().use { MusicXml.parse(it, info.title) })
            }.getOrElse { saved }.let { com.nicedevelopments.vomblatt.model.Upbeat.mark(it) }.let { sc ->
                if (sc.lyrics.isNotEmpty() || !source.exists()) sc
                else runCatching { sc.copy(lyrics = source.inputStream().use { MusicXml.parse(it, info.title) }.lyrics) }.getOrDefault(sc)
            }.let { sc ->
                // vor 6: Das Orgelpedal stand als Stimme über dem Klavier
                if (sc.below != null || sc.ensemble != null || ScoreJson.version(text) >= 6 || !source.exists() || sc.staves.none { it >= 2 }) sc
                else runCatching { sc.copy(below = source.inputStream().use { MusicXml.parse(it, info.title) }.below) }.getOrDefault(sc)
            }
            File(info.dir, "score.json").put(ScoreJson.write(upgraded))
            return upgraded
        }
        return source.inputStream().use { MusicXml.parse(it, info.title) }
    }

    fun saveScore(info: PieceInfo, score: Score): PieceInfo {
        val edited = File(info.dir, "score.json")
        // Stand vor der ersten Korrektur festhalten (ältere Stücke): „Korrekturen verwerfen“ kehrt dorthin zurück
        val recognized = File(info.dir, RECOGNIZED)
        if (!recognized.exists() && edited.exists()) edited.copyTo(recognized)
        edited.put(ScoreJson.write(score))
        return writeMeta(info.dir, score, info.created, info.sourceW, info.sourceH)
    }

    /** Gibt es an [score] etwas zu verwerfen? Der Titel zählt nicht, er bleibt beim Verwerfen stehen. */
    fun edited(info: PieceInfo, score: Score): Boolean {
        val f = File(info.dir, RECOGNIZED)
        if (!f.exists()) return File(info.dir, "score.json").exists()
        return runCatching { com.nicedevelopments.vomblatt.model.PhotoMarks.withoutVoltaDigits(ScoreJson.read(f.readText())).copy(title = score.title) != score }.getOrDefault(true)
    }

    fun rename(info: PieceInfo, title: String): PieceInfo {
        val s = loadScore(info).copy(title = title)
        return saveScore(info, s)
    }

    /** Zurück zum Erkennungsergebnis, alle Korrekturen verwerfen. */
    fun resetEdits(info: PieceInfo) {
        // Erkennungsergebnis samt Nachbearbeitung (Fingersätze, Akkordsymbole, Pedal, Tempo …) – nicht nur homrs MusicXML
        val recognized = File(info.dir, RECOGNIZED)
        if (recognized.exists()) {
            recognized.copyTo(File(info.dir, "score.json"), overwrite = true)
            // Stand aus einer Fassung ohne Liedtext: ihn beim nächsten Öffnen noch einmal lesen
            val meta = File(info.dir, "meta.json")
            runCatching { JSONObject(meta.readText()).let { if (it.optInt("textReadV") > 2) meta.put(it.put("textReadV", 2).toString()) } }
            return
        }
        File(info.dir, "score.json").delete()
        // Akkordsymbole und Anweisungen beim nächsten Öffnen erneut aus dem Foto lesen
        val metaFile = File(info.dir, "meta.json")
        runCatching { JSONObject(metaFile.readText()).apply { remove("textRead"); remove("textReadV"); remove("ornCheck") }.let { metaFile.put(it.toString()) } }
    }

    fun delete(info: PieceInfo) { info.dir.deleteRecursively() }

    /**
     * Legt ein neues Stück an. [photo] ist das Originalfoto (optional), [musicXml] das Erkennungsergebnis
     * oder eine importierte Datei.
     */
    fun create(
        musicXml: String, photo: File?, fallbackTitle: String, tempo: Int? = null,
        overlayJson: String? = null, pedalsJson: String? = null,
        hairpinsJson: String? = null, text: List<com.nicedevelopments.vomblatt.model.OcrText> = emptyList(),
        notesPng: File? = null, notesScale: Float = 1f,
    ): PieceInfo {
        // erst lesen, dann anlegen: eine unlesbare Datei darf keinen leeren Ordner hinterlassen
        val parsed = musicXml.byteInputStream().use { MusicXml.parse(it, fallbackTitle) }
        if (parsed.measures.none { it.chords.isNotEmpty() }) throw ImportException("keine Noten")
        val id = "p" + System.currentTimeMillis().toString(36)
        val dir = File(root, id).apply { mkdirs() }
        // Speicher voll, Foto nicht lesbar …: keinen halben Ordner zurücklassen, den die Bibliothek nie zeigt
        try { return fill(dir, parsed, musicXml, photo, tempo, overlayJson, pedalsJson, hairpinsJson, text, notesPng, notesScale) }
        catch (e: Throwable) { dir.deleteRecursively(); throw e }
    }

    private fun fill(
        dir: File, parsed: Score, musicXml: String, photo: File?, tempo: Int?, overlayJson: String?, pedalsJson: String?, hairpinsJson: String?,
        text: List<com.nicedevelopments.vomblatt.model.OcrText>, notesPng: File?, notesScale: Float,
    ): PieceInfo {
        File(dir, "source.musicxml").writeText(musicXml)
        var w = 0; var h = 0
        var photoBmp: Bitmap? = null
        var photoSaved: java.util.concurrent.FutureTask<Unit>? = null
        if (photo != null && photo.exists()) {
            val bmp = decodePhoto(photo, 2400)
            photoBmp = bmp
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(photo.absolutePath, o)
            val rotated = exifRotation(photo) % 180 != 0
            w = if (rotated) o.outHeight else o.outWidth
            h = if (rotated) o.outWidth else o.outHeight
            // nebenher packen, während unten die Noten zusammengesetzt werden
            photoSaved = java.util.concurrent.FutureTask {
                File(dir, "photo.jpg").outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                val t = Bitmap.createScaledBitmap(bmp, 240, (240f * bmp.height / bmp.width).toInt(), true)
                File(dir, "thumb.jpg").outputStream().use { t.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                Unit
            }.also { kotlin.concurrent.thread { it.run() } }
        }
        if (overlayJson != null && w > 0) File(dir, "layout.json").writeText(overlayJson)
        val mine = com.nicedevelopments.vomblatt.model.Shift.parse(prefs.getString("myShift", null))
        mine?.let { mineOf[dir.name] = it }
        val score = assemble(parsed, w, tempo, overlayJson, pedalsJson, hairpinsJson, text, notesPng, notesScale, photoBmp, mine)
        val withNotes = w > 0 && keepNotes(dir, notesPng)
        val info = writeMeta(dir, score, System.currentTimeMillis(), w, h, textRead = overlayJson != null && w > 0, notesScale = if (withNotes) notesScale else null)
        // Ausgangsstand für „Korrekturen verwerfen“
        File(dir, RECOGNIZED).writeText(ScoreJson.write(score))
        photoSaved?.get()
        return if (score !== parsed) saveScore(info, score) else info
    }

    /** Alles, was außer homrs MusicXML vom Blatt gelesen wurde, in die Noten einsetzen; [w]: Breite des Fotos (0 = keins). */
    private fun assemble(
        parsed: Score, w: Int, tempo: Int?, overlayJson: String?, pedalsJson: String?, hairpinsJson: String?,
        text: List<com.nicedevelopments.vomblatt.model.OcrText>, notesPng: File?, notesScale: Float, photoBmp: Bitmap? = null,
        mine: com.nicedevelopments.vomblatt.model.Shift? = null,
    ): Score {
        var score = parsed
        if (tempo != null) score = score.copy(tempo = tempo)
        if (score.grand) return score        // Blatt mit eigener Beschreibung: alles steht schon an seiner Stelle
        val ov = overlayJson?.takeIf { w > 0 }?.let { j -> runCatching { Overlay.parse(j) }.getOrNull() } ?: return score
        val (systems, newIndex) = com.nicedevelopments.vomblatt.model.SystemGeom.paired(score, ov.systems())
        score = com.nicedevelopments.vomblatt.model.HeadMatch.place(score, ov.notes, systems, rest = snapToHeads(score, ov.notes, w))
        if (pedalsJson != null) {
            val marks = pedalsToMarks(score, withoutDenied(pedalsJson, text), ov.staffBoxes, w)
            if (marks.isNotEmpty()) score = score.copy(pedals = marks)
            // homr liest die gedruckten Pedalzacken (^) unter dem Bass gern als Marcato der Bassnote
            score = dropPedalMarcato(score, marks)
        }
        // Streifen um die Systeme vergrößert nachlesen – findet einzelne Akkordbuchstaben zuverlässiger
        val allText = if (text.isNotEmpty()) text.map { if (SED.matches(it.text.trim())) it.copy(text = it.text.trim().substringBefore(" ") + " Ped.") else it } else photoBmp?.let { bmp ->
            runCatching { com.nicedevelopments.vomblatt.recognize.TitleReader.let { r -> r.linesWithBands(bmp, w.toFloat() / bmp.width, Overlay.bands(ov.systems())).let { it + r.lyrics(bmp, w.toFloat() / bmp.width, ov.systems(), it) } } }
                .onFailure { android.util.Log.w("VomBlatt", "Text", it) }.getOrNull()
        } ?: text
        score = com.nicedevelopments.vomblatt.model.PhotoMarks.place(score, allText, parseHairpins(hairpinsJson).map { p -> newIndex.getOrNull(p.system)?.let { p.copy(system = it) } ?: p }, systems, hasSheetTempo = tempo != null)
        score = com.nicedevelopments.vomblatt.model.PartNames.assume(score, allText, systems, mine)
        // Bögen, die homr aus Bleistiftkreisen gelesen hat (dort liegt Notiz-Tinte), sind kein Druck
        if (notesPng != null && notesPng.exists()) runCatching {
            score = dropPencilOrnaments(dropPencilSlurs(score, notesPng, notesScale, systems), notesPng, notesScale, systems)
        }.onFailure { android.util.Log.w("VomBlatt", "Bögen prüfen", it) }
        return score
    }

    /** Notiz-Ebene und aufgehelltes Foto in den Ordner des Stücks übernehmen. */
    private fun keepNotes(dir: File, notesPng: File?): Boolean {
        if (notesPng == null || !notesPng.exists()) return false
        notesPng.copyTo(File(dir, "notes.png"), overwrite = true)
        notesPng.delete()
        val clean = File(notesPng.absolutePath.removeSuffix(".png") + ".clean.jpg")
        if (clean.exists()) { clean.copyTo(File(dir, "clean.jpg"), overwrite = true); clean.delete() }
        return true
    }

    /** Fingersätze und Notizen, die nach dem Öffnen dazukamen: Stand davor und danach (siehe [com.nicedevelopments.vomblatt.model.LateMarks]). */
    class Completed(val info: PieceInfo, val early: Score, val full: Score, private val whole: Boolean = false) {
        /** Der Nachtrag, in den Stand [now] übernommen. Ist seither nichts geändert ([whole]), gilt die nachgelesene Fassung ganz. */
        fun into(now: Score): Score = if (whole && now == early) full else com.nicedevelopments.vomblatt.model.LateMarks.merge(early, full, now)
    }

    /** Der letzte Nachtrag – ein gerade offenes Stück übernimmt ihn in seinen eigenen Stand. */
    val completed = kotlinx.coroutines.flow.MutableStateFlow<Completed?>(null)

    /** Trägt [Recognition.later] in das schon angelegte Stück nach, sobald es gelesen ist; Korrekturen bleiben. */
    fun completeLater(info: PieceInfo, r: com.nicedevelopments.vomblatt.recognize.Recognition) {
        val later = r.later ?: return
        saver.launch {
            val l = later.await() ?: return@launch
            android.util.Log.d("VomBlatt", "Nachtrag: ${l.fingers.size} Ziffern, Notizen ${l.notesPng != null}")
            runCatching { synchronized(writing) { if (info.dir.exists()) complete(info, r, l) else null } }
                .onFailure { android.util.Log.e("VomBlatt", "Nachtrag", it) }.getOrNull()?.let { completed.value = it }
        }
    }

    private fun complete(info: PieceInfo, r: com.nicedevelopments.vomblatt.recognize.Recognition, l: com.nicedevelopments.vomblatt.recognize.Recognition.Later): Completed {
        val recognized = File(info.dir, RECOGNIZED)
        val early = ScoreJson.read(recognized.readText())
        val parsed = r.musicXml.byteInputStream().use { MusicXml.parse(it, early.title) }
        val full = assemble(parsed, info.sourceW, r.tempo, r.overlayJson, r.pedalsJson, r.hairpinsJson, l.printed(r.text), l.notesPng, l.notesScale, mine = mineOf.remove(info.id)).copy(title = early.title)
        val withNotes = keepNotes(info.dir, l.notesPng)
        recognized.put(ScoreJson.write(full))
        val now = loadStored(info)
        val merged = com.nicedevelopments.vomblatt.model.LateMarks.merge(early, full, now)
        if (merged !== now) File(info.dir, "score.json").put(ScoreJson.write(merged))
        return Completed(writeMeta(info.dir, merged, info.created, info.sourceW, info.sourceH, notesScale = if (withNotes) l.notesScale else null), early, full)
    }

    /** Marcato/Keil an Bassakkorden, die genau auf einer gedruckten Pedalstelle stehen, ist eine falsch gelesene Pedalzacke. */
    private fun dropPedalMarcato(score: Score, marks: List<PedalMark>): Score {
        if (marks.isEmpty()) return score
        val at = marks.map { it.measure to it.tick }.toSet()
        var hit = false
        val ms = score.measures.mapIndexed { mi, m ->
            m.copy(chords = m.chords.map { c ->
                val wrong = setOf(com.nicedevelopments.vomblatt.model.Orn.MARCATO, com.nicedevelopments.vomblatt.model.Orn.STACCATISSIMO)
                // (Staccatissimo liest der Parser als staccato, strong-accent als accent + Marcato)
                if (c.staff == 1 && (c.orn.any { it in wrong } || c.staccato || c.accent) && (mi to c.start) in at) {
                    hit = true; c.copy(orn = c.orn - wrong, staccato = false, accent = false)
                } else c
            })
        }
        return if (hit) score.copy(measures = ms) else score
    }

    /**
     * Bögen, unter/über denen im Foto Bleistift liegt (Notiz-Ebene), stammen von Bleistiftkreisen: entfernen.
     * Prüfbereich: waagrecht zwischen den beiden Noten, senkrecht bis 3 Linienabstände über/unter ihnen.
     */
    private fun dropPencilSlurs(score: Score, notesPng: File, scale: Float, systems: List<com.nicedevelopments.vomblatt.model.SystemGeom>): Score {
        if (score.slurs.isEmpty() || systems.isEmpty()) return score
        val bmp = BitmapFactory.decodeFile(notesPng.absolutePath) ?: return score
        try {
            val ls = systems.map { it.ls }.sorted()[systems.size / 2]
            val byId = score.measures.flatMap { it.chords }.associateBy { it.id }
            fun pos(id: Long): Pair<Float, Float>? {
                val ns = byId[id]?.notes?.filter { it.imgX != null && it.imgY != null } ?: return null
                if (ns.isEmpty()) return null
                return ns.map { it.imgX!! }.average().toFloat() to ns.map { it.imgY!! }.average().toFloat()
            }
            fun row(y: Float) = systems.indices.minBy { i -> val g = systems[i]; if (y in g.top0..g.bot1) 0f else minOf(kotlin.math.abs(y - g.top0), kotlin.math.abs(y - g.bot1)) }
            val keep = score.slurs.filter { sl ->
                val a = pos(sl.from) ?: return@filter true
                val b = pos(sl.to) ?: return@filter true
                // Bogen in die nächste Zeile (Gideon, Waldpolka T. 6 → 7): Zwischen den beiden Noten liegt das halbe Blatt, Tinte dort sagt
                // nichts – und die Seite eines Bleistiftkreises liest homr nie als Bogen über zwei Zeilen
                if (row(a.second) != row(b.second)) return@filter true
                // (bis 1,5 Linienabstände über die Notenköpfe hinaus: ein Kreis um die Zielnote liegt oft daneben)
                val x0 = ((minOf(a.first, b.first) - 1.5f * ls) * scale).toInt().coerceIn(0, bmp.width - 1)
                val x1 = ((maxOf(a.first, b.first) + 1.5f * ls) * scale).toInt().coerceIn(x0 + 1, bmp.width)
                val y0 = ((minOf(a.second, b.second) - 3 * ls) * scale).toInt().coerceIn(0, bmp.height - 1)
                val y1 = ((maxOf(a.second, b.second) + 3 * ls) * scale).toInt().coerceIn(y0 + 1, bmp.height)
                val px = IntArray((x1 - x0) * (y1 - y0))
                bmp.getPixels(px, 0, x1 - x0, x0, y0, x1 - x0, y1 - y0)
                // Notiz-Tinte am Bogen (mehr als ein kurzes Strichstück): dann stammt er vom Bleistift – homr liest die
                // Seite eines Kreises gern als Bogen zwischen zwei Nachbarnoten
                var ink = 0
                for (v in px) if ((v ushr 24) > 40 && v and 0xFFFFFF != 0) ink++ // rein schwarz = Druck
                ink < 2f * ls * scale
            }
            return if (keep.size == score.slurs.size) score else score.copy(slurs = keep)
        } finally { bmp.recycle() }
    }

    /**
     * Zeichen über/unter der Note (Fermate, Triller, Mordent, Doppelschlag), die homr aus Bleistift gelesen hat: liegt
     * genau dort, wo das Zeichen stünde (über dem oberen bzw. unter dem unteren System an der Note), Notiz-Tinte, ist es
     * kein Druck – gedruckte Fermaten kommen nie in die Notiz-Ebene. Gideon 18.11.: ein Bleistiftkreis um eine
     * Fingersatz-3 wurde zur Fermate und hielt die Note beim Abspielen sinnlos an (Harmony T. 4).
     */
    private fun dropPencilOrnaments(score: Score, notesPng: File, scale: Float, systems: List<com.nicedevelopments.vomblatt.model.SystemGeom>): Score {
        val marks = setOf(Orn.FERMATA, Orn.TRILL, Orn.PRALL, Orn.MORDENT, Orn.TURN, Orn.TURN_INV)
        if (systems.isEmpty() || score.measures.none { m -> m.chords.any { c -> c.orn.any { it in marks } } }) return score
        val bmp = BitmapFactory.decodeFile(notesPng.absolutePath) ?: return score
        try {
            var dropped = 0
            val out = score.copy(measures = score.measures.map { m ->
                m.copy(chords = m.chords.map { c ->
                    if (c.orn.none { it in marks }) return@map c
                    val ns = c.notes.filter { it.imgX != null && it.imgY != null }
                    if (ns.isEmpty()) return@map c
                    val cx = ns.map { it.imgX!! }.average().toFloat()
                    val cy = ns.map { it.imgY!! }.average().toFloat()
                    val g = systems.minByOrNull { s -> if (cy in s.top0 - 6 * s.ls..s.bot1 + 6 * s.ls) 0f else minOf(kotlin.math.abs(cy - s.top0), kotlin.math.abs(cy - s.bot1)) } ?: return@map c
                    val sh = g.shiftAt(cx)
                    val (ya, yb) = if (c.staff == 0) (g.top0 + sh - 4.5f * g.ls) to (g.top0 + sh + 0.3f * g.ls)
                        else (g.bot1 + sh - 0.3f * g.ls) to (g.bot1 + sh + 4.5f * g.ls)
                    val x0 = ((cx - 1.5f * g.ls) * scale).toInt().coerceIn(0, bmp.width - 1)
                    val x1 = ((cx + 1.5f * g.ls) * scale).toInt().coerceIn(x0 + 1, bmp.width)
                    val y0 = (ya * scale).toInt().coerceIn(0, bmp.height - 1)
                    val y1 = (yb * scale).toInt().coerceIn(y0 + 1, bmp.height)
                    val px = IntArray((x1 - x0) * (y1 - y0))
                    bmp.getPixels(px, 0, x1 - x0, x0, y0, x1 - x0, y1 - y0)
                    var ink = 0
                    for (v in px) if ((v ushr 24) > 40 && v and 0xFFFFFF != 0) ink++ // rein schwarz = Druck
                    if (ink < 2f * g.ls * scale) c else { dropped++; c.copy(orn = c.orn - marks) }
                })
            })
            if (dropped > 0) android.util.Log.d("VomBlatt", "Zeichen aus Bleistift verworfen: $dropped")
            return if (dropped == 0) score else out
        } finally { bmp.recycle() }
    }

    /** Notierte Stelle zum Zeichen ✽ bei [x]: auf einer Notenspalte, sonst zwischen den Nachbarn (rechts der letzten: bis zum Taktende). */
    private fun releaseAt(score: Score, anchors: List<List<Float>>, x: Float, width: Int): Pair<Int, Int>? {
        val near = width * 0.006f
        val left = anchors.filter { it[2] <= x + near }.maxWithOrNull(compareBy({ it[2] }, { it[1] })) ?: return null
        val mi = left[0].toInt(); val at = left[1].toInt()
        if (x - left[2] < near * 2) return mi to at
        val right = anchors.filter { it[2] > x + near }.minByOrNull { it[2] }
        val len = score.measures[mi].length
        // Taktstrich ohne eigene Lage: Der nächste Takt beginnt mit seiner ersten Note, das Zeichen davor gehört noch in diesen Takt
        val end = if (right != null && right[0].toInt() == mi) right[1].toInt() else len
        val span = if (right != null) right[2] - left[2] else width * 0.1f
        val beat = com.nicedevelopments.vomblatt.model.TPQ / 2
        val raw = at + (end - at) * ((x - left[2]) / span).coerceIn(0f, 1f)
        return mi to (Math.round(raw / beat) * beat).coerceIn(minOf(at + beat, end), end).let { if (it >= len) len - beat / 2 else it }
    }

    /** geschwungenes „Ped.“ hinter „Sans“ o. Ä., von ML Kit als „Sed.“ gelesen */
    private val SED = Regex("(?i)(senza|sans|ohne|without) [^p]ed\\.?")

    /** „Sans Ped.“, „senza Ped.“: Das Zeichen darin heißt gerade nicht treten; die Anweisung selbst kommt als Wort ins Notenbild. */
    internal fun withoutDenied(json: String, text: List<com.nicedevelopments.vomblatt.model.OcrText>): String {
        val no = text.filter { com.nicedevelopments.vomblatt.model.WordKind.of(it.text) == com.nicedevelopments.vomblatt.model.WordKind.SENZA_PED }
        val a = runCatching { org.json.JSONArray(json) }.getOrNull() ?: return json
        if (no.isEmpty()) return json
        return org.json.JSONArray((0 until a.length()).map { a.getJSONObject(it) }.filterNot { e ->
            val x = e.getDouble("x").toFloat(); val y = e.getDouble("y").toFloat()
            e.optBoolean("sign") && no.any { x in it.l..it.r + (it.b - it.t) && y in it.t - (it.b - it.t)..it.b + (it.b - it.t) }
        }).toString()
    }

    /**
     * Pedalstellen aus dem Foto Takten und Schlägen zuordnen: jede Stelle rückt auf den Notenanfang
     * im selben Klaviersystem, der ihr waagrecht am nächsten liegt (Zacken stehen unter der neuen Note).
     */
    private fun pedalsToMarks(score: Score, json: String, boxes: List<android.graphics.RectF>, width: Int): List<PedalMark> {
        val arr = runCatching { org.json.JSONArray(json) }.getOrNull() ?: return emptyList()
        val margin = width * 0.02f
        // Anker: (Takt, Tick, x, y) aller Notenanfänge mit Fotoposition
        val anchors = score.measures.flatMapIndexed { mi, m ->
            m.chords.filter { c -> c.notes.any { it.imgX != null } }.groupBy { it.start }.map { (start, cs) ->
                val ns = cs.flatMap { it.notes }.filter { it.imgX != null && it.imgY != null }
                listOf(mi.toFloat(), start.toFloat(), ns.minOf { it.imgX!! }, ns.map { it.imgY!! }.average().toFloat())
            }
        }
        val marks = mutableListOf<PedalMark>()
        for (i in 0 until arr.length()) {
            val e = arr.getJSONObject(i)
            val x = e.getDouble("x").toFloat()
            val sys = e.optInt("system", -1)
            val box = boxes.getOrNull(sys)
            val inSystem = anchors.filter { a -> box == null || (a[3] >= box.top - margin && a[3] <= box.bottom + margin) }
            val best = inSystem.minByOrNull { kotlin.math.abs(it[2] - x) } ?: continue
            val type = when (e.getString("type")) { "down" -> PedalType.DOWN; "change" -> PedalType.CHANGE; else -> PedalType.UP }
            var mi = best[0].toInt(); var tick = best[1].toInt()
            val sign = e.optBoolean("sign")
            if (sign && type == PedalType.UP) {
                // ✽ steht genau dort, wo das Pedal hochgeht: zwischen zwei Notenspalten nach der Zeit dazwischen
                releaseAt(score, inSystem, x, width)?.let { (m, t) -> mi = m; tick = t }
                marks.add(PedalMark(mi, tick, type, true))
                continue
            }
            // „Lösen“ rechts vom letzten Ton eines Takts: am Taktende (= Anfang des nächsten Takts)
            if (type == PedalType.UP && x > best[2] + width * 0.01f && inSystem.none { it[0].toInt() == mi && it[2] > best[2] }) {
                if (mi + 1 < score.measures.size) { mi += 1; tick = 0 } else tick = score.measures[mi].length // Schluss des Stücks
            }
            marks.add(PedalMark(mi, tick, type, sign))
        }
        // Doppelte Stellen zusammenfassen, sortieren, und Wechsel ohne vorheriges Treten zu „Treten“ machen
        // an derselben Stelle zählt nur eine Pedalstelle: Treten/Wechseln geht vor Lösen (sonst Zacke + Endstrich übereinander)
        val sorted = marks.distinctBy { Triple(it.measure, it.tick, it.type) }
            .filter { m -> m.type != PedalType.UP || marks.none { o -> o.measure == m.measure && o.tick == m.tick && o.type != PedalType.UP } }
            .sortedWith(compareBy({ it.measure }, { it.tick }))
        var down = false
        return sorted.map { m ->
            // zweimal „Ped.“ ohne ✽ dazwischen heißt: wechseln
            val fixed = if (m.type == PedalType.CHANGE && !down) m.copy(type = PedalType.DOWN) else if (m.sign && down && m.type == PedalType.DOWN) m.copy(type = PedalType.CHANGE) else m
            down = fixed.type != PedalType.UP
            fixed
        }
    }

    /**
     * homr schätzt Notenpositionen nur grob (aus der Aufmerksamkeit des Modells). Die Segmentierung
     * kennt die Notenköpfe genau – jede Note wird auf den nächstgelegenen passenden Kopf gezogen.
     */
    private fun snapToHeads(score: Score, heads: FloatArray, width: Int): Score {
        if (heads.isEmpty()) return score
        val maxDx = width * 0.05f
        val maxDy = width * 0.012f
        fun snap(x: Float, y: Float): Pair<Float, Float> {
            var best = -1; var bestD = Float.MAX_VALUE
            var i = 0
            while (i < heads.size) {
                val dx = kotlin.math.abs(heads[i] - x); val dy = kotlin.math.abs(heads[i + 1] - y)
                if (dx <= maxDx && dy <= maxDy) {
                    val d = dx + 3 * dy
                    if (d < bestD) { bestD = d; best = i }
                }
                i += 2
            }
            return if (best >= 0) heads[best] to heads[best + 1] else x to y
        }
        return score.copy(measures = score.measures.map { m ->
            m.copy(chords = m.chords.map { c ->
                c.copy(notes = c.notes.map { n ->
                    if (n.imgX == null || n.imgY == null) n
                    else snap(n.imgX, n.imgY).let { (x, y) -> n.copy(imgX = x, imgY = y) }
                })
            })
        })
    }

    /** MusicXML-Datei anlegen, auch gepackt (.mxl). [name] = Dateiname, Titel für Stücke ohne eigenen. */
    fun importStream(input: InputStream, name: String): PieceInfo = try {
        create(readMusicXml(input.readBytes()), null, name.substringAfterLast('/').substringBeforeLast('.').replace('_', ' ').trim().ifEmpty { "MusicXML" })
    } catch (e: ImportException) { throw e } catch (e: Exception) { throw ImportException("nicht lesbar", e) }

    // ------------------------------------------------------------------ Sicherung

    /** Ganze Bibliothek als ZIP: je Stück sein Ordner. */
    fun backup(out: java.io.OutputStream): Int = synchronized(writing) {
        var n = 0
        java.util.zip.ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(java.util.zip.ZipEntry(BACKUP_MARK)); zip.write("1".toByteArray()); zip.closeEntry()
            for (p in list()) {
                for (f in p.dir.listFiles().orEmpty().filter { it.isFile && !it.name.endsWith(".tmp") }) {
                    zip.putNextEntry(java.util.zip.ZipEntry("${p.id}/${f.name}"))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
                n++
            }
        }
        n
    }

    /** Sicherung einspielen: fehlende Stücke kommen dazu, vorhandene bleiben unverändert. Liefert die Zahl der neuen. */
    fun restore(input: InputStream): Int {
        val tmp = File(root.parentFile, "restore").apply { deleteRecursively(); mkdirs() }
        try {
            var marked = false
            java.util.zip.ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.name == BACKUP_MARK) { marked = true; continue }
                    // nur „ordner/datei“ mit harmlosen Namen – nie aus dem Zielordner hinaus
                    val m = Regex("^([A-Za-z0-9_-]+)/([A-Za-z0-9_][A-Za-z0-9_.-]*)$").find(e.name) ?: continue
                    val dir = File(tmp, m.groupValues[1]).apply { mkdirs() }
                    File(dir, m.groupValues[2]).outputStream().use { zip.copyTo(it) }
                }
            }
            if (!marked) throw ImportException("keine NoteScan-Sicherung")
            var n = 0
            for (d in tmp.listFiles().orEmpty()) {
                val target = File(root, d.name)
                if (target.exists() || readInfo(d) == null) continue
                if (!d.renameTo(target)) { d.copyRecursively(target); d.deleteRecursively() }
                n++
            }
            return n
        } finally { tmp.deleteRecursively() }
    }

    private fun parseHairpins(json: String?): List<com.nicedevelopments.vomblatt.model.PhotoHairpin> {
        val arr = runCatching { org.json.JSONArray(json ?: return emptyList()) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            com.nicedevelopments.vomblatt.model.PhotoHairpin(
                o.getDouble("x0").toFloat(), o.getDouble("x1").toFloat(), o.getDouble("y").toFloat(),
                o.getString("type") == "cresc", o.optInt("system", -1),
            )
        }
    }

    /**
     * Stücke aus älteren App-Fassungen: Akkordsymbole und Spielanweisungen einmalig aus dem gespeicherten
     * Foto nachlesen (Gabeln brauchen die volle Erkennung und kommen nur bei neuen Fotos). Auf langen Blättern dauert das bis zu zwanzig
     * Sekunden; deshalb läuft es neben dem schon geöffneten Stück und kommt über [completed] dazu. Vorher blieb der Bildschirm so lange
     * leer (Gideon 01.01.2027: „ich dachte, das Programm sei kaputt“).
     */
    fun readTextLater(info: PieceInfo) {
        if (!reading.add(info.id)) return
        reader.launch {
            try {
                val early = loadStored(info)
                val full = readText(info, early) ?: return@launch
                kotlinx.coroutines.withContext(saver.coroutineContext.minusKey(kotlinx.coroutines.Job)) {
                    synchronized(writing) {
                        if (!info.dir.exists()) return@synchronized null
                        val now = loadStored(info)
                        val c = Completed(info, early, full, whole = true)
                        val merged = c.into(now)
                        if (merged != now) File(info.dir, "score.json").put(ScoreJson.write(merged))
                        // auch im Ausgangsstand, sonst gälte der nachgelesene Text als Korrektur
                        File(info.dir, RECOGNIZED).let { f -> if (f.exists()) runCatching { f.put(ScoreJson.write(c.into(ScoreJson.read(f.readText())))) } }
                        val i = readInfo(info.dir) ?: info
                        Completed(writeMeta(info.dir, merged, i.created, i.sourceW, i.sourceH, textRead = true), early, full, whole = true)
                    }
                }?.let { completed.value = it }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) { android.util.Log.e("VomBlatt", "Text nachlesen", e)
            } finally { reading.remove(info.id) }
        }
    }

    /** Ein Stück nach dem anderen, und keins zweimal zugleich. */
    private val reader = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO.limitedParallelism(1))
    private val reading: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** [score] samt nachgelesenem Text; null, wenn es nichts nachzulesen gibt. */
    private fun readText(info: PieceInfo, score: Score): Score? {
        val meta = runCatching { JSONObject(File(info.dir, "meta.json").readText()) }.getOrNull() ?: return null
        // Stand 2: mit Fingersätzen, 3: mit Liedtext
        val stand = meta.optInt("textReadV")
        if (stand >= TEXT_READ || !info.photo.exists() || !info.layout.exists() || info.sourceW <= 0) return null
        return runCatching {
            val ov = Overlay.parse(info.layout.readText())
            val bmp = BitmapFactory.decodeFile(info.photo.absolutePath) ?: return null
            val lines = com.nicedevelopments.vomblatt.recognize.TitleReader.linesWithBands(bmp, info.sourceW.toFloat() / bmp.width, Overlay.bands(ov.systems()))
                .let { it + com.nicedevelopments.vomblatt.recognize.TitleReader.lyrics(bmp, info.sourceW.toFloat() / bmp.width, ov.systems(), it) }
            // ab Stand 2 fehlt nur der Liedtext; Akkorde und Fingersätze bleiben, wie sie (auch korrigiert) sind
            if (stand >= 2) score.copy(lyrics = com.nicedevelopments.vomblatt.model.PhotoLyrics.place(score, lines, ov.systems()))
            else com.nicedevelopments.vomblatt.model.PhotoMarks.place(score, lines, emptyList(), ov.systems(), hasSheetTempo = true)
        }.onFailure { android.util.Log.w("VomBlatt", "Text nachlesen", it) }.getOrDefault(score)
    }

    private fun writeMeta(dir: File, score: Score, created: Long, w: Int, h: Int, textRead: Boolean? = null, notesScale: Float? = null): PieceInfo {
        val first = score.measures.firstOrNull()
        val o = JSONObject()
            .put("title", score.title)
            .put("created", created)
            .put("measures", score.numbers.lastOrNull()?.takeIf { it > 0 } ?: score.measures.size)
            .put("key", score.keyName)
            .put("time", first?.let { "${it.timeTop}/${it.beatType}" } ?: "")
            .put("sourceW", w).put("sourceH", h)
        // Merker „Text gelesen“ bei späteren Speicherungen erhalten
        val old = runCatching { JSONObject(File(dir, "meta.json").readText()) }.getOrNull()
        if (textRead ?: old?.optBoolean("textRead") == true) o.put("textRead", true)
        if (textRead == true) o.put("textReadV", TEXT_READ) else old?.optInt("textReadV")?.takeIf { it > 0 }?.let { o.put("textReadV", it) }
        (notesScale?.toDouble() ?: old?.optDouble("notesScale")?.takeIf { !it.isNaN() })?.let { o.put("notesScale", it) }
        // neue Stücke sind schon geprüft (beim Anlegen), ältere behalten ihren Stand
        if (notesScale != null || old?.optInt("ornCheck") == 1) o.put("ornCheck", 1)
        if (textRead != null || old?.optInt("pairCheck", 0)?.let { it >= 2 } == true) o.put("pairCheck", 2)
        File(dir, "meta.json").put(o.toString())
        return readInfo(dir)!!
    }

    companion object {
        /** Erkanntes und nachbearbeitetes Stück vor jeder Korrektur. */
        private const val RECOGNIZED = "recognized.json"
        /** Stand der Texterkennung, siehe [readTextLater]. */
        private const val TEXT_READ = 3
        fun exifRotation(f: File): Int = runCatching {
            when (ExifInterface(f.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        }.getOrDefault(0)

        private const val BACKUP_MARK = "notescan-sicherung.txt"

        /** Text einer MusicXML-Datei: unkomprimiert (UTF-8, UTF-16, ISO-8859-1) oder als .mxl gepackt. */
        fun readMusicXml(bytes: ByteArray): String {
            if (bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
                val files = LinkedHashMap<String, ByteArray>()
                java.util.zip.ZipInputStream(bytes.inputStream()).use { zip ->
                    while (true) { val e = zip.nextEntry ?: break; if (!e.isDirectory && files.values.sumOf { it.size } < 60_000_000) files[e.name] = zip.readBytes() }
                }
                val named = files["META-INF/container.xml"]?.let { Regex("full-path\\s*=\\s*[\"']([^\"']+)").find(String(it, Charsets.UTF_8))?.groupValues?.get(1) }
                val main = files[named] ?: files.entries.firstOrNull { (k, _) -> !k.startsWith("META-INF") && (k.endsWith(".xml", true) || k.endsWith(".musicxml", true)) }?.value
                    ?: throw ImportException("keine Noten im Archiv")
                return readMusicXml(main)
            }
            val head = bytes.take(200).filter { it != 0.toByte() }.toByteArray().toString(Charsets.ISO_8859_1)
            val declared = Regex("encoding\\s*=\\s*[\"']([A-Za-z0-9._-]+)").find(head)?.groupValues?.get(1)
            val cs = when {
                bytes.size > 1 && (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() || bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) -> Charsets.UTF_16
                else -> declared?.let { runCatching { java.nio.charset.Charset.forName(it) }.getOrNull() }?.takeIf { !it.name().startsWith("UTF-16") } ?: Charsets.UTF_8
            }
            // gespeichert wird immer UTF-8
            return String(bytes, cs).removePrefix("\uFEFF").replaceFirst(Regex("(<\\?xml[^>]*encoding\\s*=\\s*[\"'])[^\"']+"), "$1UTF-8")
        }

        /** Foto aufrecht und auf höchstens [maxSide] Pixel verkleinert laden. */
        /**
         * Wie [decodeUpright], aber für lange Blätter aus mehreren Seiten: die Grenze gilt dann je Seite (bei einem
         * Seitenverhältnis über 1,45 wird sie entsprechend größer), damit die Breite nicht schrumpft.
         */
        fun decodePhoto(f: File, maxSide: Int): Bitmap {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, o)
            val lo = minOf(o.outWidth, o.outHeight).coerceAtLeast(1); val hi = maxOf(o.outWidth, o.outHeight)
            val pages = (hi.toFloat() / lo / 1.45f).coerceAtLeast(1f)
            // höchstens 20 Millionen Bildpunkte: größere Bilder (> 100 MB) kann Android nicht zeichnen
            val cap = kotlin.math.sqrt(20e6 * hi / lo)
            return decodeUpright(f, minOf((maxSide * pages).toDouble(), cap).toInt())
        }

        fun decodeUpright(f: File, maxSide: Int): Bitmap {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, o)
            var sample = 1
            while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= maxSide) sample *= 2
            val bmp = BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            val rot = exifRotation(f)
            var out = bmp
            val scale = maxSide.toFloat() / maxOf(bmp.width, bmp.height)
            val m = Matrix()
            if (scale < 1f) m.postScale(scale, scale)
            if (rot != 0) m.postRotate(rot.toFloat())
            if (scale < 1f || rot != 0) out = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            return out
        }
    }
}
