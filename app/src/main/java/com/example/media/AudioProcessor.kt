package com.example.media

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class VoiceFilter(val displayName: String, val subtitle: String) {
    NORMAL("Normal", "Suara asli jernih"),
    CHIPMUNK("Chipmunk", "Nada tinggi cempreng"),
    MONSTER("Monster", "Nada berat & dalam"),
    ROBOT("Robot", "Modulasi metalik"),
    ECHO("Gema", "Efek ruang bergema"),
}

data class RecordingLiveState(
    val isRecording: Boolean = false,
    val elapsedMs: Long = 0L,
    val maxDurationMs: Long = AudioProcessor.MAX_DURATION_MS,
    val liveWaveform: List<Float> = emptyList(),
    val currentAmplitude: Float = 0f,
)

class AudioProcessor(private val context: Context) {

    private val _recordingState = MutableStateFlow(RecordingLiveState())
    val recordingState: StateFlow<RecordingLiveState> = _recordingState.asStateFlow()

    private var recordJob: Job? = null
    private val recordedBuffer = ByteArrayOutputStream()
    private var mediaPlayer: MediaPlayer? = null
    private var previewTrack: AudioTrack? = null

    companion object {
        const val SAMPLE_RATE = 44_100
        const val MAX_DURATION_MS = 15_000L
        private const val MAX_SAMPLES = (SAMPLE_RATE * MAX_DURATION_MS / 1000L).toInt()
    }

    @SuppressLint("MissingPermission")
    fun startRecording(
        scope: CoroutineScope,
        onAutoCompleted: (ShortArray) -> Unit,
        onError: (String) -> Unit,
    ) {
        if (recordJob?.isActive == true) return
        recordedBuffer.reset()

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(4096)

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2,
            )
        } catch (e: SecurityException) {
            onError("Izin mikrofon ditolak.")
            return
        } catch (e: Exception) {
            onError("Gagal menginisialisasi mikrofon: ${e.message}")
            return
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            onError("Perangkat audio tidak siap merekam.")
            return
        }

        _recordingState.value = RecordingLiveState(isRecording = true)

        recordJob = scope.launch(Dispatchers.IO) {
            val shortChunk = ShortArray(minBuf / 2)
            val peaks = ArrayList<Float>(128)
            val startTime = System.currentTimeMillis()
            var totalSamples = 0

            try {
                recorder.startRecording()
                while (isActive && totalSamples < MAX_SAMPLES) {
                    val read = recorder.read(shortChunk, 0, shortChunk.size)
                    if (read > 0) {
                        val usable = min(read, MAX_SAMPLES - totalSamples)
                        val byteOut = ByteArray(usable * 2)
                        ByteBuffer.wrap(byteOut).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            .put(shortChunk, 0, usable)
                        recordedBuffer.write(byteOut)
                        totalSamples += usable

                        val rms = computeRmsNormalized(shortChunk, usable)
                        peaks.add(rms)
                        if (peaks.size > 72) peaks.removeAt(0)

                        val elapsed = (System.currentTimeMillis() - startTime).coerceAtMost(MAX_DURATION_MS)
                        _recordingState.value = RecordingLiveState(
                            isRecording = true,
                            elapsedMs = elapsed,
                            liveWaveform = peaks.toList(),
                            currentAmplitude = rms,
                        )
                    }
                }
            } catch (_: CancellationException) {
                // Normal stop
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onError("Error saat merekam: ${e.message}")
                }
            } finally {
                runCatching { recorder.stop() }
                recorder.release()
                val pcm = bytesToShorts(recordedBuffer.toByteArray())
                _recordingState.value = _recordingState.value.copy(
                    isRecording = false,
                    currentAmplitude = 0f,
                )
                if (pcm.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        onAutoCompleted(pcm)
                    }
                }
            }
        }
    }

    fun stopRecording() {
        recordJob?.cancel()
        recordJob = null
    }

    suspend fun importAudioFromUri(uri: Uri): ShortArray = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        val pcmOut = ByteArrayOutputStream()
        try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val trackFormat = extractor.getTrackFormat(i)
                val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = trackFormat
                    break
                }
            }
            if (audioTrackIndex == -1 || format == null) {
                throw IllegalStateException("File tidak memiliki trek audio yang valid.")
            }
            extractor.selectTrack(audioTrackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val srcRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val srcChannels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else 1

            val codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var sawInputEos = false
            var sawOutputEos = false
            val maxInputBytes = (srcRate * srcChannels * 2 * 15)

            while (!sawOutputEos && pcmOut.size() < maxInputBytes) {
                if (!sawInputEos) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            sawInputEos = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)!!
                    if (bufferInfo.size > 0) {
                        val chunk = ByteArray(bufferInfo.size)
                        outBuf.position(bufferInfo.offset)
                        outBuf.get(chunk)
                        pcmOut.write(chunk)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        sawOutputEos = true
                    }
                }
            }
            codec.stop()
            codec.release()

            val rawShorts = bytesToShorts(pcmOut.toByteArray())
            val monoShorts = downmixToMono(rawShorts, srcChannels)
            val resampled = resamplePcm(monoShorts, srcRate.toFloat() / SAMPLE_RATE.toFloat())
            if (resampled.size > MAX_SAMPLES) resampled.copyOf(MAX_SAMPLES) else resampled
        } finally {
            extractor.release()
        }
    }

    fun trimPcm(source: ShortArray, startFraction: Float, endFraction: Float): ShortArray {
        if (source.isEmpty()) return source
        val safeStart = startFraction.coerceIn(0f, 0.95f)
        val safeEnd = endFraction.coerceIn(safeStart + 0.05f, 1f)
        val startIdx = (source.size * safeStart).toInt().coerceIn(0, source.size - 1)
        val endIdx = (source.size * safeEnd).toInt().coerceIn(startIdx + 1, source.size)
        return source.copyOfRange(startIdx, endIdx)
    }

    suspend fun applyVoiceFilter(source: ShortArray, filter: VoiceFilter): ShortArray =
        withContext(Dispatchers.Default) {
            if (source.isEmpty()) return@withContext source
            val processed = when (filter) {
                VoiceFilter.NORMAL -> source.copyOf()
                VoiceFilter.CHIPMUNK -> resamplePcm(source, 1.45f)
                VoiceFilter.MONSTER -> {
                    val pitched = resamplePcm(source, 0.68f)
                    // Subtle warm low-pass smoothing for deep voice fullness
                    for (i in 1 until pitched.size) {
                        pitched[i] = ((pitched[i].toInt() * 3 + pitched[i - 1].toInt()) / 4).toShort()
                    }
                    pitched
                }
                VoiceFilter.ROBOT -> {
                    val out = ShortArray(source.size)
                    val delaySamples = (SAMPLE_RATE * 0.018f).toInt()
                    val modFreq = 58.0
                    for (i in source.indices) {
                        val carrier = sin(2.0 * PI * modFreq * i / SAMPLE_RATE)
                        val modulated = source[i] * (0.55 + 0.45 * carrier)
                        val delayed = if (i >= delaySamples) out[i - delaySamples] * 0.35 else 0.0
                        out[i] = (modulated + delayed).toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    }
                    out
                }
                VoiceFilter.ECHO -> {
                    val tap1 = (SAMPLE_RATE * 0.18f).toInt()
                    val tap2 = (SAMPLE_RATE * 0.36f).toInt()
                    val out = ShortArray(source.size + tap2 / 2)
                    for (i in out.indices) {
                        var sum = if (i < source.size) source[i].toDouble() else 0.0
                        if (i >= tap1 && i - tap1 < source.size) sum += source[i - tap1] * 0.48
                        if (i >= tap2 && i - tap2 < source.size) sum += source[i - tap2] * 0.26
                        out[i] = sum.toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    }
                    out
                }
            }
            val capped = if (processed.size > MAX_SAMPLES) processed.copyOf(MAX_SAMPLES) else processed
            normalizePeak(capped)
        }

    fun extractWaveformPeaks(pcm: ShortArray, bars: Int = 48): List<Float> {
        if (pcm.isEmpty() || bars <= 0) return List(bars.coerceAtLeast(1)) { 0.1f }
        val step = max(1, pcm.size / bars)
        return List(bars) { bar ->
            val start = bar * step
            val end = min(pcm.size, start + step)
            if (start >= end) {
                0.08f
            } else {
                var peak = 0
                for (i in start until end) {
                    val v = abs(pcm[i].toInt())
                    if (v > peak) peak = v
                }
                (peak / 32767f).coerceIn(0.06f, 1f)
            }
        }
    }

    fun durationMsForPcm(pcm: ShortArray): Long {
        return (pcm.size * 1000L) / SAMPLE_RATE
    }

    suspend fun playPcm(
        pcm: ShortArray,
        onProgress: (Float) -> Unit = {},
        onComplete: () -> Unit = {},
    ) = withContext(Dispatchers.IO) {
        stopPlayback()
        if (pcm.isEmpty()) {
            withContext(Dispatchers.Main) { onComplete() }
            return@withContext
        }
        val minBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        previewTrack = track
        try {
            track.play()
            val chunkSize = 2048
            var offset = 0
            while (currentCoroutineContext().isActive && offset < pcm.size) {
                val count = min(chunkSize, pcm.size - offset)
                track.write(pcm, offset, count)
                offset += count
                val amp = computeRmsNormalized(pcm.copyOfRange(offset - count, offset), count)
                withContext(Dispatchers.Main) {
                    onProgress(amp)
                }
            }
        } finally {
            runCatching { track.stop() }
            track.release()
            if (previewTrack === track) previewTrack = null
            withContext(Dispatchers.Main) {
                onProgress(0f)
                onComplete()
            }
        }
    }

    fun playAudioFile(path: String, onCompletion: () -> Unit = {}) {
        stopPlayback()
        val file = File(path)
        if (!file.exists()) {
            onCompletion()
            return
        }
        runCatching {
            MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setOnCompletionListener {
                    it.release()
                    if (mediaPlayer === it) mediaPlayer = null
                    onCompletion()
                }
                setOnErrorListener { mp, _, _ ->
                    mp.release()
                    if (mediaPlayer === mp) mediaPlayer = null
                    onCompletion()
                    true
                }
                prepare()
                start()
                mediaPlayer = this
            }
        }.onFailure {
            onCompletion()
        }
    }

    fun stopPlayback() {
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        runCatching {
            previewTrack?.stop()
            previewTrack?.release()
        }
        previewTrack = null
    }

    /**
     * Encodes mono 44.1 kHz PCM into AAC-LC in an M4A container.
     * Sound-sticker video rendering requires an MP4-compatible audio track;
     * fail explicitly rather than silently falling back to a WAV the renderer cannot mux.
     */
    suspend fun exportAudioFile(pcm: ShortArray, outputM4a: File): File =
        withContext(Dispatchers.IO) {
            require(pcm.isNotEmpty()) { "Audio kosong, tidak dapat membuat Sound Sticker." }
            outputM4a.parentFile?.mkdirs()
            runCatching { encodePcmToM4a(pcm, outputM4a) }
                .getOrElse { error ->
                    outputM4a.delete()
                    throw IllegalStateException(
                        "Perangkat gagal mengekspor audio AAC untuk Sound Sticker: ${error.message}",
                        error,
                    )
                }
            if (!outputM4a.exists() || outputM4a.length() == 0L) {
                throw IllegalStateException("Ekspor audio M4A gagal menghasilkan file.")
            }
            outputM4a
        }

    private fun encodePcmToM4a(pcm: ShortArray, outputFile: File) {
        val pcmBytes = shortsToBytes(pcm)
        val mime = MediaFormat.MIMETYPE_AUDIO_AAC
        val format = MediaFormat.createAudioFormat(mime, SAMPLE_RATE, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }
        val encoder = MediaCodec.createEncoderByType(mime)
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        encoder.start()

        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trackIndex = -1
        var muxerStarted = false
        val bufferInfo = MediaCodec.BufferInfo()
        var offset = 0
        var sawInputEos = false
        var sawOutputEos = false

        try {
            while (!sawOutputEos) {
                if (!sawInputEos) {
                    val inIdx = encoder.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = encoder.getInputBuffer(inIdx)!!
                        inBuf.clear()
                        if (offset >= pcmBytes.size) {
                            val ptsUs = (offset / 2L) * 1_000_000L / SAMPLE_RATE
                            encoder.queueInputBuffer(
                                inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            sawInputEos = true
                        } else {
                            val chunkLen = min(inBuf.remaining(), pcmBytes.size - offset)
                            inBuf.put(pcmBytes, offset, chunkLen)
                            val ptsUs = (offset / 2L) * 1_000_000L / SAMPLE_RATE
                            encoder.queueInputBuffer(inIdx, 0, chunkLen, ptsUs, 0)
                            offset += chunkLen
                        }
                    }
                }

                val outIdx = encoder.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        trackIndex = muxer.addTrack(encoder.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                    outIdx >= 0 -> {
                        val outBuf = encoder.getOutputBuffer(outIdx)!!
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                            bufferInfo.size = 0
                        }
                        if (bufferInfo.size > 0 && muxerStarted) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            sawOutputEos = true
                        }
                    }
                }
            }
        } finally {
            runCatching { encoder.stop() }
            encoder.release()
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
            muxer.release()
        }
    }

    private fun writeWavFile(pcm: ShortArray, outFile: File) {
        val dataSize = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataSize)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1.toShort()) // PCM
            putShort(1.toShort()) // Mono
            putInt(SAMPLE_RATE)
            putInt(SAMPLE_RATE * 2)
            putShort(2.toShort())
            putShort(16.toShort())
            put("data".toByteArray())
            putInt(dataSize)
        }.array()

        FileOutputStream(outFile).use { fos ->
            fos.write(header)
            fos.write(shortsToBytes(pcm))
        }
    }

    private fun resamplePcm(input: ShortArray, speedFactor: Float): ShortArray {
        if (input.isEmpty() || speedFactor <= 0f) return input
        val outLen = (input.size / speedFactor).toInt().coerceAtLeast(1)
        val out = ShortArray(outLen)
        for (i in 0 until outLen) {
            val srcPos = i * speedFactor
            val idx0 = srcPos.toInt().coerceIn(0, input.size - 1)
            val idx1 = (idx0 + 1).coerceIn(0, input.size - 1)
            val frac = srcPos - idx0
            val sample = input[idx0] * (1f - frac) + input[idx1] * frac
            out[i] = sample.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun downmixToMono(samples: ShortArray, channels: Int): ShortArray {
        if (channels <= 1) return samples
        val monoLen = samples.size / channels
        return ShortArray(monoLen) { i ->
            var sum = 0
            for (c in 0 until channels) {
                sum += samples[i * channels + c].toInt()
            }
            (sum / channels).toShort()
        }
    }

    private fun normalizePeak(pcm: ShortArray): ShortArray {
        var maxAmp = 1
        for (s in pcm) {
            val a = abs(s.toInt())
            if (a > maxAmp) maxAmp = a
        }
        val gain = (28_000f / maxAmp).coerceAtMost(2.5f)
        if (gain in 0.9f..1.1f) return pcm
        return ShortArray(pcm.size) { i ->
            (pcm[i] * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun computeRmsNormalized(samples: ShortArray, count: Int): Float {
        if (count <= 0) return 0f
        var sumSq = 0.0
        for (i in 0 until count) {
            val v = samples[i].toDouble() / 32768.0
            sumSq += v * v
        }
        val rms = sqrt(sumSq / count)
        return (rms * 3.2).toFloat().coerceIn(0f, 1f)
    }

    private fun bytesToShorts(bytes: ByteArray): ShortArray {
        val count = bytes.size / 2
        val shorts = ShortArray(count)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
        return shorts
    }

    private fun shortsToBytes(shorts: ShortArray): ByteArray {
        val bytes = ByteArray(shorts.size * 2)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(shorts)
        return bytes
    }
}
