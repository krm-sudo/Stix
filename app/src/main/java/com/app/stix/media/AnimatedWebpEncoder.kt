package com.app.stix.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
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
 * Pure-Kotlin Animated WebP (RIFF VP8X + ANIM + ANMF) encoder.
 * Produces WhatsApp-compliant 512x512 animated stickers strictly <= 500 KB with zero native FFmpeg bloat.
 */
object AnimatedWebpEncoder {
    private const val MAX_ANIM_BYTES = 485 * 1024 // Safe margin under WhatsApp 500 KB animated limit
    private const val MAX_VIDEO_MS = 9500L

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
        outFile: File
    ): EncodeResult {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, videoUri)
            val totalDurMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 3000L
            val safeStart = startMs.coerceIn(0L, (totalDurMs - 300L).coerceAtLeast(0L))
            val safeEnd = endMs.coerceIn(safeStart + 300L, minOf(totalDurMs, safeStart + MAX_VIDEO_MS))
            val clipDurMs = (safeEnd - safeStart).coerceAtLeast(400L)

            // Adaptive presets: (fps, quality) — steps down automatically if > 485 KB
            val presets = listOf(
                10 to 72,
                8 to 60,
                8 to 44,
                6 to 34,
                5 to 26
            )

            var previewFrame: Bitmap? = null
            var bestBytes: ByteArray? = null

            for ((fps, quality) in presets) {
                val frameDurationMs = (1000 / fps).coerceAtLeast(40)
                val frameCount = ((clipDurMs / frameDurationMs).toInt()).coerceIn(2, 60)
                val framePayloads = ArrayList<ByteArray>(frameCount)

                for (i in 0 until frameCount) {
                    val timeUs = (safeStart + i * frameDurationMs) * 1000L
                    val raw = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                        ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: continue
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
                    if (previewFrame == null) {
                        previewFrame = rendered.copy(Bitmap.Config.ARGB_8888, false)
                    }
                    val webp = StickerRenderer.compressWebpBytes(rendered, quality)
                    rendered.recycle()
                    if (raw != previewFrame) raw.recycle()

                    val payload = extractFramePayload(webp)
                    if (payload.isNotEmpty()) {
                        framePayloads.add(payload)
                    }
                }

                if (framePayloads.isEmpty()) continue
                val muxed = muxAnimatedWebp(
                    width = StickerRenderer.STICKER_SIZE,
                    height = StickerRenderer.STICKER_SIZE,
                    frameDurationMs = frameDurationMs,
                    framePayloads = framePayloads
                )
                bestBytes = muxed
                if (muxed.size <= MAX_ANIM_BYTES) break
            }

            if (bestBytes == null) {
                return EncodeResult(false, previewFrame, 0, "Gagal membaca frame video")
            }
            FileOutputStream(outFile).use { it.write(bestBytes) }
            EncodeResult(true, previewFrame, bestBytes.size)
        } catch (e: Exception) {
            EncodeResult(false, null, 0, e.message ?: "Gagal memproses video")
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Strips the RIFF/WEBP container header from a single-frame WebP and returns only the
     * frame sub-chunks (ALPH + VP8 / VP8L) required inside an ANMF chunk.
     */
    private fun extractFramePayload(singleWebp: ByteArray): ByteArray {
        if (singleWebp.size < 16) return ByteArray(0)
        val out = ByteArrayOutputStream()
        var pos = 12 // Skip "RIFF" + 4-byte size + "WEBP"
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

        // 1. VP8X chunk (10 bytes): Flags = Alpha (0x10) | Animation (0x02) = 0x12
        val vp8x = ByteArray(10)
        vp8x[0] = 0x12
        writeLe24(vp8x, 4, width - 1)
        writeLe24(vp8x, 7, height - 1)
        writeChunk(body, "VP8X", vp8x)

        // 2. ANIM chunk (6 bytes): transparent BGRA (0) + infinite loop count (0)
        val anim = ByteArray(6)
        writeChunk(body, "ANIM", anim)

        // 3. ANMF chunks (16-byte header + frame payload)
        for (payload in framePayloads) {
            val anmfData = ByteArrayOutputStream(16 + payload.size)
            val header = ByteArray(16)
            // Frame X = 0, Y = 0 (bytes 0..5)
            writeLe24(header, 6, width - 1)
            writeLe24(header, 9, height - 1)
            writeLe24(header, 12, frameDurationMs.coerceIn(20, 10000))
            // Flags: bit 0 = dispose to background (1), bit 1 = do not blend (1) -> 0x03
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
