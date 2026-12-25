package app.musicplayer.playback.decoder

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.ParserException
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.TrackOutput
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Media3 extractor for formats ExoPlayer cannot read (APE, WavPack, DSF, DFF). It recognises the file
 * from its first bytes, then decodes it with [NativeDecoder], which reads the file directly, and emits
 * raw float PCM. The loader's read position is advanced in step with decoding so buffering stays bounded.
 */
@UnstableApi
class NativeAudioExtractor(private val context: Context, private val uri: Uri) : Extractor {
    private lateinit var output: ExtractorOutput
    private var track: TrackOutput? = null
    private var decoder: NativeDecoder? = null
    private var buffer: ByteBuffer? = null
    private val sample = ParsableByteArray()
    private var framesOut = 0L
    private var pendingSeekUs = C.TIME_UNSET
    private var fileLength = C.LENGTH_UNSET.toLong()

    override fun sniff(input: ExtractorInput): Boolean {
        val h = ByteArray(16)
        if (!input.peekFully(h, 0, 16, true)) return false
        if (h[0] == 'I'.code.toByte() && h[1] == 'D'.code.toByte() && h[2] == '3'.code.toByte()) {
            val size = (h[6].toInt() and 0x7f shl 21) or (h[7].toInt() and 0x7f shl 14) or (h[8].toInt() and 0x7f shl 7) or (h[9].toInt() and 0x7f)
            val skip = 10 + size + (if (h[5].toInt() and 0x10 != 0) 10 else 0)
            input.resetPeekPosition()
            if (!input.advancePeekPosition(skip, true) || !input.peekFully(h, 0, 4, true)) return false
            return magic(h, "MAC ") || magic(h, "MACF") || magic(h, "wvpk")
        }
        return magic(h, "MAC ") || magic(h, "MACF") || magic(h, "wvpk") || magic(h, "DSD ") ||
            (magic(h, "FRM8") && String(h, 12, 4, Charsets.US_ASCII) == "DSD ")
    }

    private fun magic(h: ByteArray, m: String) = String(h, 0, 4, Charsets.US_ASCII) == m

    override fun init(output: ExtractorOutput) { this.output = output }

    private fun open(input: ExtractorInput): NativeDecoder {
        val d = NativeDecoder.open(context, uri)
            ?: throw ParserException.createForMalformedContainer("Unsupported or damaged file", null)
        decoder = d
        fileLength = input.length
        buffer = ByteBuffer.allocateDirect(FRAMES * d.channels * 4).order(ByteOrder.nativeOrder())
        val t = output.track(0, C.TRACK_TYPE_AUDIO)
        t.format(
            Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_RAW)
                .setPcmEncoding(C.ENCODING_PCM_FLOAT)
                .setChannelCount(d.channels)
                .setSampleRate(d.sampleRate)
                .setMaxInputSize(FRAMES * d.channels * 4)
                .build()
        )
        track = t
        val durationUs = d.durationUs
        output.seekMap(object : SeekMap {
            override fun isSeekable() = d.totalFrames > 0
            override fun getDurationUs() = durationUs
            override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
                val pos = if (fileLength > 0 && durationUs > 0) (fileLength * (timeUs.toDouble() / durationUs)).toLong().coerceIn(0, fileLength) else 0
                return SeekMap.SeekPoints(SeekPoint(timeUs, pos))
            }
        })
        output.endTracks()
        return d
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        val d = decoder ?: open(input)
        if (pendingSeekUs != C.TIME_UNSET) {
            // Rounded up: a chunk stamped even 1 us before the seek time is dropped whole by the player
            val frame = (pendingSeekUs * d.sampleRate + 999_999) / 1_000_000L
            d.seek(frame)
            framesOut = frame
            pendingSeekUs = C.TIME_UNSET
        }
        val buf = buffer!!
        val n = d.read(buf, FRAMES)
        if (n <= 0) return Extractor.RESULT_END_OF_INPUT
        val size = n * d.channels * 4
        sample.reset(size)
        buf.position(0)
        buf.get(sample.data, 0, size)
        track!!.sampleData(sample, size)
        track!!.sampleMetadata(framesOut * 1_000_000L / d.sampleRate, C.BUFFER_FLAG_KEY_FRAME, size, 0, null)
        framesOut += n
        // Move the loader's position along with decoding progress (see class comment).
        if (fileLength > 0 && d.totalFrames > 0) {
            val target = (fileLength * (framesOut.toDouble() / d.totalFrames)).toLong().coerceAtMost(fileLength)
            var skip = target - input.position
            while (skip > 0) {
                val step = minOf(skip, 1L shl 20).toInt()
                if (!input.skipFully(step, true)) break
                skip -= step
            }
        }
        return Extractor.RESULT_CONTINUE
    }

    override fun seek(position: Long, timeUs: Long) {
        if (decoder != null) pendingSeekUs = timeUs
    }

    override fun release() {
        decoder?.close()
        decoder = null
    }

    companion object {
        private const val FRAMES = 4096

        /** The default extractors, with this one tried first when [enabled]. */
        fun factory(context: Context, enabled: Boolean): ExtractorsFactory {
            val base = DefaultExtractorsFactory()
            if (!enabled || !NativeDecoder.available) return base
            val app = context.applicationContext
            return object : ExtractorsFactory {
                override fun createExtractors(): Array<Extractor> = base.createExtractors()
                override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> =
                    arrayOf<Extractor>(NativeAudioExtractor(app, uri)) + base.createExtractors(uri, responseHeaders)
            }
        }
    }
}
