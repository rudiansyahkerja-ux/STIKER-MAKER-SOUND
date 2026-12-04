package com.example.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Renders a 1:1 (512x512) MP4 video combining a sticker PNG/WebP with an audio track.
 * The sticker bounces, tilts, and pulses an equalizer halo reactively to audio peaks.
 */
class VideoStickerRenderer {

    suspend fun renderAudioReactiveVideo(
        stickerFile: File,
        audioFile: File?,
        waveformPeaks: List<Float>,
        durationMs: Long,
        outputMp4: File,
    ): File = withContext(Dispatchers.IO) {
        outputMp4.parentFile?.mkdirs()
        if (outputMp4.exists()) outputMp4.delete()

        val stickerBitmap = BitmapFactory.decodeFile(stickerFile.absolutePath)
            ?: throw IllegalStateException("Gagal memuat file stiker untuk render video.")

        val safeDurationMs = durationMs.coerceIn(1_500L, 15_000L)
        val fps = 24
        val totalFrames = ((safeDurationMs / 1000.0) * fps).toInt().coerceAtLeast(24)
        val width = 512
        val height = 512

        val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 1_400_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val videoEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        videoEncoder.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val inputSurface = videoEncoder.createInputSurface()
        videoEncoder.start()

        val muxer = MediaMuxer(outputMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var videoTrackIdx = -1
        var audioTrackIdx = -1
        var muxerStarted = false

        // Sound-sticker export must contain a real audio track; never silently render a silent MP4.
        val sourceAudio = audioFile
            ?.takeIf { it.exists() && it.length() > 0L && it.extension.lowercase() in setOf("m4a", "mp4") }
            ?: throw IllegalStateException("Audio stiker tidak tersedia. Ekspor audio sebagai M4A terlebih dahulu.")

        val audioExtractor = MediaExtractor().apply {
            try {
                setDataSource(sourceAudio.absolutePath)
            } catch (error: Exception) {
                release()
                throw IllegalStateException("File audio tidak dapat dibaca untuk Sound Sticker.", error)
            }
        }

        var audioFormat: MediaFormat? = null
        for (i in 0 until audioExtractor.trackCount) {
            val fmt = audioExtractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("audio/")) {
                audioFormat = fmt
                audioExtractor.selectTrack(i)
                break
            }
        }
        if (audioFormat == null) {
            audioExtractor.release()
            throw IllegalStateException("File M4A tidak memiliki trek audio yang valid.")
        }

        val bufferInfo = MediaCodec.BufferInfo()
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 8f
        }
        val stickerPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        try {
            for (frame in 0 until totalFrames) {
                val progress = frame.toFloat() / totalFrames.coerceAtLeast(1)
                val peak = sampleWaveformAt(waveformPeaks, progress)

                val canvas = inputSurface.lockCanvas(null)
                try {
                    drawReactiveFrame(
                        canvas = canvas,
                        width = width,
                        height = height,
                        sticker = stickerBitmap,
                        amplitude = peak,
                        progress = progress,
                        bgPaint = bgPaint,
                        ringPaint = ringPaint,
                        stickerPaint = stickerPaint,
                    )
                } finally {
                    inputSurface.unlockCanvasAndPost(canvas)
                }

                drainVideoEncoder(
                    encoder = videoEncoder,
                    muxer = muxer,
                    bufferInfo = bufferInfo,
                    endOfStream = false,
                    onFormatChanged = { fmt ->
                        videoTrackIdx = muxer.addTrack(fmt)
                        if (audioFormat != null && audioTrackIdx == -1) {
                            audioTrackIdx = muxer.addTrack(audioFormat!!)
                        }
                        muxer.start()
                        muxerStarted = true
                    },
                    getVideoTrackIdx = { videoTrackIdx },
                    isMuxerStarted = { muxerStarted },
                )
            }

            videoEncoder.signalEndOfInputStream()
            drainVideoEncoder(
                encoder = videoEncoder,
                muxer = muxer,
                bufferInfo = bufferInfo,
                endOfStream = true,
                onFormatChanged = { fmt ->
                    videoTrackIdx = muxer.addTrack(fmt)
                    if (audioFormat != null && audioTrackIdx == -1) {
                        audioTrackIdx = muxer.addTrack(audioFormat!!)
                    }
                    muxer.start()
                    muxerStarted = true
                },
                getVideoTrackIdx = { videoTrackIdx },
                isMuxerStarted = { muxerStarted },
            )

            if (muxerStarted && audioExtractor != null && audioTrackIdx != -1) {
                val sampleBuf = ByteBuffer.allocate(64 * 1024)
                val audioInfo = MediaCodec.BufferInfo()
                while (true) {
                    val sampleSize = audioExtractor.readSampleData(sampleBuf, 0)
                    if (sampleSize < 0) break
                    audioInfo.offset = 0
                    audioInfo.size = sampleSize
                    audioInfo.presentationTimeUs = audioExtractor.sampleTime
                    @Suppress("DEPRECATION")
                    audioInfo.flags = audioExtractor.sampleFlags
                    muxer.writeSampleData(audioTrackIdx, sampleBuf, audioInfo)
                    audioExtractor.advance()
                }
            }
        } finally {
            stickerBitmap.recycle()
            audioExtractor?.release()
            runCatching { videoEncoder.stop() }
            videoEncoder.release()
            inputSurface.release()
            if (muxerStarted) runCatching { muxer.stop() }
            muxer.release()
        }

        outputMp4
    }

    private fun drainVideoEncoder(
        encoder: MediaCodec,
        muxer: MediaMuxer,
        bufferInfo: MediaCodec.BufferInfo,
        endOfStream: Boolean,
        onFormatChanged: (MediaFormat) -> Unit,
        getVideoTrackIdx: () -> Int,
        isMuxerStarted: () -> Boolean,
    ) {
        val timeoutUs = if (endOfStream) 10_000L else 0L
        while (true) {
            val idx = encoder.dequeueOutputBuffer(bufferInfo, timeoutUs)
            when {
                idx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
                idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!isMuxerStarted()) {
                        onFormatChanged(encoder.outputFormat)
                    }
                }
                idx >= 0 -> {
                    val outBuf = encoder.getOutputBuffer(idx)!!
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        bufferInfo.size = 0
                    }
                    if (bufferInfo.size > 0 && isMuxerStarted()) {
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(getVideoTrackIdx(), outBuf, bufferInfo)
                    }
                    encoder.releaseOutputBuffer(idx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
        }
    }

    private fun drawReactiveFrame(
        canvas: Canvas,
        width: Int,
        height: Int,
        sticker: Bitmap,
        amplitude: Float,
        progress: Float,
        bgPaint: Paint,
        ringPaint: Paint,
        stickerPaint: Paint,
    ) {
        bgPaint.shader = LinearGradient(
            0f,
            0f,
            width.toFloat(),
            height.toFloat(),
            intArrayOf(
                Color.parseColor("#0F111C"),
                Color.parseColor("#1D1A34"),
                Color.parseColor("#121A24"),
            ),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val cx = width / 2f
        val cy = height / 2f

        // Glowing reactive pulse ring
        val baseRadius = width * 0.34f + amplitude * 46f
        ringPaint.color = Color.argb((120 + amplitude * 135).toInt().coerceIn(0, 255), 184, 255, 72)
        canvas.drawCircle(cx, cy, baseRadius, ringPaint)

        ringPaint.color = Color.argb((70 + amplitude * 140).toInt().coerceIn(0, 255), 255, 94, 108)
        canvas.drawCircle(cx, cy, baseRadius + 18f, ringPaint)

        // Bounce & playful tilt driven by audio amplitude
        val scale = 0.72f + amplitude * 0.22f
        val tilt = (sin(progress * 2f * PI * 4f) * (4f + amplitude * 10f)).toFloat()
        val bounceY = -amplitude * 22f

        canvas.save()
        canvas.translate(cx, cy + bounceY)
        canvas.rotate(tilt)
        canvas.scale(scale, scale)
        val drawRect = RectF(-width / 2f, -height / 2f, width / 2f, height / 2f)
        canvas.drawBitmap(sticker, null, drawRect, stickerPaint)
        canvas.restore()
    }

    private fun sampleWaveformAt(peaks: List<Float>, progress: Float): Float {
        if (peaks.isEmpty()) return max(0.15f, sin(progress * PI * 8f).toFloat() * 0.5f + 0.5f)
        val idx = (progress * (peaks.size - 1)).toInt().coerceIn(0, peaks.lastIndex)
        return peaks[idx].coerceIn(0.05f, 1f)
    }
}
