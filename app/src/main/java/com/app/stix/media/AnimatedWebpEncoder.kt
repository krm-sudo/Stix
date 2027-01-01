package com.app.stix.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.app.stix.data.CropRatio
import com.app.stix.data.CropShape
import com.app.stix.data.StickerRepository
import com.app.stix.data.TextOverlay
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * High-quality single-pass Pure-Kotlin Animated WebP (RIFF VP8X + ANIM + ANMF) encoder.
 * - Uses OPTION_CLOSEST exact frame decoding at 10-15 FPS (zero keyframe stutter).
 * - Decodes at 640px and bilinear-downscales to 512px for crisp text and edges.
 * - Binary-searches the highest WebP quality (q=12..84) that fits under 488 KB at full FPS
 *   so every KB of WhatsApp's 500 KB budget goes into visual sharpness.
 * - Aligned 1:1 with AudioTranscoder.MAX_SOUND_MS (9.5s).
 */
object AnimatedWebpEncoder {
    private const val MAX_ANIM_BYTES = 488 * 1024 // Safe margin under WhatsApp 500 KB hard limit
    private const val DECODE_SUPERSAMPLE_PX = 640
    const val MAX_VIDEO_MS = 9_500L // Aligned 1:1 with AudioTranscoder.MAX_SOUND_MS (WhatsApp max 10s)

    data class EncodeResult(
        val success: Boolean,
        val previewFrame: Bitmap?,
        val sizeBytes: Int,
        val error: String? = null
    )

    fun encodeVideoToAnimatedWebp(
        context: Context,
        videoUri: Uri,
        startMs: Long,
        endMs: Long,
        ratio: CropRatio,
        shape: CropShape,
        cornerRadiusPx: Float,
        freehandPoints: List<Pair<Float, Float>>,
        overlays: List<TextOverlay>,
        repository: StickerRepository,
        outFile: File,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): EncodeResult {
        val retriever = MediaMetadataRetriever()
        val renderedFrames = ArrayList<Bitmap>()
        var previewFrame: Bitmap? = null

        return try {
            onProgress(0.04f, "Membaca info video...")
            retriever.setDataSource(context, videoUri)
            val totalDurMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 3000L
            val safeStart = startMs.coerceIn(0L, (totalDurMs - 300L).coerceAtLeast(0L))
            val safeEnd = endMs.coerceIn(safeStart + 300L, minOf(totalDurMs, safeStart + MAX_VIDEO_MS))
            val clipDurMs = (safeEnd - safeStart).coerceAtLeast(400L)

            // Smooth 10-15 FPS target based on clip length (capped at 88 frames for fast export)
            val targetFps = when {
                clipDurMs <= 3_500L -> 15
                clipDurMs <= 6_000L -> 12
                else -> 10
            }
            val targetFrames = ((clipDurMs * targetFps) / 1000L).toInt().coerceIn(12, 88)
            val hasTransparency = !(ratio == CropRatio.SQUARE && shape == CropShape.RECT)

            for (i in 0 until targetFrames) {
                val timeUs = (safeStart + (clipDurMs * i) / targetFrames.coerceAtLeast(1)) * 1000L
                val raw = extractExactFrame(retriever, timeUs) ?: continue
                val rendered = StickerRenderer.renderFrame(
                    context = context,
                    source = raw,
                    ratio = ratio,
                    shape = shape,
                    cornerRadiusPx = cornerRadiusPx,
                    freehandPoints = freehandPoints,
                    overlays = overlays,
                    repository = repository
                )
                raw.recycle()
                rendered.setHasAlpha(hasTransparency)
                if (previewFrame == null) {
                    previewFrame = rendered.copy(Bitmap.Config.ARGB_8888, false)
                }
                renderedFrames.add(rendered)
                val p = 0.06f + 0.56f * ((i + 1).toFloat() / targetFrames.toFloat())
                onProgress(p, "Membaca frame ${i + 1}/$targetFrames")
            }

            if (renderedFrames.isEmpty()) {
                return EncodeResult(false, previewFrame, 0, "Gagal membaca frame video")
            }

            onProgress(0.66f, "Mengoptimalkan kualitas WebP...")

            // Try frame retention tiers: 100% frames -> 75% frames -> 50% frames -> 33% frames
            val retentionPlans = listOf(1.0f, 0.75f, 0.50f, 0.34f)
            var bestOverall: ByteArray? = null

            for ((planIdx, keepRatio) in retentionPlans.withIndex()) {
                val selectedFrames = selectUniformFrames(renderedFrames, keepRatio)
                if (selectedFrames.isEmpty()) continue
                val frameDurMs = (clipDurMs / selectedFrames.size.coerceAtLeast(1)).toInt().coerceIn(40, 2000)

                // Binary search highest WebP quality in [14..84] that fits under MAX_ANIM_BYTES
                var lo = 14
                var hi = 84
                var bestForPlan: ByteArray? = null

                // Quick ceiling check at hi first (fast path for short clips)
                val topBytes = encodeFrameSet(selectedFrames, hi, frameDurMs)
                if (topBytes != null && topBytes.size <= MAX_ANIM_BYTES) {
                    bestOverall = topBytes
                    break
                }

                // Quick floor check at lo: if even q=14 exceeds budget, move to next retention plan
                val floorBytes = encodeFrameSet(selectedFrames, lo, frameDurMs)
                if (floorBytes != null && floorBytes.size <= MAX_ANIM_BYTES) {
                    bestForPlan = floorBytes
                    var iter = 0
                    while (lo <= hi && iter < 5) {
                        val mid = (lo + hi) / 2
                        val candidate = encodeFrameSet(selectedFrames, mid, frameDurMs)
                        iter++
                        val prog = 0.68f + 0.28f * ((planIdx * 5 + iter).toFloat() / 12f).coerceIn(0f, 1f)
                        if (candidate != null && candidate.size <= MAX_ANIM_BYTES) {
                            bestForPlan = candidate
                            onProgress(prog, "Kualitas q=$mid (${candidate.size / 1024} KB)...")
                            lo = mid + 1
                        } else {
                            if (candidate != null) {
                                onProgress(prog, "Menyesuaikan ukuran (${candidate.size / 1024} KB)...")
                            }
                            hi = mid - 1
                        }
                    }
                    bestOverall = bestForPlan
                    break
                } else if (floorBytes != null && (bestOverall == null || floorBytes.size < bestOverall.size)) {
                    bestOverall = floorBytes
                }
            }

            val finalBytes = bestOverall
                ?: return EncodeResult(false, previewFrame, 0, "Gagal menyusun animasi WebP")
            if (finalBytes.size > 500 * 1024) {
                return EncodeResult(
                    false,
                    previewFrame,
                    finalBytes.size,
                    "Ukuran animasi (${finalBytes.size / 1024} KB) melebihi batas 500 KB WhatsApp"
                )
            }

            FileOutputStream(outFile).use { it.write(finalBytes) }
            onProgress(0.98f, "Animasi siap (${finalBytes.size / 1024} KB)")
            EncodeResult(true, previewFrame, finalBytes.size)
        } catch (e: Exception) {
            EncodeResult(false, previewFrame, 0, e.message ?: "Gagal memproses video")
        } finally {
            renderedFrames.forEach { bmp ->
                try {
                    if (!bmp.isRecycled) bmp.recycle()
                } catch (_: Exception) {
                }
            }
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun selectUniformFrames(frames: List<Bitmap>, keepRatio: Float): List<Bitmap> {
        if (keepRatio >= 0.99f || frames.size <= 4) return frames
        val targetCount = (frames.size * keepRatio).toInt().coerceIn(4, frames.size)
        val out = ArrayList<Bitmap>(targetCount)
        for (i in 0 until targetCount) {
            val srcIdx = ((i.toLong() * frames.size) / targetCount).toInt().coerceIn(0, frames.lastIndex)
            out.add(frames[srcIdx])
        }
        return out
    }

    private fun encodeFrameSet(frames: List<Bitmap>, quality: Int, frameDurationMs: Int): ByteArray? {
        val payloads = ArrayList<ByteArray>(frames.size)
        var anyAlpha = false
        for (bmp in frames) {
            val webp = StickerRenderer.compressWebpBytes(bmp, quality)
            val (payload, hasAlpha) = extractFramePayload(webp)
            if (payload.isNotEmpty()) {
                payloads.add(payload)
                if (hasAlpha) anyAlpha = true
            }
        }
        if (payloads.isEmpty()) return null
        return muxAnimatedWebp(
            width = StickerRenderer.STICKER_SIZE,
            height = StickerRenderer.STICKER_SIZE,
            frameDurationMs = frameDurationMs,
            framePayloads = payloads,
            hasAlpha = anyAlpha
        )
    }

    fun encodeStaticBitmapAsAnimatedWebp(rendered: Bitmap, outFile: File): EncodeResult {
        return try {
            var quality = 88
            var bestBytes: ByteArray? = null
            while (quality >= 20) {
                val single = StickerRenderer.compressWebpBytes(rendered, quality)
                val (payload, hasAlpha) = extractFramePayload(single)
                if (payload.isNotEmpty()) {
                    val muxed = muxAnimatedWebp(
                        width = StickerRenderer.STICKER_SIZE,
                        height = StickerRenderer.STICKER_SIZE,
                        frameDurationMs = 500,
                        framePayloads = listOf(payload, payload),
                        hasAlpha = hasAlpha
                    )
                    bestBytes = muxed
                    if (muxed.size <= MAX_ANIM_BYTES) break
                }
                quality -= 10
            }
            val finalBytes = bestBytes ?: return EncodeResult(false, null, 0, "Gagal mengemas stiker")
            FileOutputStream(outFile).use { it.write(finalBytes) }
            EncodeResult(true, rendered.copy(Bitmap.Config.ARGB_8888, false), finalBytes.size)
        } catch (e: Exception) {
            EncodeResult(false, null, 0, e.message ?: "Gagal mengemas stiker")
        }
    }

    /**
     * Decodes exact timestamp frames via OPTION_CLOSEST at 640px supersampling so bilinear
     * downscaling to 512px keeps text and edges sharp with zero keyframe stutter.
     */
    private fun extractExactFrame(retriever: MediaMetadataRetriever, timeUs: Long): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            retriever.getScaledFrameAtTime(
                timeUs,
                MediaMetadataRetriever.OPTION_CLOSEST,
                DECODE_SUPERSAMPLE_PX,
                DECODE_SUPERSAMPLE_PX
            ) ?: retriever.getScaledFrameAtTime(
                timeUs,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                DECODE_SUPERSAMPLE_PX,
                DECODE_SUPERSAMPLE_PX
            )
        } else {
            retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        }
    }

    private fun extractFramePayload(singleWebp: ByteArray): Pair<ByteArray, Boolean> {
        if (singleWebp.size < 16) return ByteArray(0) to false
        val out = ByteArrayOutputStream()
        var hasAlpha = false
        var pos = 12
        while (pos + 8 <= singleWebp.size) {
            val tag = String(singleWebp, pos, 4, Charsets.US_ASCII)
            val chunkSize = readLe32(singleWebp, pos + 4)
            val paddedSize = chunkSize + (chunkSize and 1)
            val total = 8 + paddedSize
            if (pos + total > singleWebp.size) break
            if (tag == "ALPH" || tag == "VP8 " || tag == "VP8L") {
                if (tag == "ALPH" || tag == "VP8L") hasAlpha = true
                out.write(singleWebp, pos, total)
            }
            pos += total
        }
        return out.toByteArray() to hasAlpha
    }

    private fun muxAnimatedWebp(
        width: Int,
        height: Int,
        frameDurationMs: Int,
        framePayloads: List<ByteArray>,
        hasAlpha: Boolean
    ): ByteArray {
        val body = ByteArrayOutputStream()

        val vp8x = ByteArray(10)
        // Bit 1 (0x02) = Animation, Bit 4 (0x10) = Alpha
        vp8x[0] = if (hasAlpha) 0x12.toByte() else 0x02.toByte()
        writeLe24(vp8x, 4, width - 1)
        writeLe24(vp8x, 7, height - 1)
        writeChunk(body, "VP8X", vp8x)

        val anim = ByteArray(6)
        writeChunk(body, "ANIM", anim)

        for (payload in framePayloads) {
            val anmfData = ByteArrayOutputStream(16 + payload.size)
            val header = ByteArray(16)
            writeLe24(header, 6, width - 1)
            writeLe24(header, 9, height - 1)
            writeLe24(header, 12, frameDurationMs.coerceIn(20, 10000))
            header[15] = 0x03
            anmfData.write(header)
            anmfData.write(payload)
            writeChunk(body, "ANMF", anmfData.toByteArray())
        }

        val bodyBytes = body.toByteArray()
        val riff = ByteArrayOutputStream(12 + bodyBytes.size)
        riff.write("RIFF".toByteArray(Charsets.US_ASCII))
        riff.write(le32Bytes(4 + bodyBytes.size))
        riff.write("WEBP".toByteArray(Charsets.US_ASCII))
        riff.write(bodyBytes)
        return riff.toByteArray()
    }

    private fun writeChunk(out: ByteArrayOutputStream, fourCc: String, data: ByteArray) {
        out.write(fourCc.toByteArray(Charsets.US_ASCII))
        out.write(le32Bytes(data.size))
        out.write(data)
        if ((data.size and 1) == 1) {
            out.write(0)
        }
    }

    private fun writeLe24(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 2] = ((value ushr 16) and 0xFF).toByte()
    }

    private fun le32Bytes(value: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()

    private fun readLe32(buf: ByteArray, offset: Int): Int =
        ByteBuffer.wrap(buf, offset, 4).order(ByteOrder.LITTLE_ENDIAN).int
}
