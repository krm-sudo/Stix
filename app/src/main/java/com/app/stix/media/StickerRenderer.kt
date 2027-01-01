package com.app.stix.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import androidx.core.content.res.ResourcesCompat
import androidx.exifinterface.media.ExifInterface
import com.app.stix.R
import com.app.stix.data.CropRatio
import com.app.stix.data.CropShape
import com.app.stix.data.StickerRepository
import com.app.stix.data.TextOverlay
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min

object StickerRenderer {
    const val STICKER_SIZE = 512
    const val MAX_STATIC_BYTES = 98 * 1024 // Safe margin under WhatsApp 100 KB limit

    private val typefaceCache = ConcurrentHashMap<String, Typeface>()

    /**
     * Memory-safe image decoder with EXIF orientation correction (prevents OOM & rotated camera photos).
     */
    fun decodeSampledBitmapWithExif(context: Context, uri: Uri, maxDim: Int = 1024): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            val longest = max(bounds.outWidth, bounds.outHeight)
            while (longest / (sampleSize * 2) >= maxDim) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return null

            val orientation = try {
                context.contentResolver.openInputStream(uri)?.use {
                    ExifInterface(it).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            } catch (_: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }

            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    matrix.postRotate(90f)
                    matrix.postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    matrix.postRotate(270f)
                    matrix.postScale(-1f, 1f)
                }
                else -> return raw
            }
            val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
            if (rotated != raw) raw.recycle()
            rotated
        } catch (_: Exception) {
            null
        }
    }

    fun renderFrame(
        context: Context,
        source: Bitmap,
        ratio: CropRatio,
        shape: CropShape,
        cornerRadiusPx: Float,
        freehandPoints: List<Pair<Float, Float>>,
        overlays: List<TextOverlay>,
        repository: StickerRepository,
        cropScale: Float = 1f,
        cropOffsetX: Float = 0f,
        cropOffsetY: Float = 0f
    ): Bitmap {
        val output = Bitmap.createBitmap(STICKER_SIZE, STICKER_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)

        val srcW = source.width.coerceAtLeast(1).toFloat()
        val srcH = source.height.coerceAtLeast(1).toFloat()
        val canvasF = STICKER_SIZE.toFloat()

        val baseScale: Float
        val clipRect: RectF
        if (ratio == CropRatio.SQUARE) {
            baseScale = max(canvasF / srcW, canvasF / srcH)
            clipRect = RectF(0f, 0f, canvasF, canvasF)
        } else {
            baseScale = min(canvasF / srcW, canvasF / srcH)
            val outW = srcW * baseScale
            val outH = srcH * baseScale
            val dx = (canvasF - outW) / 2f
            val dy = (canvasF - outH) / 2f
            clipRect = RectF(dx, dy, dx + outW, dy + outH)
        }

        val safeZoom = cropScale.coerceIn(0.5f, 5.0f)
        val totalScale = baseScale * safeZoom
        val drawMatrix = Matrix().apply {
            postTranslate(-srcW / 2f, -srcH / 2f)
            postScale(totalScale, totalScale)
            postTranslate(
                canvasF / 2f + cropOffsetX * canvasF,
                canvasF / 2f + cropOffsetY * canvasF
            )
        }

        val layerId = canvas.saveLayer(0f, 0f, canvasF, canvasF, null)
        val clipPath = buildClipPath(clipRect, shape, cornerRadiusPx, freehandPoints)
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
        canvas.drawPath(clipPath, maskPaint)

        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        }
        canvas.drawBitmap(source, drawMatrix, imgPaint)
        canvas.restoreToCount(layerId)

        for (overlay in overlays) {
            if (overlay.text.isBlank()) continue
            drawTextOverlay(context, canvas, overlay, repository)
        }

        return output
    }

    private fun buildClipPath(
        dstRect: RectF,
        shape: CropShape,
        cornerRadiusPx: Float,
        freehandPoints: List<Pair<Float, Float>>
    ): Path {
        val path = Path()
        when (shape) {
            CropShape.RECT -> path.addRect(dstRect, Path.Direction.CW)
            CropShape.ROUNDED -> {
                val r = cornerRadiusPx.coerceIn(0f, min(dstRect.width(), dstRect.height()) / 2f)
                path.addRoundRect(dstRect, r, r, Path.Direction.CW)
            }
            CropShape.CIRCLE -> {
                val cx = dstRect.centerX()
                val cy = dstRect.centerY()
                val rad = min(dstRect.width(), dstRect.height()) / 2f
                path.addCircle(cx, cy, rad, Path.Direction.CW)
            }
            CropShape.FREEHAND -> {
                if (freehandPoints.size >= 3) {
                    val first = freehandPoints.first()
                    path.moveTo(first.first * STICKER_SIZE, first.second * STICKER_SIZE)
                    for (i in 1 until freehandPoints.size) {
                        val pt = freehandPoints[i]
                        path.lineTo(pt.first * STICKER_SIZE, pt.second * STICKER_SIZE)
                    }
                    path.close()
                } else {
                    path.addRect(dstRect, Path.Direction.CW)
                }
            }
        }
        return path
    }

    private fun drawTextOverlay(context: Context, canvas: Canvas, overlay: TextOverlay, repository: StickerRepository) {
        val tf = resolveTypeface(context, overlay.fontId, repository)
        val baseSize = 54f * overlay.scale.coerceIn(0.35f, 3.2f)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            textSize = baseSize
            textAlign = Paint.Align.CENTER
            style = Paint.Style.STROKE
            strokeWidth = (baseSize * 0.16f).coerceIn(4f, 16f)
            strokeJoin = Paint.Join.ROUND
            color = overlay.strokeColor
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            textSize = baseSize
            textAlign = Paint.Align.CENTER
            style = Paint.Style.FILL
            color = overlay.textColor
        }

        val cx = overlay.normX * STICKER_SIZE
        val cy = overlay.normY * STICKER_SIZE
        val lines = overlay.text.split("\n")
        val lineHeight = baseSize * 1.15f
        val startY = -((lines.size - 1) * lineHeight) / 2f - (fillPaint.descent() + fillPaint.ascent()) / 2f

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(overlay.rotation)
        lines.forEachIndexed { idx, line ->
            val y = startY + idx * lineHeight
            canvas.drawText(line, 0f, y, strokePaint)
            canvas.drawText(line, 0f, y, fillPaint)
        }
        canvas.restore()
    }

    fun resolveTypeface(context: Context, fontId: String, repository: StickerRepository): Typeface {
        return typefaceCache.getOrPut(fontId) {
            val fallback = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            when {
                fontId == "meme_anton" -> runCatching { ResourcesCompat.getFont(context, R.font.meme_anton) }.getOrNull() ?: fallback
                fontId == "meme_bangers" -> runCatching { ResourcesCompat.getFont(context, R.font.meme_bangers) }.getOrNull() ?: fallback
                fontId == "meme_titan" -> runCatching { ResourcesCompat.getFont(context, R.font.meme_titan) }.getOrNull() ?: fallback
                fontId == "meme_luckiest" -> runCatching { ResourcesCompat.getFont(context, R.font.meme_luckiest) }.getOrNull() ?: fallback
                fontId == "meme_marker" -> runCatching { ResourcesCompat.getFont(context, R.font.meme_marker) }.getOrNull() ?: fallback
                fontId == "meme_comic" -> runCatching { ResourcesCompat.getFont(context, R.font.meme_comic) }.getOrNull() ?: fallback
                fontId == "serif_bold" -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
                fontId == "mono_bold" -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                fontId.startsWith("file:") -> {
                    val fn = fontId.removePrefix("file:")
                    val f = repository.getFontFile(fn)
                    if (f.exists()) {
                        try {
                            Typeface.createFromFile(f)
                        } catch (_: Exception) {
                            fallback
                        }
                    } else {
                        fallback
                    }
                }
                else -> runCatching { ResourcesCompat.getFont(context, R.font.meme_anton) }.getOrNull() ?: fallback
            }
        }
    }

    fun compressWebpBytes(bitmap: Bitmap, quality: Int): ByteArray {
        val baos = ByteArrayOutputStream()
        val fmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
        bitmap.compress(fmt, quality, baos)
        return baos.toByteArray()
    }

    fun saveStaticStickerWebp(bitmap: Bitmap, outFile: File): Boolean {
        var quality = 90
        var bytes = compressWebpBytes(bitmap, quality)
        while (bytes.size > MAX_STATIC_BYTES && quality > 14) {
            quality -= 8
            bytes = compressWebpBytes(bitmap, quality)
        }
        FileOutputStream(outFile).use { it.write(bytes) }
        return bytes.size <= 100 * 1024
    }
}
