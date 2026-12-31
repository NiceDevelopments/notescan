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
 * Tonspur (AAC) und auf Wunsch ein Standbild dazu (H.264) in eine MP4-Datei – mit den Encodern des Handys, ohne Zusatzbibliothek.
 * Beides liegt bis zum Schluss fertig gepackt im Speicher (rund 1 MB je Minute): Erst dann steht die Länge fest.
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

    /** Schreibt die Datei; mit [picture] (gerade Seitenlängen) als Video, das dieses Bild zeigt. */
    fun write(file: File, picture: Bitmap?, go: () -> Boolean) {
        flush(); sound.finish(timeUs)
        val video = picture?.let { still(it, timeUs, go) }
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

    private fun still(bmp: Bitmap, lengthUs: Long, go: () -> Boolean): Coder {
        val w = bmp.width; val h = bmp.height
        val c = Coder(MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 400_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 4)
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
            setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
            setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
        })
        try {
            val planes = yuv(bmp)
            val count = (lengthUs * FPS / 1_000_000).toInt() + 1
            for (n in 0 until count) {
                if (!go()) break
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
                c.codec.queueInputBuffer(i, 0, w * h * 3 / 2, n * 1_000_000L / FPS, 0)
                c.drain(0)
            }
            if (go()) c.finish(count * 1_000_000L / FPS)
        } finally { c.close() }
        return c
    }

    companion object {
        const val RATE = 44100
        private const val FPS = 5

        /** Helligkeit und zwei halb so große Farbebenen nach BT.709, Werte 16–235. */
        internal fun yuv(bmp: Bitmap): Array<ByteArray> {
            val w = bmp.width; val h = bmp.height
            val px = IntArray(w * h).also { bmp.getPixels(it, 0, w, 0, 0, w, h) }
            val y = ByteArray(w * h); val u = ByteArray(w * h / 4); val v = ByteArray(w * h / 4)
            for (i in px.indices) { val c = px[i]; y[i] = (16.5f + 0.1826f * (c shr 16 and 255) + 0.6142f * (c shr 8 and 255) + 0.0620f * (c and 255)).toInt().toByte() }
            for (j in 0 until h / 2) for (i in 0 until w / 2) {
                var r = 0; var g = 0; var b = 0
                for (k in 0..3) { val c = px[(2 * j + k / 2) * w + 2 * i + k % 2]; r += c shr 16 and 255; g += c shr 8 and 255; b += c and 255 }
                u[j * w / 2 + i] = (128.5f + (-0.1006f * r - 0.3386f * g + 0.4392f * b) / 4).toInt().toByte()
                v[j * w / 2 + i] = (128.5f + (0.4392f * r - 0.3989f * g - 0.0403f * b) / 4).toInt().toByte()
            }
            return arrayOf(y, u, v)
        }
    }
}
