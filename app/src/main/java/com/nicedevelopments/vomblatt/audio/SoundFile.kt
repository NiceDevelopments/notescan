package com.nicedevelopments.vomblatt.audio

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Tonspur (AAC) und auf Wunsch Bilder dazu (H.264) in eine MP4-Datei – mit den Encodern des Handys, ohne Zusatzbibliothek.
 * Beides liegt bis zum Schluss fertig gepackt im Speicher (mit Bildern rund 7 MB je Minute): Erst dann steht die Länge fest.
 */
class SoundFile {
    private class Packet(val data: ByteArray, val timeUs: Long, val flags: Int)

    /** Ein Encoder samt allem, was er bisher geliefert hat. */
    private class Coder(format: MediaFormat) {
        val codec: MediaCodec = MediaCodec.createEncoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        val packets = ArrayList<Packet>()
        var out: MediaFormat? = null
        private val info = MediaCodec.BufferInfo()
        private var done = false

        init {
            try { codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); codec.start() } catch (e: Exception) { codec.release(); throw e }
        }

        fun input(): Int { while (true) { val i = codec.dequeueInputBuffer(5000); if (i >= 0) return i; drain(0) } }

        fun drain(waitUs: Long) {
            while (!done) {
                val i = codec.dequeueOutputBuffer(info, waitUs)
                if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) out = codec.outputFormat
                else if (i < 0) return
                else {
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        val b = codec.getOutputBuffer(i)!!; b.position(info.offset); b.limit(info.offset + info.size)
                        packets.add(Packet(ByteArray(info.size).also { b.get(it) }, info.presentationTimeUs, info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME))
                    }
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) done = true
                    codec.releaseOutputBuffer(i, false)
                }
            }
        }

        fun finish(timeUs: Long) {
            codec.queueInputBuffer(input(), 0, 0, timeUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            val t0 = System.nanoTime()
            while (!done) { drain(10_000); check(System.nanoTime() - t0 < 20_000_000_000L) { "Encoder wird nicht fertig" } }
        }

        fun close() { runCatching { codec.stop() }; codec.release() }
    }

    private val sound = Coder(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 2).apply {
        setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        setInteger(MediaFormat.KEY_BIT_RATE, 160_000)
        setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
    })
    private var frames = 0L
    private val pcm = ByteBuffer.allocate(4096 * 4).order(ByteOrder.nativeOrder())
    private val timeUs: Long get() = frames * 1_000_000 / RATE

    /** Stereo, verschränkt, −1…1. */
    fun add(samples: FloatArray) {
        for (x in samples) {
            pcm.putShort((x.coerceIn(-1f, 1f) * 32767f).roundToInt().toShort())
            if (!pcm.hasRemaining()) flush()
        }
    }

    private fun flush() {
        pcm.flip()
        while (pcm.hasRemaining()) {
            val i = sound.input()
            val b = sound.codec.getInputBuffer(i)!!; b.clear()
            val part = pcm.slice().apply { limit(minOf(remaining(), b.remaining() / 4 * 4)) }
            val size = part.remaining()
            b.put(part); pcm.position(pcm.position() + size)
            sound.codec.queueInputBuffer(i, 0, size, timeUs, 0)
            frames += size / 4
            sound.drain(0)
        }
        pcm.clear()
    }

    /** Bilder zum Ton: [draw] liefert das zur Zeit (Sekunden), gültig bis zum nächsten Aufruf; ohne [moving] ist es immer dasselbe. */
    class Film(val width: Int, val height: Int, val fps: Int, val moving: Boolean, val draw: (Double) -> Bitmap)

    /** Schreibt die Datei; mit [film] (gerade Seitenlängen) als Video. */
    fun write(file: File, film: Film?, progress: (Float) -> Unit = {}, go: () -> Boolean) {
        flush(); sound.finish(timeUs)
        val video = film?.let { shoot(it, timeUs, progress, go) }
        if (!go()) return
        val mux = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            val v = video?.let { mux.addTrack(it.out!!) } ?: -1
            val a = mux.addTrack(sound.out!!)
            mux.start()
            val info = MediaCodec.BufferInfo()
            fun put(track: Int, p: Packet) { info.set(0, p.data.size, p.timeUs, p.flags); mux.writeSampleData(track, ByteBuffer.wrap(p.data), info) }
            // Bild und Ton nach der Zeit verschränkt, damit die Datei schon beim Laden abspielbar ist
            val vs = video?.packets.orEmpty(); var k = 0
            for (p in sound.packets) { while (k < vs.size && vs[k].timeUs <= p.timeUs) put(v, vs[k++]); put(a, p) }
            while (k < vs.size) put(v, vs[k++])
            mux.stop()
        } finally { mux.release() }
    }

    fun close() = sound.close()

    /** Längere Stücke bekommen weniger Daten je Sekunde, damit die Datei unter etwa 25 MB bleibt (bis gut 6 Minuten). */
    private val MAX_BITS = 160_000_000L

    private fun shoot(film: Film, lengthUs: Long, progress: (Float) -> Unit, go: () -> Boolean): Coder {
        val w = film.width; val h = film.height; val fps = film.fps
        val c = Coder(MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, if (film.moving) (MAX_BITS * 1_000_000 / lengthUs.coerceAtLeast(1)).coerceIn(400_000, 1_000_000).toInt() else 400_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 4)
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
            setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
            setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
        })
        // Ein Faden malt schon das nächste Bild, während dieser das vorige umrechnet und abgibt
        val painter = java.util.concurrent.Executors.newSingleThreadExecutor()
        try {
            val count = (lengthUs * fps / 1_000_000).toInt() + 1
            val spare = java.util.concurrent.ArrayBlockingQueue<IntArray>(2).apply { repeat(2) { add(IntArray(w * h)) } }
            fun paint(n: Int) = painter.submit<IntArray> { val px = spare.take(); film.draw(n / fps.toDouble()).getPixels(px, 0, w, 0, 0, w, h); px }
            val planes = arrayOf(ByteArray(w * h), ByteArray(w * h / 4), ByteArray(w * h / 4))
            var next = paint(0)
            for (n in 0 until count) {
                if (!go()) break
                if (n == 0 || film.moving) {
                    val px = next.get()
                    if (film.moving && n + 1 < count) next = paint(n + 1)
                    yuv(px, w, h, planes); spare.add(px)
                }
                val i = c.input()
                val img = c.codec.getInputImage(i)!!
                img.planes.forEachIndexed { k, p ->
                    val pw = if (k == 0) w else w / 2; val ph = if (k == 0) h else h / 2
                    val b = p.buffer; val src = planes[k]
                    for (y in 0 until ph) {
                        if (p.pixelStride == 1) { b.position(y * p.rowStride); b.put(src, y * pw, pw) }
                        else { var o = y * p.rowStride; for (x in 0 until pw) { b.put(o, src[y * pw + x]); o += p.pixelStride } }
                    }
                }
                c.codec.queueInputBuffer(i, 0, w * h * 3 / 2, n * 1_000_000L / fps, 0)
                c.drain(0)
                if (n % 15 == 0) progress(n / count.toFloat())
            }
            if (go()) c.finish(count * 1_000_000L / fps)
        } finally { painter.shutdownNow(); c.close() }
        return c
    }

    companion object {
        const val RATE = 44100
        private val CORES = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)

        internal fun yuv(bmp: Bitmap): Array<ByteArray> {
            val w = bmp.width; val h = bmp.height
            val px = IntArray(w * h).also { bmp.getPixels(it, 0, w, 0, 0, w, h) }
            return arrayOf(ByteArray(w * h), ByteArray(w * h / 4), ByteArray(w * h / 4)).also { yuv(px, w, h, it) }
        }

        /** Helligkeit und zwei halb so große Farbebenen nach BT.709, Werte 16–235; ganzzahlig und auf mehreren Kernen. */
        internal fun yuv(px: IntArray, w: Int, h: Int, out: Array<ByteArray>) {
            val (y, u, v) = out
            java.util.stream.IntStream.range(0, CORES).parallel().forEach { part ->
                for (j in h / 2 * part / CORES until h / 2 * (part + 1) / CORES) {
                    var a = 2 * j * w; var o = j * w / 2
                    repeat(w / 2) {
                        val c0 = px[a]; val c1 = px[a + 1]; val c2 = px[a + w]; val c3 = px[a + w + 1]
                        y[a] = luma(c0); y[a + 1] = luma(c1); y[a + w] = luma(c2); y[a + w + 1] = luma(c3)
                        // Rot und Blau der vier Punkte lassen sich in einem Zug zusammenzählen
                        val rb = (c0 and 0xFF00FF) + (c1 and 0xFF00FF) + (c2 and 0xFF00FF) + (c3 and 0xFF00FF)
                        val g = ((c0 and 0xFF00) + (c1 and 0xFF00) + (c2 and 0xFF00) + (c3 and 0xFF00)) shr 8
                        val r = rb shr 16; val b = rb and 0xFFFF
                        u[o] = (HALF - 1648 * r - 5548 * g + 7196 * b shr 16).toByte()
                        v[o] = (HALF + 7196 * r - 6536 * g - 660 * b shr 16).toByte()
                        a += 2; o++
                    }
                }
            }
        }

        private const val HALF = (128 shl 16) + 32768
        private fun luma(c: Int) = (1081344 + 11967 * (c shr 16 and 255) + 40252 * (c shr 8 and 255) + 4063 * (c and 255) shr 16).toByte()
    }
}
