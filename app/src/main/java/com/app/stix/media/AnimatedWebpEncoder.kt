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
 * Smooth single-pass Pure-Kotlin Animated WebP (RIFF VP8X + ANIM + ANMF) encoder.
 * Uses OPTION_CLOSEST exact frame decoding (eliminating keyframe-only stutter) at 8-12 FPS,
 * aligned 1:1 with AudioTranscoder.MAX_SOUND_MS (9.5s), and prioritizes keeping full FPS
 * before frame-skipping to stay under WhatsApp's 500 KB animated sticker limit.
 */
object AnimatedWebpEncoder {
    private const val MAX_ANIM_BYTES = 485 * 1024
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

            // Smooth 8-12 FPS target based on clip length (exact frames via OPTION_CLOSEST)
            val targetFps = when {
                clipDurMs <= 4_000L -> 12
                clipDurMs <= 7_000L -> 10
                else -> 8
            }
            val targetFrames = ((clipDurMs * targetFps) / 1000L).toInt().coerceIn(10, 76)
            val baseFrameDurationMs = (clipDurMs / targetFrames.coerceAtLeast(1)).toInt().coerceIn(50, 1000)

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
                if (previewFrame == null) {
                    previewFrame = rendered.copy(Bitmap.Config.ARGB_8888, false)
                }
                renderedFrames.add(rendered)
                val p = 0.08f + 0.64f * ((i + 1).toFloat() / targetFrames.toFloat())
                onProgress(p, "Membaca frame ${i + 1}/$targetFrames")
            }

            if (renderedFrames.isEmpty()) {
                return EncodeResult(false, previewFrame, 0, "Gagal membaca frame video")
            }

            onProgress(0.75f, "Mengompres animasi WebP...")
            // Keep full FPS (step = 1) as long as possible before falling back to step = 2
            val attempts = listOf(
                Pair(1, 56),
                Pair(1, 40),
                Pair(1, 28),
                Pair(1, 20),
                Pair(1, 14),
                Pair(1, 10),
                Pair(2, 24),
                Pair(2, 14),
                Pair(3, 12)
            )

            var bestBytes: ByteArray? = null
            for ((idx, attempt) in attempts.withIndex()) {
                val (step, quality) = attempt
                val framePayloads = ArrayList<ByteArray>((renderedFrames.size / step) + 1)
                var i = 0
                while (i < renderedFrames.size) {
                    val webp = StickerRenderer.compressWebpBytes(renderedFrames[i], quality)
                    val payload = extractFramePayload(webp)
                    if (payload.isNotEmpty()) {
                        framePayloads.add(payload)
                    }
                    i += step
                }
                if (framePayloads.isEmpty()) continue
                val effectiveDur = (baseFrameDurationMs * step).coerceIn(50, 2000)
                val muxed = muxAnimatedWebp(
                    width = StickerRenderer.STICKER_SIZE,
                    height = StickerRenderer.STICKER_SIZE,
                    frameDurationMs = effectiveDur,
                    framePayloads = framePayloads
                )
                bestBytes = muxed
                onProgress(
                    0.76f + 0.20f * ((idx + 1).toFloat() / attempts.size),
                    "Menyesuaikan ukuran (${muxed.size / 1024} KB)..."
                )
                if (muxed.size <= MAX_ANIM_BYTES) break
            }

            val finalBytes = bestBytes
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
            onProgress(0.98f, "Animasi siap")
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

    fun encodeStaticBitmapAsAnimatedWebp(rendered: Bitmap, outFile: File): EncodeResult {
        return try {
            var quality = 80
            var bestBytes: ByteArray? = null
            while (quality >= 20) {
                val single = StickerRenderer.compressWebpBytes(rendered, quality)
                val payload = extractFramePayload(single)
                if (payload.isNotEmpty()) {
                    val muxed = muxAnimatedWebp(
                        width = StickerRenderer.STICKER_SIZE,
                        height = StickerRenderer.STICKER_SIZE,
                        frameDurationMs = 500,
                        framePayloads = listOf(payload, payload)
                    )
                    bestBytes = muxed
                    if (muxed.size <= MAX_ANIM_BYTES) break
                }
                quality -= 12
            }
            val finalBytes = bestBytes ?: return EncodeResult(false, null, 0, "Gagal mengemas stiker")
            FileOutputStream(outFile).use { it.write(finalBytes) }
            EncodeResult(true, rendered.copy(Bitmap.Config.ARGB_8888, false), finalBytes.size)
        } catch (e: Exception) {
            EncodeResult(false, null, 0, e.message ?: "Gagal mengemas stiker")
        }
    }

    /**
     * Decodes exact timestamp frames via OPTION_CLOSEST so video motion stays smooth
     * instead of snapping to sparse 1-3s keyframes (OPTION_CLOSEST_SYNC).
     */
    private fun extractExactFrame(retriever: MediaMetadataRetriever, timeUs: Long): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            retriever.getScaledFrameAtTime(
                timeUs,
                MediaMetadataRetriever.OPTION_CLOSEST,
                StickerRenderer.STICKER_SIZE,
                StickerRenderer.STICKER_SIZE
            ) ?: retriever.getScaledFrameAtTime(
                timeUs,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                StickerRenderer.STICKER_SIZE,
                StickerRenderer.STICKER_SIZE
            )
        } else {
            retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        }
    }

    private fun extractFramePayload(singleWebp: ByteArray): ByteArray {
        if (singleWebp.size < 16) return ByteArray(0)
        val out = ByteArrayOutputStream()
        var pos = 12
        while (pos + 8 <= singleWebp.size) {
            val tag = String(singleWebp, pos, 4, Charsets.US_ASCII)
            val chunkSize = readLe32(singleWebp, pos + 4)
            val paddedSize = chunkSize + (chunkSize and 1)
            val total = 8 + paddedSize
            if (pos + total > singleWebp.size) break
            if (tag == "ALPH" || tag == "VP8 " || tag == "VP8L") {
                out.write(singleWebp, pos, total)
            }
            pos += total
        }
        return out.toByteArray()
    }

    private fun muxAnimatedWebp(
        width: Int,
        height: Int,
        frameDurationMs: Int,
        framePayloads: List<ByteArray>
    ): ByteArray {
        val body = ByteArrayOutputStream()

        val vp8x = ByteArray(10)
        vp8x[0] = 0x12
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
