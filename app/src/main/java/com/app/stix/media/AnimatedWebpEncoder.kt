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
 * Pure-Kotlin Animated WebP (RIFF VP8X + ANIM + ANMF) encoder supporting up to 60s video clips.
 * - Uses duration-adaptive FPS presets matching getSyncedPresets():
 *     <= 7s   : 18 -> 15 -> 13 -> 11 fps
 *     8-18s   : 14 -> 12 -> 11 -> 9 -> 8 fps
 *     19-35s  : 12 -> 10 -> 9 -> 8 -> 7 fps
 *     > 35s   : 10 -> 9 -> 8 -> 7 -> 6 fps (up to 60s)
 * - Streams frames with immediate Bitmap recycling so 60s clips never OOM.
 * - Fits cleanly within MAX_ANIM_BYTES (920 KB) with automatic FPS + quality fallback.
 */
object AnimatedWebpEncoder {
    private const val MAX_ANIM_BYTES = 920 * 1024
    private const val DECODE_SUPERSAMPLE_PX = 640
    const val MAX_VIDEO_MS = 60_000L

    data class EncodeResult(
        val success: Boolean,
        val previewFrame: Bitmap?,
        val sizeBytes: Int,
        val error: String? = null
    )

    fun getSyncedPresets(seconds: Double): List<Int> = when {
        seconds <= 7.0 -> listOf(18, 15, 13, 11)
        seconds <= 18.0 -> listOf(14, 12, 11, 9, 8)
        seconds <= 35.0 -> listOf(12, 10, 9, 8, 7)
        else -> listOf(10, 9, 8, 7, 6)
    }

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
        cropScale: Float = 1f,
        cropOffsetX: Float = 0f,
        cropOffsetY: Float = 0f,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): EncodeResult {
        val retriever = MediaMetadataRetriever()
        var previewFrame: Bitmap? = null

        return try {
            onProgress(0.03f, "Membaca info video...")
            retriever.setDataSource(context, videoUri)
            val totalDurMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 3000L
            val safeStart = startMs.coerceIn(0L, (totalDurMs - 300L).coerceAtLeast(0L))
            val safeEnd = endMs.coerceIn(safeStart + 300L, minOf(totalDurMs, safeStart + MAX_VIDEO_MS))
            val clipDurMs = (safeEnd - safeStart).coerceAtLeast(400L)
            val clipSeconds = clipDurMs / 1000.0
            val fpsPresets = getSyncedPresets(clipSeconds)
            val hasTransparency = !(ratio == CropRatio.SQUARE && shape == CropShape.RECT && cropScale >= 0.99f && cropOffsetX == 0f && cropOffsetY == 0f)

            var bestOverall: ByteArray? = null

            // Streaming pass per FPS preset (recycles every Bitmap immediately -> zero OOM even at 60s)
            for ((presetIdx, fps) in fpsPresets.withIndex()) {
                val targetFrames = ((clipDurMs * fps) / 1000L).toInt().coerceIn(8, 360)
                val frameDurMs = (clipDurMs / targetFrames.coerceAtLeast(1)).toInt().coerceIn(33, 2000)

                // Estimate smart starting quality from per-frame byte budget
                val bytesPerFrameBudget = MAX_ANIM_BYTES / targetFrames.coerceAtLeast(1)
                val baseQuality = when {
                    bytesPerFrameBudget >= 14_000 -> 78
                    bytesPerFrameBudget >= 9_000 -> 66
                    bytesPerFrameBudget >= 6_000 -> 54
                    bytesPerFrameBudget >= 4_000 -> 42
                    bytesPerFrameBudget >= 2_800 -> 30
                    bytesPerFrameBudget >= 2_000 -> 22
                    else -> 14
                }
                val qualitySteps = listOf(baseQuality, (baseQuality - 16).coerceAtLeast(10)).distinct()

                for (q in qualitySteps) {
                    val payloads = ArrayList<ByteArray>(targetFrames)
                    var anyAlpha = false
                    var runningSize = 64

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
                            repository = repository,
                            cropScale = cropScale,
                            cropOffsetX = cropOffsetX,
                            cropOffsetY = cropOffsetY
                        )
                        raw.recycle()
                        rendered.setHasAlpha(hasTransparency)
                        if (previewFrame == null) {
                            previewFrame = rendered.copy(Bitmap.Config.ARGB_8888, false)
                        }

                        val singleWebp = StickerRenderer.compressWebpBytes(rendered, q)
                        rendered.recycle()

                        val (payload, hasAlpha) = extractFramePayload(singleWebp)
                        if (payload.isNotEmpty()) {
                            payloads.add(payload)
                            if (hasAlpha) anyAlpha = true
                            runningSize += 24 + payload.size
                        }

                        val stepFrac = (i + 1).toFloat() / targetFrames.toFloat()
                        val overallProg = (0.06f + 0.88f * ((presetIdx + stepFrac) / fpsPresets.size.toFloat())).coerceIn(0.06f, 0.95f)
                        onProgress(overallProg, "${fps}fps q=$q • frame ${i + 1}/$targetFrames")

                        // Early-abort this pass if already way over budget (except on the final fallback preset)
                        val isLastAttempt = presetIdx == fpsPresets.lastIndex && q == qualitySteps.last()
                        if (!isLastAttempt && runningSize > MAX_ANIM_BYTES + 48 * 1024) {
                            break
                        }
                    }

                    if (payloads.size == targetFrames || (presetIdx == fpsPresets.lastIndex && payloads.isNotEmpty())) {
                        val muxed = muxAnimatedWebp(
                            width = StickerRenderer.STICKER_SIZE,
                            height = StickerRenderer.STICKER_SIZE,
                            frameDurationMs = frameDurMs,
                            framePayloads = payloads,
                            hasAlpha = anyAlpha
                        )
                        if (bestOverall == null || muxed.size < bestOverall.size) {
                            bestOverall = muxed
                        }
                        if (muxed.size <= MAX_ANIM_BYTES) {
                            bestOverall = muxed
                            break
                        }
                    }
                }

                if (bestOverall != null && bestOverall.size <= MAX_ANIM_BYTES) {
                    break
                }
            }

            // Emergency low-FPS fallback if a very complex 60s video still exceeded 920 KB at 6fps
            if (bestOverall == null || bestOverall.size > MAX_ANIM_BYTES) {
                val emergencyFrames = ((clipDurMs * 4L) / 1000L).toInt().coerceIn(8, 220)
                val frameDurMs = (clipDurMs / emergencyFrames.coerceAtLeast(1)).toInt().coerceIn(50, 2000)
                val payloads = ArrayList<ByteArray>(emergencyFrames)
                var anyAlpha = false
                for (i in 0 until emergencyFrames) {
                    val timeUs = (safeStart + (clipDurMs * i) / emergencyFrames.coerceAtLeast(1)) * 1000L
                    val raw = extractExactFrame(retriever, timeUs) ?: continue
                    val rendered = StickerRenderer.renderFrame(
                        context = context,
                        source = raw,
                        ratio = ratio,
                        shape = shape,
                        cornerRadiusPx = cornerRadiusPx,
                        freehandPoints = freehandPoints,
                        overlays = overlays,
                        repository = repository,
                        cropScale = cropScale,
                        cropOffsetX = cropOffsetX,
                        cropOffsetY = cropOffsetY
                    )
                    raw.recycle()
                    rendered.setHasAlpha(hasTransparency)
                    if (previewFrame == null) {
                        previewFrame = rendered.copy(Bitmap.Config.ARGB_8888, false)
                    }
                    val singleWebp = StickerRenderer.compressWebpBytes(rendered, 10)
                    rendered.recycle()
                    val (payload, hasAlpha) = extractFramePayload(singleWebp)
                    if (payload.isNotEmpty()) {
                        payloads.add(payload)
                        if (hasAlpha) anyAlpha = true
                    }
                    onProgress(0.95f, "Kompresi ekstra ${i + 1}/$emergencyFrames")
                }
                if (payloads.isNotEmpty()) {
                    val muxed = muxAnimatedWebp(
                        width = StickerRenderer.STICKER_SIZE,
                        height = StickerRenderer.STICKER_SIZE,
                        frameDurationMs = frameDurMs,
                        framePayloads = payloads,
                        hasAlpha = anyAlpha
                    )
                    if (bestOverall == null || muxed.size < bestOverall.size) {
                        bestOverall = muxed
                    }
                }
            }

            val finalBytes = bestOverall
                ?: return EncodeResult(false, previewFrame, 0, "Gagal menyusun animasi WebP")
            if (finalBytes.size > MAX_ANIM_BYTES) {
                return EncodeResult(
                    false,
                    previewFrame,
                    finalBytes.size,
                    "Ukuran animasi (${finalBytes.size / 1024} KB) melebihi batas 920 KB, coba potong durasi sedikit"
                )
            }

            FileOutputStream(outFile).use { it.write(finalBytes) }
            onProgress(0.98f, "Animasi siap (${finalBytes.size / 1024} KB)")
            EncodeResult(true, previewFrame, finalBytes.size)
        } catch (e: Exception) {
            EncodeResult(false, previewFrame, 0, e.message ?: "Gagal memproses video")
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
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
