package com.nicedevelopments.vomblatt.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import com.nicedevelopments.vomblatt.model.Instrument
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap

/**
 * Klänge im Kleinterz-Abstand: Flügel (Salamander Grand Piano V3, Alexander Holm, CC-BY 3.0), Gitarre und E-Bass
 * (Meta-open-sound, CC0), die übrigen aus MuseScore_General (MIT). Drei Anschlagstufen oder nur eine ([Instrument.layers]). Dekodiert wird erst bei Bedarf und dann im Speicher gehalten.
 */
class SampleBank(private val context: Context) {

    /** [data]: [channels] = 1 oder 2 Werte je Frame. Ist [loopEnd] > 0, geht es dort bei [loopStart] weiter, solange der Ton gehalten wird. */
    class Sample(val data: ShortArray, val frames: Int, val rootMidi: Int, val channels: Int = 2, val loopStart: Int = 0, val loopEnd: Int = 0, val gain: Float = 1f)

    /** Pegel je Aufnahme (tools/mix_levels.py): jeder Ton jedes Instruments klingt bei gleichem Anschlag gleich laut. */
    private val levels: Map<String, Float> by lazy {
        context.assets.open("levels.txt").bufferedReader().useLines { all -> all.filter { it.isNotBlank() }.associate { l -> l.split(' ').let { (k, g) -> k to g.toFloat() } } }
    }

    /** Schleifen der gehaltenen Klänge: „ordner/ton“ → Anfang, Ende in Frames. */
    private val loops: Map<String, IntRange> by lazy {
        context.assets.open("loops.txt").bufferedReader().useLines { all ->
            all.filter { it.isNotBlank() }.associate { l -> l.split(' ').let { (k, a, b) -> k to a.toInt()..b.toInt() } }
        }
    }

    enum class Layer(val tag: String) { P("p"), M("m"), F("f") }

    private val cache = ConcurrentHashMap<String, Sample>()

    private fun key(inst: Instrument, root: Int, layer: Layer) = "${inst.folder}/${root}_${layer.tag}"

    /** Anschlagstufen, die es für das Instrument gibt. */
    fun layers(inst: Instrument): List<Layer> = if (inst.layers == 1) listOf(Layer.M) else Layer.entries

    fun get(inst: Instrument, root: Int, layer: Layer): Sample? = cache[key(inst, root, layer)]

    /** Klänge, die gerade niemand spielt, aus dem Speicher nehmen (der Flügel bleibt). */
    fun keep(used: Set<Instrument>) { cache.keys.removeAll { k -> used.none { k.startsWith(it.folder + "/") } && !k.startsWith(Instrument.PIANO.folder + "/") } }

    /** Lädt alle Samples, die für die gegebenen Töne gebraucht werden (blockierend, im Hintergrund aufrufen). */
    fun preload(tones: Collection<Pair<Instrument, Int>>) {
        val jobs = tones.map { (i, midi) -> i to i.rootFor(midi) }.toSet().flatMap { (i, r) -> layers(i).map { l -> Triple(i, r, l) } }
            .filter { (i, r, l) -> get(i, r, l) == null }
            .map { (i, r, l) -> pool.submit<Sample?> { load(i, r, l) } }
        jobs.forEach { runCatching { it.get() } }
    }

    /** Im Hintergrund nachladen, ohne zu warten (z. B. aus dem Audio-Thread). */
    fun requestAsync(inst: Instrument, root: Int, layer: Layer) {
        val key = key(inst, root, layer)
        if (cache[key] == null && pending.add(key)) pool.execute { load(inst, root, layer); pending.remove(key) }
    }

    private val pending = java.util.Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val pool = java.util.concurrent.Executors.newFixedThreadPool(
        Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
    ) { r -> Thread(r, "sample-decode").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } }

    fun load(inst: Instrument, root: Int, layer: Layer): Sample? {
        val key = key(inst, root, layer)
        cache[key]?.let { return it }
        val t0 = System.nanoTime()
        val s = runCatching { decode("$key.ogg", root, loops["${inst.folder}/$root"], levels[key] ?: 1f) }
            .onFailure { android.util.Log.e("VomBlatt", "Sample $key", it) }.getOrNull() ?: return null
        android.util.Log.d("VomBlatt", "Sample $key ${s.frames} Frames in ${(System.nanoTime() - t0) / 1_000_000} ms")
        cache[key] = s
        return s
    }

    private fun decode(asset: String, root: Int, loop: IntRange?, gain: Float): Sample {
        val afd = context.assets.openFd(asset)
        val ex = MediaExtractor()
        ex.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
        afd.close()
        ex.selectTrack(0)
        val fmt = ex.getTrackFormat(0)
        val codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(fmt, null, null, 0)
        codec.start()
        var out = ShortArray(44100 * 2 * 8)
        var n = 0
        var channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        while (!outputDone) {
            if (!inputDone) {
                val ii = codec.dequeueInputBuffer(2000)
                if (ii >= 0) {
                    val buf = codec.getInputBuffer(ii)!!
                    val size = ex.readSampleData(buf, 0)
                    if (size < 0) {
                        codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(ii, 0, size, ex.sampleTime, 0)
                        ex.advance()
                    }
                }
            }
            val oi = codec.dequeueOutputBuffer(info, if (inputDone) 2000 else 0)
            if (oi >= 0) {
                val buf = codec.getOutputBuffer(oi)!!
                buf.position(info.offset); buf.limit(info.offset + info.size)
                val sb = buf.order(ByteOrder.nativeOrder()).asShortBuffer()
                val count = sb.remaining()
                while (n + count > out.size) out = out.copyOf(out.size * 2)
                sb.get(out, n, count); n += count
                codec.releaseOutputBuffer(oi, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
            } else if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                channels = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            }
        }
        codec.stop(); codec.release(); ex.release()
        val frames = n / channels
        // Schleife nur, wenn der Decoder wirklich so viel geliefert hat (ein Frame mehr für die Zwischenwerte)
        val ok = loop != null && loop.last + 1 < frames
        return Sample(out.copyOf(n), frames, root, channels, if (ok) loop!!.first else 0, if (ok) loop!!.last else 0, gain)
    }
}
