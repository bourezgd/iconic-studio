package com.iconic.studio

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer

/**
 * Pulls the AAC audio track out of the video without re-encoding and wraps it as
 * an .aac (ADTS) file, which Gemini accepts as "audio/aac". Takes ~1 s for a reel.
 * Returns null when the track is not plain AAC (caller then sends the video itself).
 */
object AudioExtractor {

    private val SAMPLE_RATES = intArrayOf(
        96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350
    )

    /** Only the trimmed part [startMs, endMs] is kept (endMs < 0 = until the end). */
    fun extractAac(ctx: Context, uri: Uri, out: File, startMs: Long = 0L, endMs: Long = -1L): File? {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(ctx, uri, null)
            var track = -1
            var format: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                    track = i; format = f; break
                }
            }
            if (track < 0 || format == null) throw IllegalStateException("الفيديو لا يحتوي على صوت")
            if (format.getString(MediaFormat.KEY_MIME) != MediaFormat.MIMETYPE_AUDIO_AAC) return null

            // AudioSpecificConfig → object type / frequency index / channels
            var profile = 2
            var freqIdx = SAMPLE_RATES.indexOf(format.getInteger(MediaFormat.KEY_SAMPLE_RATE))
            var chan = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val csd = format.getByteBuffer("csd-0")
            if (csd != null && csd.remaining() >= 2) {
                val b0 = csd.get(0).toInt() and 0xFF
                val b1 = csd.get(1).toInt() and 0xFF
                profile = b0 shr 3
                freqIdx = ((b0 and 0x7) shl 1) or (b1 shr 7)
                chan = (b1 shr 3) and 0xF
            }
            if (profile !in 1..4 || freqIdx !in 0..12 || chan !in 1..7) return null

            ex.selectTrack(track)
            if (startMs > 0) ex.seekTo(startMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val endUs = if (endMs > 0) endMs * 1000 else Long.MAX_VALUE
            val buf = ByteBuffer.allocate(1 shl 20)
            val header = ByteArray(7)
            FileOutputStream(out).buffered().use { os ->
                while (true) {
                    buf.clear()
                    val size = ex.readSampleData(buf, 0)
                    if (size < 0 || ex.sampleTime > endUs) break
                    val len = size + 7
                    header[0] = 0xFF.toByte()
                    header[1] = 0xF1.toByte()
                    header[2] = (((profile - 1) shl 6) or (freqIdx shl 2) or (chan shr 2)).toByte()
                    header[3] = (((chan and 3) shl 6) or (len shr 11)).toByte()
                    header[4] = ((len and 0x7FF) shr 3).toByte()
                    header[5] = (((len and 7) shl 5) or 0x1F).toByte()
                    header[6] = 0xFC.toByte()
                    os.write(header)
                    buf.position(0)
                    val data = ByteArray(size)
                    buf.get(data, 0, size)
                    os.write(data)
                    ex.advance()
                }
            }
            return out
        } finally {
            ex.release()
        }
    }
}
