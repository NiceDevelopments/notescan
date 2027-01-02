package com.nicedevelopments.vomblatt.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.nicedevelopments.vomblatt.model.Divisi
import com.nicedevelopments.vomblatt.model.Drums
import com.nicedevelopments.vomblatt.model.Instrument
import com.nicedevelopments.vomblatt.model.Performance
import com.nicedevelopments.vomblatt.model.PlayNote
import com.nicedevelopments.vomblatt.model.Sounds
import com.nicedevelopments.vomblatt.model.TPQ
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * Eigener Sampler mit Sequenzer im Audio-Thread: Töne starten blockgenau (1,5 ms),
 * Anschlagstufen werden überblendet, losgelassene Tasten klingen gedämpft aus, dazu leiser Raumhall.
 * Jede Hand hat ihren eigenen Klang ([Sounds]); die Begleitung aus den Akkordsymbolen läuft als zweite Tonliste mit.
 */
class PianoEngine private constructor(context: Context, val bank: SampleBank, live: Boolean) {

    constructor(context: Context) : this(context, SampleBank(context.applicationContext), true)

    private val sr = 44100
    private val chunk = 64
    private val maxVoices = 64

    /** Ausgabe an den Lautsprecher; fehlt, wenn in eine Datei gerechnet wird ([record]). */
    private val track: AudioTrack?
    private val latencyFrames: Int

    // --- Zustand, nur im Audio-Thread verändert ---
    private val voices = Array(maxVoices) { Voice() }
    private var perf: Performance? = null
    private var tick = 0.0
    private var nextIdx = 0
    @Volatile private var sounds = Sounds()
    /** Die Töne von [perf], wie die Klänge [sounds] sie spielen ([Sounds.spread]); [voicing]: klingende Tonhöhe dazu. */
    private var played: List<PlayNote> = emptyList()
    private var voicing = IntArray(0)
    private var band: List<PlayNote> = emptyList()
    /** Lautstärke der Begleitung: Akkorde, Bass ([Sounds.bandMix]). */
    private var bandMix = 0.35f to 0.6f
    private var nextBand = 0
    /** Nur beim Aufzeichnen ([record]): meldet jeden Anschlag (Ton, klingende Tonhöhe, Verzug in ms). */
    private var struck: ((PlayNote, Int, Int) -> Unit)? = null
    private var nextPedal = 0
    private var pedalDown = false
    private var nextBeat = 0.0
    private var beatCount = 0
    private val reverb = Reverb()
    private var silentChunks = 0

    // --- Steuerung von außen ---
    private val commands = ConcurrentLinkedQueue<() -> Unit>()
    private val lock = ReentrantLock()
    private val wake = lock.newCondition()

    @Volatile var bpm: Double = 100.0
    @Volatile var playRight = true
    @Volatile var playLeft = true
    /** Weitere Stimmen über dem Klavier (Gesang …). */
    @Volatile var playVoice = true
    /** Stumme Stimmen eines mehrstimmigen Satzes (Systeme). */
    @Volatile var muted: Set<Int> = emptySet()
    @Volatile var metronome = false
    /** Feinstimmung in Cent; wirkt sofort, auch auf klingende Töne. Schlagzeug und Metronom bleiben, wie sie sind. */
    @Volatile var tuning = 0
    /** Vor dem Start einen Takt vorzählen. */
    @Volatile var withCountIn = false
    @Volatile var loop: IntRange? = null
    @Volatile private var playingFlag = false
    /** Nur beim Rechnen in eine Datei: hier ist Schluss, auch vor dem Ende des Stücks. */
    private var until = Double.MAX_VALUE

    private val _playing = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = _playing

    /** Aktuelle Hörposition in Ticks (um die Ausgabelatenz zurückgerechnet). */
    @Volatile var positionTick: Double = 0.0
        private set

    /** Zeitpunkt der letzten Positionsmeldung und Ticks je Nanosekunde – der Audio-Thread meldet nur schubweise. */
    private class Heard(val tick: Double, val nano: Long, val rate: Double, val limit: Double)
    @Volatile private var heard = Heard(0.0, 0L, 0.0, 0.0)

    /** Es läuft, aber das Stück steht noch: Vorzählen oder die Zeit, bis der erste Ton aus dem Lautsprecher kommt. */
    val waiting: Boolean get() = playingFlag && heard.rate <= 0.0

    /** Hörposition genau zum Bild [nano]: seit der letzten Meldung im selben Tempo weitergerechnet, nie über das Erzeugte hinaus. */
    fun heardAt(nano: Long): Double {
        val h = heard
        val p = positionTick
        if (!playingFlag || h.rate <= 0.0 || h.tick != p) return p
        return (p + (nano - h.nano).coerceIn(0L, 150_000_000L) * h.rate).coerceAtMost(maxOf(p, h.limit))
    }

    /** Nur Testfassung: liegt files/tap im App-Speicher, landet alles Gespielte in files/tap.f32 (44,1 kHz, Stereo, Float). */
    private val tap = if (live && com.nicedevelopments.vomblatt.BuildConfig.DEBUG && java.io.File(context.filesDir, "tap").exists())
        java.io.File(context.filesDir, "tap.f32").outputStream().buffered(1 shl 20) else null

    private val clickHi = click(2300.0)
    private val clickLo = click(1600.0)

    init {
        track = if (live) speaker() else null
        latencyFrames = track?.bufferSizeInFrames ?: 0
    }

    private fun speaker(): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT)
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sr)
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minBuf, chunk * 8 * 8))
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    // ------------------------------------------------------------------ API

    /** Neues Stück: von vorn. [keep]: dasselbe Stück nach einer Korrektur – Stelle und Wiedergabe laufen weiter. */
    fun setPerformance(p: Performance, keep: Boolean = false, at: Int? = null) = post {
        countIn = 0
        played = sounds.spread(p.notes); voicing = sounds.voicing(played); band = emptyList()
        if (keep && perf != null) {
            val was = playingFlag
            // Vorhörtöne (staff −1) der Korrektur klingen aus, nur die alte Fassung verstummt
            for (v in voices) if (v.active && v.staff >= 0) v.release(0.08)
            val here = at?.toDouble() ?: tick
            perf = p
            seekInternal(here)
            playingFlag = was
        } else {
            stopAll(fast = true)
            perf = p
            seekInternal(0.0)
            playingFlag = false; _playing.value = false
        }
    }

    /** Klänge und Begleitung für das Stück [p]; gilt ab dem nächsten Ton, die Wiedergabe läuft weiter. */
    fun setSounds(s: Sounds, p: Performance, accompaniment: List<PlayNote>, mix: Pair<Float, Float>) {
        val notes = s.spread(p.notes); val v = s.voicing(notes)
        post {
            if (perf !== p) return@post
            for (o in voices) if (o.active && (o.staff >= Sounds.BAND_CHORDS || o.staff >= 0 && o.inst != Instrument.DRUMS && !s.plays(o.staff, o.inst))) o.release(0.08)
            if (notes.size != played.size) nextIdx = firstFrom(notes, tick)
            played = notes; sounds = s; voicing = v; band = accompaniment; bandMix = mix
            nextBand = firstFrom(band, tick)
        }
    }

    fun play() = post {
        val p = perf ?: return@post
        val lp = loop
        if (tick >= p.totalTicks - 1) seekInternal(lp?.first?.toDouble() ?: 0.0)
        // außerhalb der Schleife angehalten oder gespult: am Schleifenanfang beginnen
        if (lp != null && (tick < lp.first || tick >= lp.last)) seekInternal(lp.first.toDouble())
        if (withCountIn) startCountIn(p)
        playingFlag = true; _playing.value = true
    }

    fun pause() = post {
        // an der zuletzt gehörten Stelle stehen bleiben (nicht an der schon erzeugten, noch nicht hörbaren) – sonst
        // springt der Balken beim Anhalten vor, und beim Weiterspielen fehlt ein Stück
        val heard = if (countIn > 0) tick else positionTick
        playingFlag = false; countIn = 0
        stopAll(fast = false)
        if (heard in 0.0..tick) seekInternal(heard)
        _playing.value = false // erst jetzt: die Anzeige liest danach schon die gehörte Stelle
    }

    fun seek(t: Int) = post { countIn = 0; stopAll(fast = true); seekInternal(t.toDouble()) }

    /** Einzelnen Ton sofort anspielen, z. B. beim Antippen einer Note. */
    fun preview(note: com.nicedevelopments.vomblatt.model.Note, staff: Int = 0, part: Int = 0, velocity: Int = 80, seconds: Double = 0.9) = post {
        val inst = if (note.drum > 0) Instrument.DRUMS else sounds.of(staff, part)
        startNote(inst, if (note.drum > 0) note.drum else Sounds.fit(note.key - (if (sounds.low(staff, part)) 12 else 0), inst), velocity, endTick = Double.NaN, staff = -1, releaseAfterFrames = (seconds * sr).toInt(), cents = note.micro * 50)
    }

    /** Lädt die Aufnahme für [referenceTone] – sonst bliebe der erste Vergleichston stumm. Nicht im Audio-Thread aufrufen. */
    fun prepareReference() { val inst = sounds.of(0, Divisi.UPPER); bank.preload(setOf(inst to Sounds.fit(69, inst))) }

    /** Vergleichston a′ im Klang des Stücks, zum Feinstimmen ohne laufende Wiedergabe. */
    fun referenceTone() = post {
        val inst = sounds.of(0, Divisi.UPPER)
        startNote(inst, Sounds.fit(69, inst), 80, endTick = Double.NaN, staff = -1, releaseAfterFrames = (1.4 * sr).toInt())
    }

    /**
     * Rechnet, was gerade zu hören wäre – Stimmen, Instrumente, Begleitung, Tempo, Feinstimmung, Metronom, Vorzählen, bei gesetzter Schleife diese
     * einmal –, in [sink] statt an den Lautsprecher: 44,1 kHz, Stereo, verschränkt; der Puffer gilt nur während des Aufrufs. Die Wiedergabe bleibt
     * unberührt. Blockiert; bricht ab, sobald [go] falsch liefert. [progress]: 0–1. Liefert, welche Töne wann angeschlagen wurden.
     */
    fun record(context: Context, go: () -> Boolean, progress: (Float) -> Unit, sink: (FloatArray) -> Unit): List<Tone> {
        val tones = ArrayList<Tone>()
        val p = perf ?: return tones
        val e = PianoEngine(context, bank, live = false)
        e.perf = p; e.sounds = sounds; e.played = played; e.voicing = voicing; e.band = band; e.bandMix = bandMix
        e.bpm = bpm; e.playRight = playRight; e.playLeft = playLeft; e.playVoice = playVoice; e.muted = muted
        e.metronome = metronome; e.tuning = tuning
        bank.preload((e.played.indices.filter { e.voicing.getOrElse(it) { Sounds.SILENT } != Sounds.SILENT }.map { e.sounds.of(e.played[it]) to e.voicing[it] } +
            e.band.map { e.sounds.of(it.staff) to it.midi }).toSet())
        val part = loop
        val from = part?.first ?: 0; val to = minOf(part?.last ?: p.totalTicks, p.totalTicks)
        e.seekInternal(from.toDouble())
        if (to < p.totalTicks) e.until = to.toDouble()
        if (withCountIn) e.startCountIn(p)
        e.playingFlag = true
        val out = FloatArray(chunk * 2)
        var tail = 0; val most = 6 * sr / chunk
        var n = 0
        val perTick = 60.0 / (bpm * TPQ)
        e.struck = { t, midi, late ->
            val at = n * chunk / sr.toDouble() + late / 1000.0
            val length = minOf(t.length * perTick, (to - t.tick) * perTick)
            if (!t.drum) tones.add(Tone(midi, at, at + length, t.staff == 1 || t.part == Divisi.LOWER, t.staff >= Sounds.BAND_CHORDS))
        }
        while (tail < most && (e.playingFlag || e.silentChunks < sr / chunk / 4)) {
            if (!go()) return tones
            e.sequence(); e.render(out)
            // Nach dem letzten Ton klingt es aus; spätestens nach sechs Sekunden wird weich ausgeblendet
            if (!e.playingFlag) { tail++; val left = most - tail; val fade = sr / chunk; if (left < fade) for (i in out.indices) out[i] *= left / fade.toFloat() }
            sink(out)
            if (n++ % 64 == 0) progress(((e.tick - from) / (to - from).coerceAtLeast(1)).toFloat().coerceIn(0f, 1f))
        }
        return tones
    }

    private fun post(cmd: () -> Unit) {
        commands.add(cmd)
        lock.withLock { wake.signal() }
    }

    // ------------------------------------------------------------------ Audio-Thread

    private fun run() {
        val track = track!!
        val out = FloatArray(chunk * 2)
        var started = false
        while (true) {
            while (true) { val c = commands.poll() ?: break; c() }

            val idle = !playingFlag && voices.none { it.active } && silentChunks > sr / chunk * 3
            if (idle) {
                // nach dem Anhalten: alten Zeitstempel verwerfen – sonst rechnet der Neustart kurz mit falscher Hörposition
                if (started) { track.pause(); track.flush(); started = false; framesWritten = 0L; histN = 0; tsFrame = -1L; tsCount = 0 }
                lock.withLock { if (commands.isEmpty()) wake.await() }
                silentChunks = 0
                continue
            }
            if (!started) { track.play(); started = true }

            val chunkTick = tick
            val chunkTpf = if (countIn > 0) 0.0 else ticksPerFrame()
            sequence()
            render(out)
            // merken, welcher Takt-Tick zu welchem ausgegebenen Sample gehört
            val slot = histN % HIST
            histFrame[slot] = framesWritten; histTick[slot] = chunkTick; histTpf[slot] = chunkTpf
            histPlaying[slot] = playingFlag
            histN++
            tap?.let { t -> val b = java.nio.ByteBuffer.allocate(out.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN); b.asFloatBuffer().put(out); t.write(b.array()) }
            track.write(out, 0, out.size, AudioTrack.WRITE_BLOCKING)
            framesWritten += chunk
            updatePosition()
        }
    }

    // Zuordnung ausgegebener Samples → Ticks (Ringpuffer), für die genaue Hörposition
    private val HIST = 2048
    private val histFrame = LongArray(HIST)
    private val histTick = DoubleArray(HIST)
    private val histTpf = DoubleArray(HIST)
    private val histPlaying = BooleanArray(HIST)
    private var histN = 0
    private var framesWritten = 0L
    private val ts = android.media.AudioTimestamp()
    private var tsFrame = -1L
    private var tsNano = 0L
    private var tsCount = 0

    /**
     * Hörposition: das Sample, das gerade wirklich aus dem Lautsprecher kommt (Zeitstempel des Audiosystems,
     * schließt Mixer- und Treiberverzögerung ein), zurück in Ticks übersetzt.
     */
    private fun updatePosition() {
        if (tsCount++ % 16 == 0 && track!!.getTimestamp(ts)) { tsFrame = ts.framePosition; tsNano = ts.nanoTime }
        val presented = if (tsFrame >= 0) tsFrame + ((System.nanoTime() - tsNano) * sr / 1e9).toLong()
        else framesWritten - latencyFrames
        if (!playingFlag) { stand(tick); return }
        if (com.nicedevelopments.vomblatt.BuildConfig.DEBUG && tsCount % 700 == 1) android.util.Log.d("VomBlatt",
            "Hörposition: erzeugt %.1f, hörbar %.1f Ticks, Verzug %.0f ms (Zeitstempel %s)".format(
                tick, positionTick, (tick - positionTick) / ticksPerFrame() / sr * 1000, if (tsFrame >= 0) "ja" else "nein"))
        // passenden Eintrag suchen (rückwärts, die jüngsten zuerst)
        val n = minOf(histN, HIST)
        for (k in 1..n) {
            val i = (histN - k) % HIST
            if (histFrame[i] <= presented) {
                if (!histPlaying[i]) { stand(histTick[i]); return }
                positionTick = (histTick[i] + (presented - histFrame[i]) * histTpf[i]).coerceAtMost(tick)
                heard = Heard(positionTick, System.nanoTime(), histTpf[i] * sr / 1e9, tick)
                return
            }
        }
        stand(histTick[(histN - n) % HIST].coerceAtLeast(0.0))
    }

    /** Die Hörposition steht bei [t]; ein Tempo von vorher gilt nicht mehr, sonst liefe die Anzeige beim Vorzählen los. */
    private fun stand(t: Double) { positionTick = t; heard = Heard(t, System.nanoTime(), 0.0, t) }

    // Vorzähler (nur Audio-Thread): Länge, Position, nächster Schlag und Taktlänge in Ticks
    private var countIn = 0
    private var countPos = 0.0
    private var countNext = 0
    private var countBeat = TPQ
    private var countBar = TPQ * 4

    /** Ein Takt Klicks vor dem Einsatz; beginnt das Stück mitten im Takt (Auftakt), kommt dessen fehlender Teil dazu. */
    private fun startCountIn(p: Performance) {
        val pm = p.playedAt(tick.toInt()) ?: return
        val inBar = pm.lead + pm.toNotated((tick - pm.tick).toInt())
        countBeat = pm.beatTicks; countBar = pm.fullLength
        // ganze Schläge zählen: steht der Einsatz zwischen zwei Schlägen, endet das Zählen entsprechend mittendrin
        countIn = countBar + inBar % countBar
        countPos = 0.0; countNext = 0
    }

    private fun ticksPerFrame() = bpm * TPQ / 60.0 / sr

    private fun sequence() {
        val p = perf ?: return
        val tpf = ticksPerFrame()
        if (playingFlag && countIn > 0) {
            // Vorzähler: Klicks, die Musik steht noch; das Stück beginnt genau auf den Block nach dem letzten Schlag
            countPos += chunk * tpf
            if (countPos >= countNext) {
                if (countNext < countIn) startClick(if (countNext % countBar == 0) clickHi else clickLo, if (countNext % countBar == 0) 0.75f else 0.58f)
                countNext += countBeat
            }
            if (countPos >= countIn) countIn = 0
            return
        }
        if (playingFlag) {
            val end = tick + chunk * tpf
            val lp = loop
            // Was genau am Schleifenende beginnt, gehört schon zum nächsten Takt: Es klänge sonst bei jedem Rücksprung kurz an
            val edge = minOf(end, until, lp?.last?.toDouble() ?: end)
            val notes = played
            while (nextPedal < p.pedals.size && p.pedals[nextPedal].tick < edge) {
                when (p.pedals[nextPedal++].type) {
                    com.nicedevelopments.vomblatt.model.PedalType.DOWN -> pedalDown = true
                    com.nicedevelopments.vomblatt.model.PedalType.CHANGE -> { releaseSustained(); pedalDown = true }
                    com.nicedevelopments.vomblatt.model.PedalType.UP -> { pedalDown = false; releaseSustained() }
                }
            }
            while (nextIdx < notes.size && notes[nextIdx].tick < edge) {
                val i = nextIdx++
                val n = notes[i]
                if ((n.staff == 0 && !playRight) || (n.staff == 1 && !playLeft) || (n.staff >= 2 && !playVoice) || n.silent(muted)) continue
                val midi = voicing[i]
                if (midi != Sounds.SILENT) struck?.invoke(n, midi, 0)
                if (midi != Sounds.SILENT) startNote(sounds.of(n), midi, n.velocity, (n.tick + n.length).toDouble(), n.staff, 0, cents = n.cents)
            }
            while (nextBand < band.size && band[nextBand].tick < edge) {
                val n = band[nextBand++]
                val inst = sounds.of(n.staff)
                struck?.invoke(n, n.midi, n.delayMs)
                startNote(inst, n.midi, n.velocity, (n.tick + n.length).toDouble(), n.staff, 0,
                    if (n.staff == Sounds.BAND_BASS) bandMix.second else bandMix.first, n.delayMs * sr / 1000)
            }
            if (metronome) {
                while (nextBeat < edge) {
                    val pm = p.playedAt(nextBeat.toInt())
                    val beatTicks = pm?.beatTicks ?: TPQ
                    val first = pm != null && pm.lead == 0 && nextBeat.toInt() == pm.tick
                    startClick(if (first) clickHi else clickLo, if (first) 0.75f else 0.52f)
                    nextBeat = nextBeatAfter(p, nextBeat + 0.5)
                }
            } else nextBeat = nextBeatAfter(p, end)
            for (v in voices) if (v.active && !v.releasing && !v.endTick.isNaN() && v.endTick < end) {
                // Taste losgelassen: mit getretenem Pedal klingt der Ton weiter, bis das Pedal hochgeht
                if (pedalDown && v.staff in 0 until Sounds.BAND_CHORDS && v.inst.pedal) { v.sustained = true; v.endTick = Double.NaN }
                else v.release(damperTau(v.inst, v.midi))
            }
            tick = end
            if (lp != null && tick >= lp.last) {
                stopAll(fast = false)
                seekInternal(lp.first.toDouble())
            } else if (tick >= until) {
                stopAll(fast = false); playingFlag = false
            } else if (tick >= p.totalTicks) {
                // gehaltene Klänge hören mit dem Stück auf, der Rest klingt aus
                for (v in voices) if (v.active && v.inst.held && v.staff >= 0 && !v.releasing) v.release(v.inst.damp)
                tick = p.totalTicks.toDouble()
                stand(tick) // vor dem Umschalten: die Anzeige liest danach nur noch einmal
                playingFlag = false; _playing.value = false
            }
        }
    }

    private fun seekInternal(t: Double) {
        val p = perf ?: return
        tick = t.coerceIn(0.0, p.totalTicks.toDouble())
        nextIdx = firstFrom(played, tick)
        nextBand = firstFrom(band, tick)
        var pl = 0
        while (pl < p.pedals.size && p.pedals[pl].tick < tick) pl++
        nextPedal = pl
        pedalDown = pl > 0 && p.pedals[pl - 1].type != com.nicedevelopments.vomblatt.model.PedalType.UP
        nextBeat = nextBeatAfter(p, tick)
        stand(tick)
    }

    private fun firstFrom(notes: List<PlayNote>, t: Double): Int {
        var lo = 0; var hi = notes.size
        while (lo < hi) { val mid = (lo + hi) / 2; if (notes[mid].tick < t) lo = mid + 1 else hi = mid }
        return lo
    }

    private fun releaseSustained() {
        for (v in voices) if (v.active && v.sustained && !v.releasing) v.release(damperTau(v.inst, v.midi))
    }

    private fun stopAll(fast: Boolean) {
        for (v in voices) if (v.active) v.release(if (fast) 0.03 else 0.12)
    }

    private fun damperTau(inst: Instrument, midi: Int): Double = when {
        inst != Instrument.PIANO -> inst.damp
        midi >= 89 -> 0.9      // oberste Saiten haben keinen Dämpfer
        midi >= 72 -> 0.11
        else -> 0.16
    }

    private fun startNote(inst: Instrument, midi: Int, velocity: Int, endTick: Double, staff: Int, releaseAfterFrames: Int, level: Float = 1f, delay: Int = 0, cents: Int = 0) {
        val root = inst.rootFor(midi)
        // Anschlagstufen überblenden: leise ↔ mittel ↔ kräftig
        val v = velocity.coerceIn(1, 127)
        val (la, lb, mix) = when {
            inst.layers == 1 -> Triple(SampleBank.Layer.M, SampleBank.Layer.M, 0f)
            v <= 45 -> Triple(SampleBank.Layer.P, SampleBank.Layer.P, 0f)
            v <= 80 -> Triple(SampleBank.Layer.P, SampleBank.Layer.M, (v - 45) / 35f)
            v <= 112 -> Triple(SampleBank.Layer.M, SampleBank.Layer.F, (v - 80) / 32f)
            else -> Triple(SampleBank.Layer.F, SampleBank.Layer.F, 0f)
        }
        // Nie im Audio-Thread dekodieren: fehlt ein Sample noch, wird es nachgeladen und der Ton ausgelassen.
        val a = bank.get(inst, root, la) ?: run { bank.requestAsync(inst, root, la); return }
        val b = if (lb == la) null else (bank.get(inst, root, lb) ?: run { bank.requestAsync(inst, root, lb); null })
        // Gleicher Ton erneut angeschlagen: alte Stimme schnell abdämpfen
        for (o in voices) if (o.active && o.midi == midi && o.inst == inst && !o.releasing && (o.staff >= Sounds.BAND_CHORDS) == (staff >= Sounds.BAND_CHORDS)) o.release(0.05)
        // die geschlossene Hi-Hat bringt die offene zum Schweigen
        if (inst == Instrument.DRUMS && midi in Drums.HIHAT) for (o in voices) if (o.active && o.inst == inst && o.midi in Drums.HIHAT) o.release(0.03)
        val voice = voices.firstOrNull { !it.active } ?: voices.minByOrNull { it.env * (if (it.releasing) 0.1f else 1f) }!!
        // Alle Aufnahmen sind auf einen Pegel gebracht; die Lautstärke kommt für jedes Instrument gleich aus der Anschlagstärke
        val fine = 10.0.pow((v - 70) * Sounds.DYNAMIC_DB / 20)
        voice.start(
            a, b, if (b == null) 0f else mix,
            step = 2.0.pow((midi - root + cents / 100.0) / 12.0),
            gain = (fine * MASTER).toFloat() * level,
            midi = midi, endTick = endTick, staff = staff, autoRelease = releaseAfterFrames,
            releaseTau = damperTau(inst, midi), inst = inst, delay = delay,
        )
    }

    private fun startClick(s: SampleBank.Sample, gain: Float) {
        val voice = voices.firstOrNull { !it.active } ?: return
        voice.start(s, null, 0f, 1.0, gain, -1, Double.NaN, -1, 0, 0.05, Instrument.PIANO, 0)
    }

    private fun render(out: FloatArray) {
        java.util.Arrays.fill(out, 0f)
        for (v in voices) if (v.active) v.mix(out, chunk)
        reverb.process(out, chunk)
        var peak = 0f
        for (i in out.indices) {
            val x = out[i]
            // Weiche Begrenzung statt hartem Clipping
            val y = if (abs(x) < 0.7f) x else (if (x > 0) 1f else -1f) * (0.7f + 0.3f * kotlin.math.tanh((abs(x) - 0.7f) / 0.3f))
            out[i] = y
            if (abs(y) > peak) peak = abs(y)
        }
        silentChunks = if (peak < 1e-4f) silentChunks + 1 else 0
    }

    private fun click(freq: Double): SampleBank.Sample {
        val n = (sr * 0.035).toInt()
        val d = ShortArray(n * 2)
        for (i in 0 until n) {
            val t = i.toDouble() / sr
            val s = (sin(2 * PI * freq * t) * exp(-t * 140) * 0.9 * Short.MAX_VALUE).toInt().toShort()
            d[2 * i] = s; d[2 * i + 1] = s
        }
        return SampleBank.Sample(d, n, 0)
    }

    // ------------------------------------------------------------------ Stimme

    private inner class Voice {
        var active = false
        var a: SampleBank.Sample? = null
        var b: SampleBank.Sample? = null
        var mixB = 0f
        var pos = 0.0
        var step = 1.0
        var gain = 0f
        var env = 1f
        var releasing = false
        var releaseMul = 1f
        var releaseTau = 0.15
        var midi = 0
        var staff = 0
        var endTick = Double.NaN
        var sustained = false
        var autoRelease = 0
        var age = 0
        var inst = Instrument.PIANO
        /** Frames bis zum Anschlag. */
        var wait = 0

        fun start(
            a: SampleBank.Sample, b: SampleBank.Sample?, mix: Float, step: Double, gain: Float,
            midi: Int, endTick: Double, staff: Int, autoRelease: Int, releaseTau: Double, inst: Instrument, delay: Int,
        ) {
            this.a = a; this.b = b; this.mixB = mix; this.step = step; this.gain = gain
            this.midi = midi; this.endTick = endTick; this.staff = staff; this.autoRelease = autoRelease
            this.releaseTau = releaseTau; this.inst = inst; wait = delay
            pos = 0.0; env = 1f; releasing = false; releaseMul = 1f; age = 0; active = true; sustained = false
        }

        fun release(tau: Double) {
            if (!active) return
            releasing = true
            val m = exp(-1.0 / (tau * sr)).toFloat()
            releaseMul = if (releaseMul == 1f) m else minOf(releaseMul, m)
        }

        fun mix(out: FloatArray, frames: Int) {
            val sa = a ?: run { active = false; return }
            val sb = b
            val da = sa.data
            val db = sb?.data
            // zwei Aufnahmen desselben Tons laufen nicht im Gleichtakt: nach Leistung überblenden, sonst fehlt dazwischen Lautstärke
            val wa = kotlin.math.sqrt(1f - mixB) * gain * sa.gain
            val wb = kotlin.math.sqrt(mixB) * gain * (sb?.gain ?: 1f)
            val lastA = sa.frames - 1
            val lastB = (sb?.frames ?: Int.MAX_VALUE) - 1
            // beide Stufen eines Klangs haben gleich viele Kanäle; bei einem Kanal steht rechts dasselbe wie links
            val ch = sa.channels; val o = ch - 1
            val from = minOf(wait, frames); wait -= from
            val step = if (tuning == 0 || midi < 0 || inst == Instrument.DRUMS) step else step * Sounds.tuningRatio(tuning)
            val loopEnd = sa.loopEnd; val loopLength = loopEnd - sa.loopStart
            for (f in from until frames) {
                if (loopEnd > 0 && pos >= loopEnd) pos -= loopLength
                val i = pos.toInt()
                if (i >= lastA || (db != null && i >= lastB)) { active = false; return }
                val fr = (pos - i).toFloat()
                val j = i * ch
                var l = (da[j] + (da[j + ch] - da[j]) * fr) * wa
                var r = (da[j + o] + (da[j + ch + o] - da[j + o]) * fr) * wa
                if (db != null && wb > 0f) {
                    l += (db[j] + (db[j + ch] - db[j]) * fr) * wb
                    r += (db[j + o] + (db[j + ch + o] - db[j + o]) * fr) * wb
                }
                val e = env * (1f / 32768f)
                out[2 * f] += l * e
                out[2 * f + 1] += r * e
                pos += step
                if (releasing) {
                    env *= releaseMul
                    if (env < 1e-4f) { active = false; return }
                }
            }
            age += frames
            if (autoRelease > 0 && age >= autoRelease && !releasing) release(releaseTau)
        }
    }

    // ------------------------------------------------------------------ Hall (Freeverb, sparsam eingesetzt)

    private class Reverb {
        private val combL = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617).map { Comb(it) }
        private val combR = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617).map { Comb(it + 23) }
        private val apL = intArrayOf(556, 441, 341, 225).map { AllPass(it) }
        private val apR = intArrayOf(556, 441, 341, 225).map { AllPass(it + 23) }
        private val wet = 0.22f
        private val dry = 1f

        fun process(buf: FloatArray, frames: Int) {
            for (f in 0 until frames) {
                val l = buf[2 * f]; val r = buf[2 * f + 1]
                val input = (l + r) * 0.015f
                var ol = 0f; var or = 0f
                for (c in combL) ol += c.process(input)
                for (c in combR) or += c.process(input)
                for (a in apL) ol = a.process(ol)
                for (a in apR) or = a.process(or)
                buf[2 * f] = l * dry + ol * wet
                buf[2 * f + 1] = r * dry + or * wet
            }
        }

        private class Comb(size: Int) {
            private val b = FloatArray(size); private var i = 0; private var store = 0f
            private val feedback = 0.84f; private val damp = 0.25f
            fun process(x: Float): Float {
                val o = b[i]
                store = o * (1 - damp) + store * damp
                b[i] = x + store * feedback
                if (++i >= b.size) i = 0
                return o
            }
        }

        private class AllPass(size: Int) {
            private val b = FloatArray(size); private var i = 0
            fun process(x: Float): Float {
                val bo = b[i]
                val o = -x + bo
                b[i] = x + bo * 0.5f
                if (++i >= b.size) i = 0
                return o
            }
        }
    }

    private companion object {
        /** Gesamtpegel eines Tons; vor der weichen Begrenzung bleibt Platz für volle Akkorde. */
        const val MASTER = 0.7
    }

    // Ganz zuletzt: Der Audio-Faden rechnet sofort los und braucht alle Felder dieser Klasse. Stand der Start weiter oben, war er
    // manchmal schneller als deren Anlegen (Absturz beim Öffnen eines Stücks, gefunden 02.01.2027)
    init { if (live) Thread(::run, "piano-audio").apply { priority = Thread.MAX_PRIORITY; isDaemon = true; start() } }
}
