package com.app.stix.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Android WhatsApp-compliant sticker audio transcoder.
 *
 * Official WhatsApp Android / iOS Sticker Sound rules:
 * 1. Primary format: Ogg Opus (.opus, 48 kHz mono, 24-32 kbps) -> zero edit-list issues, ~40 KB for 10s.
 * 2. Fallback format: AAC-LC (.m4a) with MP4 `edts` (edit list) atom stripped in pure Kotlin.
 * 3. Hard validator limits: <= 10.0 seconds (clamped to 9.8s) and <= 256 KB (target <= 245 KB).
 */
object AudioTranscoder {
    const val MAX_SOUND_MS = 9_800L
    const val MAX_SOUND_BYTES = 248 * 1024 // Safe margin under WhatsApp 256 KB hard limit
    private const val TIMEOUT_US = 2_000L
    private const val MAX_TRANSCODE_WALL_MS = 20_000L

    data class TranscodeResult(
        val success: Boolean,
        val fileName: String? = null,
        val sizeBytes: Int = 0,
        val error: String? = null
    )

    fun getMediaDurationMs(context: Context, uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    fun hasAudioTrack(context: Context, uri: Uri): Boolean {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) return true
            }
            false
        } catch (_: Exception) {
            false
        } finally {
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Transcodes the selected audio window (clamped <= 9.8s, <= 248 KB) into packDir:
     * tries Ogg Opus (.opus) first on Android 10+, then falls back to edit-list-free .m4a.
     */
    fun transcodeToWhatsAppSound(
        context: Context,
        sourceUri: Uri,
        startMs: Long,
        endMs: Long,
        packDir: File,
        baseId: String
    ): TranscodeResult {
        val clipDurMs = (endMs - startMs).coerceIn(300L, MAX_SOUND_MS)
        val clampedStartUs = startMs.coerceAtLeast(0L) * 1000L
        val clampedEndUs = clampedStartUs + clipDurMs * 1000L

        // 1. Try native Ogg Opus (.opus) first on Android 10+ (API 29+) — WhatsApp's #1 recommended format
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val opusName = "$baseId.opus"
            val opusFile = File(packDir, opusName)
            val opusRes = encodeAudioStream(
                context = context,
                sourceUri = sourceUri,
                clampedStartUs = clampedStartUs,
                clampedEndUs = clampedEndUs,
                outFile = opusFile,
                useOpus = true,
                bitrate = 32_000
            )
            if (opusRes.success && opusFile.exists() && isValidOggOpus(opusFile)) {
                return opusRes.copy(fileName = opusName)
            }
            opusFile.delete()
        }

        // 2. Fallback: AAC-LC (.m4a) with MP4 `edts` edit-list atom stripped
        val m4aName = "$baseId.m4a"
        val m4aFile = File(packDir, m4aName)
        for (bitrate in listOf(40_000, 28_000, 20_000)) {
            val m4aRes = encodeAudioStream(
                context = context,
                sourceUri = sourceUri,
                clampedStartUs = clampedStartUs,
                clampedEndUs = clampedEndUs,
                outFile = m4aFile,
                useOpus = false,
                bitrate = bitrate
            )
            if (m4aRes.success && m4aFile.exists()) {
                val strippedOk = stripMp4EditListInPlace(m4aFile)
                val finalSize = m4aFile.length().toInt()
                if (strippedOk && finalSize in 300..MAX_SOUND_BYTES) {
                    return TranscodeResult(true, m4aName, finalSize)
                }
            }
            m4aFile.delete()
        }

        return TranscodeResult(false, null, 0, "Gagal mengompres audio ke format WhatsApp (<=10 dtk, <=256 KB)")
    }

    private fun encodeAudioStream(
        context: Context,
        sourceUri: Uri,
        clampedStartUs: Long,
        clampedEndUs: Long,
        outFile: File,
        useOpus: Boolean,
        bitrate: Int
    ): TranscodeResult {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null

        return try {
            extractor.setDataSource(context, sourceUri, null)
            var audioTrackIndex = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    inputFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || inputFormat == null) {
                return TranscodeResult(false, null, 0, "Track audio tidak ditemukan")
            }

            extractor.selectTrack(audioTrackIndex)
            extractor.seekTo(clampedStartUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            val inMime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: return TranscodeResult(false, null, 0, "Format audio tidak didukung")
            val inSampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceIn(8000, 96000)
            val inChannels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

            decoder = MediaCodec.createDecoderByType(inMime).apply {
                configure(inputFormat, null, null, 0)
                start()
            }

            val outSampleRate = if (useOpus) 48_000 else inSampleRate.coerceIn(16_000, 48_000)
            val outMime = if (useOpus) MediaFormat.MIMETYPE_AUDIO_OPUS else MediaFormat.MIMETYPE_AUDIO_AAC
            val encFormat = MediaFormat.createAudioFormat(outMime, outSampleRate, 1).apply {
                if (!useOpus) {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                }
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
            }
            encoder = MediaCodec.createEncoderByType(outMime).apply {
                configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }

            if (outFile.exists()) outFile.delete()
            val muxerFmt = if (useOpus && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG
            } else {
                MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            }
            muxer = MediaMuxer(outFile.absolutePath, muxerFmt)
            var muxerTrackIndex = -1
            var muxerStarted = false

            val decInfo = MediaCodec.BufferInfo()
            val encInfo = MediaCodec.BufferInfo()
            var extractorDone = false
            var decoderDone = false
            var eosSentToEncoder = false
            var encoderDone = false
            var totalOutSamples = 0L
            val startedWall = System.currentTimeMillis()

            while (!encoderDone) {
                if (System.currentTimeMillis() - startedWall > MAX_TRANSCODE_WALL_MS) {
                    return TranscodeResult(false, null, 0, "Proses audio melebihi batas waktu")
                }

                // 1. Feed extractor -> decoder
                if (!extractorDone) {
                    val inIdx = decoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        val sampleTime = extractor.sampleTime
                        if (sampleSize < 0 || sampleTime > clampedEndUs) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            extractorDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                // 2. Drain decoder -> mono PCM (+ resample if needed) -> feed encoder
                if (!decoderDone) {
                    val outIdx = decoder.dequeueOutputBuffer(decInfo, TIMEOUT_US)
                    if (outIdx >= 0) {
                        val decBuf = decoder.getOutputBuffer(outIdx)!!
                        val isEos = (decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        if (decInfo.size > 0 && decInfo.presentationTimeUs >= clampedStartUs) {
                            val mono = downmixToMono(decBuf, decInfo.offset, decInfo.size, inChannels)
                            val pcm = if (inSampleRate != outSampleRate) {
                                resampleMonoPcm16(mono, inSampleRate, outSampleRate)
                            } else {
                                mono
                            }
                            var offset = 0
                            while (offset < pcm.size) {
                                val encInIdx = encoder.dequeueInputBuffer(TIMEOUT_US)
                                if (encInIdx >= 0) {
                                    val encInBuf = encoder.getInputBuffer(encInIdx)!!
                                    encInBuf.clear()
                                    val chunk = minOf(encInBuf.remaining(), pcm.size - offset)
                                    encInBuf.put(pcm, offset, chunk)
                                    val ptsUs = (totalOutSamples * 1_000_000L) / outSampleRate
                                    encoder.queueInputBuffer(encInIdx, 0, chunk, ptsUs, 0)
                                    totalOutSamples += chunk / 2
                                    offset += chunk
                                } else {
                                    drainEncoder(encoder, encInfo, muxer, { fmt ->
                                        if (!muxerStarted) {
                                            muxerTrackIndex = muxer.addTrack(fmt)
                                            muxer.start()
                                            muxerStarted = true
                                        }
                                    }, { muxerTrackIndex }, { muxerStarted })
                                }
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if (isEos) decoderDone = true
                    }
                }

                // 3. Guaranteed EOS delivery to encoder
                if (decoderDone && !eosSentToEncoder) {
                    val encInIdx = encoder.dequeueInputBuffer(TIMEOUT_US)
                    if (encInIdx >= 0) {
                        val ptsUs = (totalOutSamples * 1_000_000L) / outSampleRate
                        encoder.queueInputBuffer(encInIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        eosSentToEncoder = true
                    }
                }

                // 4. Drain encoder -> muxer
                val reachedEos = drainEncoder(encoder, encInfo, muxer, { fmt ->
                    if (!muxerStarted) {
                        muxerTrackIndex = muxer.addTrack(fmt)
                        muxer.start()
                        muxerStarted = true
                    }
                }, { muxerTrackIndex }, { muxerStarted })
                if (reachedEos) encoderDone = true
            }

            if (muxerStarted) {
                muxer.stop()
            }
            val size = if (outFile.exists()) outFile.length().toInt() else 0
            if (size in 300..MAX_SOUND_BYTES) {
                TranscodeResult(true, outFile.name, size)
            } else {
                outFile.delete()
                TranscodeResult(false, null, size, "Ukuran audio melewati batas 256 KB")
            }
        } catch (e: Exception) {
            outFile.delete()
            TranscodeResult(false, null, 0, e.message ?: "Gagal mengompres audio")
        } finally {
            try { decoder?.stop(); decoder?.release() } catch (_: Exception) {}
            try { encoder?.stop(); encoder?.release() } catch (_: Exception) {}
            try { muxer?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }
    }

    private fun drainEncoder(
        encoder: MediaCodec,
        info: MediaCodec.BufferInfo,
        muxer: MediaMuxer,
        onFormatReady: (MediaFormat) -> Unit,
        trackIndexProvider: () -> Int,
        muxerStartedProvider: () -> Boolean
    ): Boolean {
        while (true) {
            val idx = encoder.dequeueOutputBuffer(info, TIMEOUT_US)
            when {
                idx == MediaCodec.INFO_TRY_AGAIN_LATER -> return false
                idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    onFormatReady(encoder.outputFormat)
                }
                idx >= 0 -> {
                    val outBuf = encoder.getOutputBuffer(idx)!!
                    val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    val isEos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    if (!isConfig && info.size > 0 && muxerStartedProvider()) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        muxer.writeSampleData(trackIndexProvider(), outBuf, info)
                    }
                    encoder.releaseOutputBuffer(idx, false)
                    if (isEos) return true
                }
            }
        }
    }

    private fun downmixToMono(src: ByteBuffer, offset: Int, size: Int, channels: Int): ByteArray {
        val raw = ByteArray(size)
        src.position(offset)
        src.get(raw, 0, size)
        if (channels <= 1) return raw

        val frameCount = size / (2 * channels)
        val out = ByteArray(frameCount * 2)
        val inBb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val outBb = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        for (f in 0 until frameCount) {
            var sum = 0
            for (c in 0 until channels) {
                sum += inBb.short.toInt()
            }
            outBb.putShort((sum / channels).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
        }
        return out
    }

    private fun resampleMonoPcm16(input: ByteArray, inRate: Int, outRate: Int): ByteArray {
        val inSamples = input.size / 2
        if (inSamples <= 1 || inRate == outRate) return input
        val outSamples = ((inSamples.toLong() * outRate) / inRate).toInt().coerceAtLeast(1)
        val out = ByteArray(outSamples * 2)
        val inBb = ByteBuffer.wrap(input).order(ByteOrder.LITTLE_ENDIAN)
        val outBb = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        val ratio = inRate.toDouble() / outRate.toDouble()
        for (i in 0 until outSamples) {
            val pos = i * ratio
            val idx0 = pos.toInt().coerceIn(0, inSamples - 1)
            val idx1 = (idx0 + 1).coerceIn(0, inSamples - 1)
            val frac = pos - idx0
            val s0 = inBb.getShort(idx0 * 2).toInt()
            val s1 = inBb.getShort(idx1 * 2).toInt()
            val interp = (s0 + (s1 - s0) * frac).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            outBb.putShort(interp.toShort())
        }
        return out
    }

    private fun isValidOggOpus(file: File): Boolean {
        if (file.length() < 32 || file.length() > MAX_SOUND_BYTES) return false
        return try {
            val header = ByteArray(4)
            file.inputStream().use { it.read(header) }
            header[0] == 'O'.code.toByte() &&
                header[1] == 'g'.code.toByte() &&
                header[2] == 'g'.code.toByte() &&
                header[3] == 'S'.code.toByte()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Pure-Kotlin MP4 `edts` (edit list) atom stripper for WhatsApp Android compatibility.
     * Drops any `edts` box inside `moov -> trak`, updates parent container sizes, and shifts
     * `stco`/`co64` offsets if `moov` appears before `mdat`.
     */
    private fun stripMp4EditListInPlace(file: File): Boolean {
        return try {
            val data = file.readBytes()
            val topBoxes = parseBoxes(data, 0, data.size)
            val moovIdx = topBoxes.indexOfFirst { it.type == "moov" }
            val mdatIdx = topBoxes.indexOfFirst { it.type == "mdat" }
            if (moovIdx < 0) return true

            val moovBox = topBoxes[moovIdx]
            val rebuiltMoov = rebuildBoxWithoutEdts(data, moovBox.start, moovBox.size)
            val delta = rebuiltMoov.size - moovBox.size
            if (delta == 0) return true // Already has no edts

            // If moov preceded mdat, shift chunk offsets inside stco/co64 by delta
            val finalMoov = if (mdatIdx >= 0 && moovIdx < mdatIdx) {
                adjustChunkOffsets(rebuiltMoov, delta)
            } else {
                rebuiltMoov
            }

            val out = ByteArrayOutputStream(data.size + delta)
            for ((idx, box) in topBoxes.withIndex()) {
                if (idx == moovIdx) {
                    out.write(finalMoov)
                } else {
                    out.write(data, box.start, box.size)
                }
            }
            file.writeBytes(out.toByteArray())
            true
        } catch (_: Exception) {
            false
        }
    }

    private data class Mp4Box(val type: String, val start: Int, val size: Int)

    private fun parseBoxes(data: ByteArray, offset: Int, length: Int): List<Mp4Box> {
        val boxes = ArrayList<Mp4Box>()
        var pos = offset
        val end = offset + length
        while (pos + 8 <= end) {
            val size = readBe32(data, pos)
            if (size < 8 || pos + size > end) break
            val type = String(data, pos + 4, 4, Charsets.US_ASCII)
            boxes.add(Mp4Box(type, pos, size))
            pos += size
        }
        return boxes
    }

    private fun rebuildBoxWithoutEdts(data: ByteArray, start: Int, size: Int): ByteArray {
        val type = String(data, start + 4, 4, Charsets.US_ASCII)
        val children = parseBoxes(data, start + 8, size - 8)
        val out = ByteArrayOutputStream(size)
        out.write(ByteArray(4)) // placeholder size
        out.write(type.toByteArray(Charsets.US_ASCII))
        for (child in children) {
            when (child.type) {
                "edts" -> Unit // Strip edit list atom
                "trak" -> out.write(rebuildBoxWithoutEdts(data, child.start, child.size))
                else -> out.write(data, child.start, child.size)
            }
        }
        val bytes = out.toByteArray()
        writeBe32(bytes, 0, bytes.size)
        return bytes
    }

    private fun adjustChunkOffsets(moovBytes: ByteArray, delta: Int): ByteArray {
        val copy = moovBytes.copyOf()
        fun walk(offset: Int, length: Int) {
            for (box in parseBoxes(copy, offset, length)) {
                when (box.type) {
                    "trak", "mdia", "minf", "stbl" -> walk(box.start + 8, box.size - 8)
                    "stco" -> {
                        if (box.size >= 16) {
                            val count = readBe32(copy, box.start + 12)
                            var p = box.start + 16
                            for (i in 0 until count) {
                                if (p + 4 > box.start + box.size) break
                                val oldOff = readBe32(copy, p)
                                writeBe32(copy, p, oldOff + delta)
                                p += 4
                            }
                        }
                    }
                    "co64" -> {
                        if (box.size >= 16) {
                            val count = readBe32(copy, box.start + 12)
                            var p = box.start + 16
                            for (i in 0 until count) {
                                if (p + 8 > box.start + box.size) break
                                val oldOff = ByteBuffer.wrap(copy, p, 8).order(ByteOrder.BIG_ENDIAN).long
                                ByteBuffer.wrap(copy, p, 8).order(ByteOrder.BIG_ENDIAN).putLong(oldOff + delta)
                                p += 8
                            }
                        }
                    }
                }
            }
        }
        walk(8, copy.size - 8)
        return copy
    }

    private fun readBe32(buf: ByteArray, offset: Int): Int =
        ByteBuffer.wrap(buf, offset, 4).order(ByteOrder.BIG_ENDIAN).int

    private fun writeBe32(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = ((value ushr 24) and 0xFF).toByte()
        buf[offset + 1] = ((value ushr 16) and 0xFF).toByte()
        buf[offset + 2] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 3] = (value and 0xFF).toByte()
    }
}
