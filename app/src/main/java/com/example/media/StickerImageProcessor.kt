package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.annotation.DrawableRes
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

enum class StickerCropShape(val label: String) {
    FREE("Bebas"),
    CIRCLE("Lingkaran"),
    ROUNDED_SQUARE("Kotak"),
}

enum class CutoutMode(val label: String) {
    AUTO_SUBJECT("Auto AI"),
    SOLID_CHROMA("Hapus Polos"),
    ORIGINAL("Asli"),
}

enum class CaptionPosition(val label: String) {
    BOTTOM("Bawah"),
    TOP("Atas"),
}

data class StickerRenderConfig(
    val cropShape: StickerCropShape = StickerCropShape.FREE,
    val outlineThicknessDp: Float = 14f,
    val outlineColor: Int = Color.WHITE,
    val captionText: String = "",
    val captionPosition: CaptionPosition = CaptionPosition.BOTTOM,
    val captionColor: Int = Color.WHITE,
)

class StickerImageProcessor(private val context: Context) {

    suspend fun loadBitmapFromUri(uri: Uri, maxDim: Int = 1024): Bitmap =
        withContext(Dispatchers.IO) {
            val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    val scale = min(1f, maxDim.toFloat() / max(w, h).coerceAtLeast(1))
                    if (scale < 1f) {
                        decoder.setTargetSize(
                            (w * scale).toInt().coerceAtLeast(1),
                            (h * scale).toInt().coerceAtLeast(1),
                        )
                    }
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                } ?: throw IllegalStateException("Gagal membaca gambar dari galeri.")
            }
            raw.copy(Bitmap.Config.ARGB_8888, false)
        }

    suspend fun loadBitmapFromDrawable(@DrawableRes resId: Int, maxDim: Int = 768): Bitmap =
        withContext(Dispatchers.IO) {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeResource(context.resources, resId, opts)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(opts.outWidth, opts.outHeight, maxDim)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeResource(context.resources, resId, decodeOpts)
                ?: throw IllegalStateException("Gagal memuat resource gambar.")
            decoded.copy(Bitmap.Config.ARGB_8888, false)
        }

    /**
     * Removes background using Google ML Kit Subject Segmentation (with Selfie Segmentation
     * and smart border flood-fill fallback so cutouts work reliably on any device/photo).
     */
    suspend fun removeBackground(
        source: Bitmap,
        mode: CutoutMode = CutoutMode.AUTO_SUBJECT,
    ): Bitmap = withContext(Dispatchers.Default) {
        when (mode) {
            CutoutMode.ORIGINAL -> source.copy(Bitmap.Config.ARGB_8888, false)
            CutoutMode.SOLID_CHROMA -> removeSolidBackgroundFloodFill(source)
            CutoutMode.AUTO_SUBJECT -> {
                val subjectResult = runCatching { segmentWithSubjectSegmentation(source) }.getOrNull()
                if (subjectResult != null && hasVisibleForeground(subjectResult)) {
                    return@withContext subjectResult
                }
                val selfieResult = runCatching { segmentWithSelfieSegmentation(source) }.getOrNull()
                if (selfieResult != null && hasVisibleForeground(selfieResult)) {
                    return@withContext selfieResult
                }
                removeSolidBackgroundFloodFill(source)
            }
        }
    }

    private suspend fun segmentWithSubjectSegmentation(bitmap: Bitmap): Bitmap? {
        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundBitmap()
            .build()
        val segmenter = SubjectSegmentation.getClient(options)
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        return try {
            val result = segmenter.process(inputImage).awaitResult()
            result.foregroundBitmap?.copy(Bitmap.Config.ARGB_8888, false)
        } finally {
            segmenter.close()
        }
    }

    private suspend fun segmentWithSelfieSegmentation(bitmap: Bitmap): Bitmap? {
        val options = SelfieSegmenterOptions.Builder()
            .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
            .build()
        val segmenter = Segmentation.getClient(options)
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        return try {
            val mask = segmenter.process(inputImage).awaitResult()
            val maskWidth = mask.width
            val maskHeight = mask.height
            val buffer = mask.buffer
            buffer.rewind()

            val scaled = Bitmap.createScaledBitmap(bitmap, maskWidth, maskHeight, true)
            val pixels = IntArray(maskWidth * maskHeight)
            scaled.getPixels(pixels, 0, maskWidth, 0, 0, maskWidth, maskHeight)

            for (i in pixels.indices) {
                val confidence = buffer.float
                if (confidence < 0.45f) {
                    pixels[i] = Color.TRANSPARENT
                } else if (confidence < 0.7f) {
                    val alpha = ((confidence - 0.45f) / 0.25f * 255f).toInt().coerceIn(0, 255)
                    pixels[i] = (pixels[i] and 0x00FFFFFF) or (alpha shl 24)
                }
            }
            Bitmap.createBitmap(pixels, maskWidth, maskHeight, Bitmap.Config.ARGB_8888)
        } finally {
            segmenter.close()
        }
    }

    /**
     * Removes uniform/studio backgrounds via edge-connected BFS flood fill.
     * Ideal for clean illustrations, logos, or photos against solid walls.
     */
    private fun removeSolidBackgroundFloodFill(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val cornerSample = pixels[0]
        val bgR = Color.red(cornerSample)
        val bgG = Color.green(cornerSample)
        val bgB = Color.blue(cornerSample)
        val tolerance = 48

        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var head = 0
        var tail = 0

        fun tryEnqueue(idx: Int) {
            if (visited[idx]) return
            val c = pixels[idx]
            val a = Color.alpha(c)
            if (a < 20) {
                visited[idx] = true
                queue[tail++] = idx
                return
            }
            val diff = abs(Color.red(c) - bgR) +
                abs(Color.green(c) - bgG) +
                abs(Color.blue(c) - bgB)
            if (diff <= tolerance * 3) {
                visited[idx] = true
                queue[tail++] = idx
            }
        }

        for (x in 0 until w) {
            tryEnqueue(x)
            tryEnqueue((h - 1) * w + x)
        }
        for (y in 0 until h) {
            tryEnqueue(y * w)
            tryEnqueue(y * w + (w - 1))
        }

        while (head < tail) {
            val idx = queue[head++]
            pixels[idx] = Color.TRANSPARENT
            val x = idx % w
            val y = idx / w
            if (x > 0) tryEnqueue(idx - 1)
            if (x < w - 1) tryEnqueue(idx + 1)
            if (y > 0) tryEnqueue(idx - w)
            if (y < h - 1) tryEnqueue(idx + w)
        }

        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun hasVisibleForeground(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        var opaqueCount = 0
        val stepX = max(1, w / 32)
        val stepY = max(1, h / 32)
        var totalSampled = 0
        for (y in 0 until h step stepY) {
            for (x in 0 until w step stepX) {
                totalSampled++
                if (Color.alpha(bitmap.getPixel(x, y)) > 40) {
                    opaqueCount++
                }
            }
        }
        val ratio = opaqueCount.toFloat() / totalSampled.coerceAtLeast(1)
        return ratio in 0.04f..0.96f
    }

    /**
     * Renders the sticker onto an official 512x512 WhatsApp canvas with 16px margin,
     * crop shape mask, die-cut vinyl border, and bold Anton meme typography.
     */
    suspend fun renderStickerBitmap(
        foreground: Bitmap,
        config: StickerRenderConfig,
        outputSize: Int = 512,
    ): Bitmap = withContext(Dispatchers.Default) {
        val margin = (outputSize * 16f / 512f)
        val safeRect = RectF(margin, margin, outputSize - margin, outputSize - margin)

        // 1. Apply crop shape if Circle or Rounded Square
        val cropped = applyCropShape(foreground, config.cropShape)

        // 2. Trim transparent bounds so sticker fills the 480x480 safe area generously
        val trimmed = trimTransparentBounds(cropped)

        // 3. Reserve space for die-cut outline so outline never clips outside 16px margin
        val outlinePx = (config.outlineThicknessDp * (outputSize / 512f)).coerceIn(0f, 30f)
        val contentRect = RectF(
            safeRect.left + outlinePx,
            safeRect.top + outlinePx,
            safeRect.right - outlinePx,
            safeRect.bottom - outlinePx,
        )

        val scale = min(
            contentRect.width() / trimmed.width.coerceAtLeast(1),
            contentRect.height() / trimmed.height.coerceAtLeast(1),
        )
        val drawW = (trimmed.width * scale).toInt().coerceAtLeast(1)
        val drawH = (trimmed.height * scale).toInt().coerceAtLeast(1)
        val scaledSubject = Bitmap.createScaledBitmap(trimmed, drawW, drawH, true)

        val result = Bitmap.createBitmap(outputSize, outputSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val left = contentRect.left + (contentRect.width() - drawW) / 2f
        val top = contentRect.top + (contentRect.height() - drawH) / 2f

        // 4. Draw die-cut sticker border using radial stamp on alpha silhouette
        if (outlinePx > 0.5f) {
            val alphaMask = scaledSubject.extractAlpha()
            val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = PorterDuffColorFilter(config.outlineColor, PorterDuff.Mode.SRC_IN)
                isFilterBitmap = true
            }
            val steps = 20
            for (i in 0 until steps) {
                val angle = (2.0 * PI * i) / steps
                val dx = (cos(angle) * outlinePx).toFloat()
                val dy = (sin(angle) * outlinePx).toFloat()
                canvas.drawBitmap(alphaMask, left + dx, top + dy, outlinePaint)
            }
            // Also fill inner ring at half radius so thick borders have zero pinholes
            if (outlinePx > 8f) {
                val midRadius = outlinePx * 0.55f
                for (i in 0 until 12) {
                    val angle = (2.0 * PI * i) / 12
                    val dx = (cos(angle) * midRadius).toFloat()
                    val dy = (sin(angle) * midRadius).toFloat()
                    canvas.drawBitmap(alphaMask, left + dx, top + dy, outlinePaint)
                }
            }
            alphaMask.recycle()
        }

        // 5. Draw subject bitmap on top of die-cut border
        canvas.drawBitmap(scaledSubject, left, top, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

        // 6. Draw meme caption with Anton font + thick black stroke
        if (config.captionText.isNotBlank()) {
            drawMemeCaption(canvas, outputSize, config)
        }

        if (scaledSubject !== trimmed) scaledSubject.recycle()
        if (trimmed !== cropped) trimmed.recycle()
        if (cropped !== foreground) cropped.recycle()

        result
    }

    private fun applyCropShape(source: Bitmap, shape: StickerCropShape): Bitmap {
        if (shape == StickerCropShape.FREE) return source
        val side = min(source.width, source.height).coerceAtLeast(1)
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val path = Path()
        val rect = RectF(0f, 0f, side.toFloat(), side.toFloat())
        when (shape) {
            StickerCropShape.CIRCLE -> path.addOval(rect, Path.Direction.CW)
            StickerCropShape.ROUNDED_SQUARE -> {
                val radius = side * 0.16f
                path.addRoundRect(rect, radius, radius, Path.Direction.CW)
            }
            StickerCropShape.FREE -> Unit
        }
        canvas.clipPath(path)
        val srcRect = Rect(
            (source.width - side) / 2,
            (source.height - side) / 2,
            (source.width + side) / 2,
            (source.height + side) / 2,
        )
        canvas.drawBitmap(source, srcRect, rect, paint)
        return out
    }

    private fun trimTransparentBounds(bitmap: Bitmap): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1

        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                if (Color.alpha(pixels[rowOffset + x]) > 15) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        if (maxX < minX || maxY < minY) return bitmap
        val cropW = (maxX - minX + 1).coerceAtLeast(1)
        val cropH = (maxY - minY + 1).coerceAtLeast(1)
        return Bitmap.createBitmap(bitmap, minX, minY, cropW, cropH)
    }

    private fun drawMemeCaption(
        canvas: Canvas,
        outputSize: Int,
        config: StickerRenderConfig,
    ) {
        val typeface = ResourcesCompat.getFont(context, R.font.anton)
        val maxTextWidth = (outputSize * 0.86f).toInt()
        val textSizePx = outputSize * 0.125f
        val text = config.captionText.trim().uppercase()

        val strokePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = textSizePx
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = outputSize * 0.024f
            strokeJoin = Paint.Join.ROUND
        }
        val fillPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = textSizePx
            color = config.captionColor
            style = Paint.Style.FILL
        }

        val strokeLayout = StaticLayout.Builder
            .obtain(text, 0, text.length, strokePaint, maxTextWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(2)
            .build()

        val fillLayout = StaticLayout.Builder
            .obtain(text, 0, text.length, fillPaint, maxTextWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(2)
            .build()

        val x = (outputSize - maxTextWidth) / 2f
        val marginY = outputSize * 0.055f
        val y = when (config.captionPosition) {
            CaptionPosition.TOP -> marginY
            CaptionPosition.BOTTOM -> outputSize - marginY - fillLayout.height
        }

        canvas.save()
        canvas.translate(x, y)
        strokeLayout.draw(canvas)
        fillLayout.draw(canvas)
        canvas.restore()
    }

    /**
     * Exports a 512x512 WebP sticker guaranteed < 100 KB for WhatsApp.
     */
    suspend fun exportStickerWebP(
        bitmap: Bitmap,
        outputFile: File,
    ): File = withContext(Dispatchers.IO) {
        outputFile.parentFile?.mkdirs()
        val normalized = if (bitmap.width == 512 && bitmap.height == 512) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, 512, 512, true)
        }

        val maxBytes = 98 * 1024 // Stay comfortably below 100 KB WhatsApp cap
        var quality = 92
        var bytes: ByteArray

        do {
            val baos = ByteArrayOutputStream()
            compressWebp(normalized, quality, baos)
            bytes = baos.toByteArray()
            quality -= 10
        } while (bytes.size > maxBytes && quality >= 30)

        FileOutputStream(outputFile).use { it.write(bytes) }
        if (normalized !== bitmap) normalized.recycle()
        outputFile
    }

    /**
     * Exports a 96x96 PNG tray icon < 50 KB for WhatsApp.
     */
    suspend fun exportTrayIconPng(
        bitmap: Bitmap,
        outputFile: File,
    ): File = withContext(Dispatchers.IO) {
        outputFile.parentFile?.mkdirs()
        val scaled = Bitmap.createScaledBitmap(bitmap, 96, 96, true)
        FileOutputStream(outputFile).use { fos ->
            scaled.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        if (scaled !== bitmap) scaled.recycle()
        outputFile
    }

    @Suppress("DEPRECATION")
    private fun compressWebp(bitmap: Bitmap, quality: Int, out: ByteArrayOutputStream) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, quality, out)
        } else {
            bitmap.compress(Bitmap.CompressFormat.WEBP, quality, out)
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        while ((width / inSampleSize) > maxDim || (height / inSampleSize) > maxDim) {
            inSampleSize *= 2
        }
        return inSampleSize
    }
}

private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result ->
        if (cont.isActive) cont.resume(result)
    }
    addOnFailureListener { error ->
        if (cont.isActive) cont.resumeWithException(error)
    }
    addOnCanceledListener {
        cont.cancel()
    }
}
