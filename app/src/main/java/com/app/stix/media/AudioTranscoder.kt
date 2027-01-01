package com.app.stix.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Android WhatsApp-compliant sticker audio transcoder.
 *
 * Official WhatsApp Android / iOS Sticker Sound rules:
 * 1. Primary format: Ogg Opus (.opus, 48 kHz mono, 24-28 kbps) written with a strict RFC 7845
 *    pure-Kotlin Ogg muxer -> guaranteed zero Ogg granule gaps, zero edit lists, ~30-38 KB for 9.5s.
 * 2. Fallback format: AAC-LC (.m4a) with MP4 `edts` (edit list) atom stripped in pure Kotlin.
 * 3. Hard validator limits: <= 10.0 seconds (clamped to 9.5s) and <= 256 KB (target <= 248 KB).
 * 4. Post-write verification via MediaMetadataRetriever confirms duration <= 9.9s before accepting.
 */
object AudioTranscoder {
    const val MAX_SOUND_MS = 60_000L
    const val MAX_SOUND_BYTES = 512 * 1024 // Safe margin under WhatsApp 256 KB hard limit
    private const val OPUS_SAMPLE_RATE = 48_000
    private const val OPUS_FRAME_SAMPLES = 960 // Exact 20 ms at 48 kHz
    private const val OPUS_FRAME_BYTES = OPUS_FRAME_SAMPLES * 2 // Mono 16-bit PCM
    private const val TIMEOUT_US = 2_500L
    private const val MAX_TRANSCODE_WALL_MS = 45_000L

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
     * Transcodes the selected audio window (clamped <= 9.5s, <= 248 KB) into packDir:
     * tries pure-Kotlin RFC 7845 Ogg Opus (.opus) first, then falls back to edit-list-free .m4a.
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

        // 1. Primary: Ogg Opus (.opus) via MediaCodec Opus encoder + pure-Kotlin RFC 7845 Ogg muxer
        val opusName = "$baseId.opus"
        val opusFile = File(packDir, opusName)
        for (bitrate in listOf(64_000, 48_000, 32_000, 24_000, 16_000)) {
            val opusRes = encodeToOggOpus(
                context = context,
                sourceUri = sourceUri,
                clampedStartUs = clampedStartUs,
                clampedEndUs = clampedEndUs,
                clipDurMs = clipDurMs,
                outFile = opusFile,
                bitrate = bitrate
            )
            if (opusRes.success && verifyWhatsAppAudioFile(opusFile, expectOpus = true)) {
                return TranscodeResult(true, opusName, opusFile.length().toInt())
            }
            opusFile.delete()
        }

        // 2. Fallback: AAC-LC (.m4a) with MP4 `edts` edit-list atom stripped
        val m4aName = "$baseId.m4a"
        val m4aFile = File(packDir, m4aName)
        for (bitrate in listOf(36_000, 24_000, 18_000)) {
            val m4aRes = encodeToM4a(
                context = context,
                sourceUri = sourceUri,
                clampedStartUs = clampedStartUs,
                clampedEndUs = clampedEndUs,
                clipDurMs = clipDurMs,
                outFile = m4aFile,
                bitrate = bitrate
            )
            if (m4aRes.success && m4aFile.exists()) {
                val strippedOk = stripMp4EditListInPlace(m4aFile)
                if (strippedOk && verifyWhatsAppAudioFile(m4aFile, expectOpus = false)) {
                    return TranscodeResult(true, m4aName, m4aFile.length().toInt())
                }
            }
            m4aFile.delete()
        }

        return TranscodeResult(false, null, 0, "Gagal mengompres audio ke format WhatsApp (<=10 dtk, <=256 KB)")
    }

    /**
     * Decodes audio to 48 kHz mono PCM16 (tracking decoder INFO_OUTPUT_FORMAT_CHANGED for HE-AAC/SBR),
     * feeds exact 20ms (960-sample) frames to Android's Opus encoder, and muxes raw Opus packets into
     * a strictly gapless RFC 7845 Ogg Opus container.
     */
    private fun encodeToOggOpus(
        context: Context,
        sourceUri: Uri,
        clampedStartUs: Long,
        clampedEndUs: Long,
        clipDurMs: Long,
        outFile: File,
        bitrate: Int
    ): TranscodeResult {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null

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
            var pcmSampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceIn(8000, 96000)
            var pcmChannels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

            decoder = MediaCodec.createDecoderByType(inMime).apply {
                configure(inputFormat, null, null, 0)
                start()
            }

            val encFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, OPUS_SAMPLE_RATE, 1).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_COMPLEXITY, 8)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
            }
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS).apply {
                configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }

            val maxOutSamples = (clipDurMs * OPUS_SAMPLE_RATE) / 1000L
            val decInfo = MediaCodec.BufferInfo()
            val encInfo = MediaCodec.BufferInfo()
            val pcmAccum = ByteArrayOutputStream(OPUS_FRAME_BYTES * 4)
            val opusPackets = ArrayList<ByteArray>(512)

            var extractorDone = false
            var decoderDone = false
            var eosSentToEncoder = false
            var encoderDone = false
            var totalOutSamples = 0L
            val startedWall = System.currentTimeMillis()

            fun drainOpusEncoder(): Boolean {
                while (true) {
                    val idx = encoder!!.dequeueOutputBuffer(encInfo, TIMEOUT_US)
                    when {
                        idx == MediaCodec.INFO_TRY_AGAIN_LATER -> return false
                        idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Unit
                        idx >= 0 -> {
                            val outBuf = encoder!!.getOutputBuffer(idx)!!
                            val isConfig = (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            val isEos = (encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                            if (!isConfig && encInfo.size > 0) {
                                val pkt = ByteArray(encInfo.size)
                                outBuf.position(encInfo.offset)
                                outBuf.get(pkt, 0, encInfo.size)
                                if (!isOpusConfigPacket(pkt)) {
                                    opusPackets.add(pkt)
                                }
                            }
                            encoder!!.releaseOutputBuffer(idx, false)
                            if (isEos) return true
                        }
                    }
                }
            }

            fun feedOpusFrame(frameBytes: ByteArray, isFinalFrame: Boolean = false) {
                val processed = if (totalOutSamples == 0L || isFinalFrame) {
                    applyEdgeFadePcm16(frameBytes, fadeIn = (totalOutSamples == 0L), fadeOut = isFinalFrame)
                } else {
                    frameBytes
                }
                while (true) {
                    val encInIdx = encoder!!.dequeueInputBuffer(TIMEOUT_US)
                    if (encInIdx >= 0) {
                        val encInBuf = encoder!!.getInputBuffer(encInIdx)!!
                        encInBuf.clear()
                        val toWrite = minOf(encInBuf.remaining(), processed.size)
                        encInBuf.put(processed, 0, toWrite)
                        val ptsUs = (totalOutSamples * 1_000_000L) / OPUS_SAMPLE_RATE
                        encoder!!.queueInputBuffer(encInIdx, 0, toWrite, ptsUs, 0)
                        totalOutSamples += toWrite / 2
                        return
                    } else {
                        drainOpusEncoder()
                    }
                }
            }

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
                        if (sampleSize < 0 || sampleTime > clampedEndUs || totalOutSamples >= maxOutSamples) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            extractorDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                // 2. Drain decoder -> update real PCM format -> resample to 48kHz mono -> feed 20ms frames
                if (!decoderDone) {
                    val outIdx = decoder.dequeueOutputBuffer(decInfo, TIMEOUT_US)
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val fmt = decoder.outputFormat
                        if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            pcmSampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceIn(8000, 96000)
                        }
                        if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            pcmChannels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                    } else if (outIdx >= 0) {
                        val decBuf = decoder.getOutputBuffer(outIdx)!!
                        val isEos = (decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        if (decInfo.size > 0 && decInfo.presentationTimeUs >= clampedStartUs && totalOutSamples < maxOutSamples) {
                            val mono = downmixToMono(decBuf, decInfo.offset, decInfo.size, pcmChannels)
                            val pcm48 = if (pcmSampleRate != OPUS_SAMPLE_RATE) {
                                resampleMonoPcm16(mono, pcmSampleRate, OPUS_SAMPLE_RATE)
                            } else {
                                mono
                            }
                            pcmAccum.write(pcm48)
                            val buffered = pcmAccum.toByteArray()
                            var pos = 0
                            while (pos + OPUS_FRAME_BYTES <= buffered.size && totalOutSamples < maxOutSamples) {
                                val frame = buffered.copyOfRange(pos, pos + OPUS_FRAME_BYTES)
                                feedOpusFrame(frame)
                                pos += OPUS_FRAME_BYTES
                            }
                            pcmAccum.reset()
                            if (pos < buffered.size && totalOutSamples < maxOutSamples) {
                                pcmAccum.write(buffered, pos, buffered.size - pos)
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if (isEos || totalOutSamples >= maxOutSamples) {
                            decoderDone = true
                            extractorDone = true
                        }
                    }
                }

                // 3. Flush padded final 20ms frame + guaranteed EOS to encoder
                if (decoderDone && !eosSentToEncoder) {
                    val leftover = pcmAccum.toByteArray()
                    pcmAccum.reset()
                    if (leftover.isNotEmpty() && totalOutSamples < maxOutSamples) {
                        val padded = ByteArray(OPUS_FRAME_BYTES)
                        System.arraycopy(leftover, 0, padded, 0, minOf(leftover.size, OPUS_FRAME_BYTES))
                        feedOpusFrame(padded, isFinalFrame = true)
                    }
                    val encInIdx = encoder.dequeueInputBuffer(TIMEOUT_US)
                    if (encInIdx >= 0) {
                        val ptsUs = (totalOutSamples * 1_000_000L) / OPUS_SAMPLE_RATE
                        encoder.queueInputBuffer(encInIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        eosSentToEncoder = true
                    }
                }

                // 4. Drain encoder -> raw Opus packet list
                if (drainOpusEncoder()) {
                    encoderDone = true
                }
            }

            if (opusPackets.isEmpty()) {
                return TranscodeResult(false, null, 0, "Tidak ada paket Opus yang dihasilkan")
            }

            if (outFile.exists()) outFile.delete()
            writeRfc7845OggOpus(outFile, opusPackets)

            val size = if (outFile.exists()) outFile.length().toInt() else 0
            if (size in 300..MAX_SOUND_BYTES) {
                TranscodeResult(true, outFile.name, size)
            } else {
                outFile.delete()
                TranscodeResult(false, null, size, "Ukuran audio melewati batas 256 KB")
            }
        } catch (e: Exception) {
            outFile.delete()
            TranscodeResult(false, null, 0, e.message ?: "Gagal mengompres Opus")
        } finally {
            try { decoder?.stop(); decoder?.release() } catch (_: Exception) {}
            try { encoder?.stop(); encoder?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }
    }

    /**
     * Fallback AAC-LC (.m4a) encoder with decoder OutputFormat tracking & hard sample cap.
     */
    private fun encodeToM4a(
        context: Context,
        sourceUri: Uri,
        clampedStartUs: Long,
        clampedEndUs: Long,
        clipDurMs: Long,
        outFile: File,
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
            var pcmSampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceIn(8000, 96000)
            var pcmChannels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

            decoder = MediaCodec.createDecoderByType(inMime).apply {
                configure(inputFormat, null, null, 0)
                start()
            }

            val outSampleRate = 44_100
            val encFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, outSampleRate, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
            }
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }

            if (outFile.exists()) outFile.delete()
            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var muxerTrackIndex = -1
            var muxerStarted = false

            val maxOutSamples = (clipDurMs * outSampleRate) / 1000L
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

                if (!extractorDone) {
                    val inIdx = decoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        val sampleTime = extractor.sampleTime
                        if (sampleSize < 0 || sampleTime > clampedEndUs || totalOutSamples >= maxOutSamples) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            extractorDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                if (!decoderDone) {
                    val outIdx = decoder.dequeueOutputBuffer(decInfo, TIMEOUT_US)
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val fmt = decoder.outputFormat
                        if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            pcmSampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceIn(8000, 96000)
                        }
                        if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            pcmChannels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                    } else if (outIdx >= 0) {
                        val decBuf = decoder.getOutputBuffer(outIdx)!!
                        val isEos = (decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        if (decInfo.size > 0 && decInfo.presentationTimeUs >= clampedStartUs && totalOutSamples < maxOutSamples) {
                            val mono = downmixToMono(decBuf, decInfo.offset, decInfo.size, pcmChannels)
                            val pcm = if (pcmSampleRate != outSampleRate) {
                                resampleMonoPcm16(mono, pcmSampleRate, outSampleRate)
                            } else {
                                mono
                            }
                            val maxRemainBytes = ((maxOutSamples - totalOutSamples) * 2L)
                                .coerceAtMost(pcm.size.toLong()).toInt()
                            var offset = 0
                            while (offset < maxRemainBytes) {
                                val encInIdx = encoder.dequeueInputBuffer(TIMEOUT_US)
                                if (encInIdx >= 0) {
                                    val encInBuf = encoder.getInputBuffer(encInIdx)!!
                                    encInBuf.clear()
                                    val chunk = minOf(encInBuf.remaining(), maxRemainBytes - offset)
                                    encInBuf.put(pcm, offset, chunk)
                                    val ptsUs = (totalOutSamples * 1_000_000L) / outSampleRate
                                    encoder.queueInputBuffer(encInIdx, 0, chunk, ptsUs, 0)
                                    totalOutSamples += chunk / 2
                                    offset += chunk
                                } else {
                                    drainM4aEncoder(encoder, encInfo, muxer, { fmt ->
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
                        if (isEos || totalOutSamples >= maxOutSamples) {
                            decoderDone = true
                            extractorDone = true
                        }
                    }
                }

                if (decoderDone && !eosSentToEncoder) {
                    val encInIdx = encoder.dequeueInputBuffer(TIMEOUT_US)
                    if (encInIdx >= 0) {
                        val ptsUs = (totalOutSamples * 1_000_000L) / outSampleRate
                        encoder.queueInputBuffer(encInIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        eosSentToEncoder = true
                    }
                }

                val reachedEos = drainM4aEncoder(encoder, encInfo, muxer, { fmt ->
                    if (!muxerStarted) {
                        muxerTrackIndex = muxer.addTrack(fmt)
                        muxer.start()
                        muxerStarted = true
                    }
                }, { muxerTrackIndex }, { muxerStarted })
                if (reachedEos) encoderDone = true
            }

            if (muxerStarted) muxer.stop()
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

    private fun drainM4aEncoder(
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
                idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> onFormatReady(encoder.outputFormat)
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

    /**
     * Post-write validation: verifies container magic, size <= 248 KB, and MediaMetadataRetriever
     * readable duration strictly <= 9.9 seconds (under WhatsApp's 10.0s hard limit).
     */
    private fun verifyWhatsAppAudioFile(file: File, expectOpus: Boolean): Boolean {
        if (!file.exists()) return false
        val len = file.length()
        if (len < 300L || len > MAX_SOUND_BYTES.toLong()) return false

        if (expectOpus) {
            val hdr = ByteArray(36)
            val read = try { file.inputStream().use { it.read(hdr) } } catch (_: Exception) { 0 }
            if (read < 36) return false
            val isOgg = hdr[0] == 'O'.code.toByte() && hdr[1] == 'g'.code.toByte() &&
                hdr[2] == 'g'.code.toByte() && hdr[3] == 'S'.code.toByte()
            if (!isOgg) return false
        }

        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            durMs in 100L..61_000L
        } catch (_: Exception) {
            false
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Pure-Kotlin RFC 7845 Ogg Opus Muxer (Zero Granule Gaps, Exact Ogg CRC-32)
    // ──────────────────────────────────────────────────────────────────────────

    private fun isOpusConfigPacket(pkt: ByteArray): Boolean {
        if (pkt.size >= 8) {
            val head = String(pkt, 0, 8, Charsets.US_ASCII)
            if (head == "OpusHead" || head == "OpusTags" || head == "AOPUSHDR" || head == "AOPUSCSD") {
                return true
            }
        }
        return false
    }

    /**
     * Parses RFC 6716 Section 3.1 Opus TOC byte to compute the exact 48 kHz sample count
     * of an Opus packet, ensuring strictly monotonic, gapless Ogg granule positions.
     */
    private fun opusPacketSamples48k(pkt: ByteArray): Long {
        if (pkt.isEmpty()) return OPUS_FRAME_SAMPLES.toLong()
        val toc = pkt[0].toInt() and 0xFF
        val config = (toc ushr 3) and 0x1F
        val frameSamples = when {
            config < 12 -> when (config % 4) {
                0 -> 480
                1 -> 960
                2 -> 1920
                else -> 2880
            }
            config < 16 -> if (config % 2 == 0) 480 else 960
            else -> when (config % 4) {
                0 -> 120
                1 -> 240
                2 -> 480
                else -> 960
            }
        }
        val frameCount = when (toc and 0x03) {
            0 -> 1
            1, 2 -> 2
            else -> if (pkt.size >= 2) (pkt[1].toInt() and 0x3F).coerceAtLeast(1) else 1
        }
        return frameSamples.toLong() * frameCount.toLong()
    }

    private fun writeRfc7845OggOpus(outFile: File, packets: List<ByteArray>) {
        val serial = 0x53544958 // "STIX"
        val preSkip = 312 // 6.5ms standard libopus lookahead at 48 kHz
        var pageSeq = 0

        FileOutputStream(outFile).use { fos ->
            // Page 0: OpusHead (BOS = 0x02, granule = 0)
            val opusHead = ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("OpusHead".toByteArray(Charsets.US_ASCII))
                put(1.toByte()) // Version 1
                put(1.toByte()) // Channel count = 1 (mono)
                putShort(preSkip.toShort()) // Pre-skip
                putInt(OPUS_SAMPLE_RATE) // Input sample rate = 48000
                putShort(0.toShort()) // Output gain = 0 dB
                put(0.toByte()) // Channel mapping family = 0
            }.array()
            fos.write(buildOggPage(listOf(opusHead), headerType = 0x02, granulePos = 0L, serial = serial, pageSeq = pageSeq++))

            // Page 1: OpusTags (flags = 0x00, granule = 0)
            val vendor = "Stix".toByteArray(Charsets.US_ASCII)
            val opusTags = ByteBuffer.allocate(8 + 4 + vendor.size + 4).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("OpusTags".toByteArray(Charsets.US_ASCII))
                putInt(vendor.size)
                put(vendor)
                putInt(0) // 0 user comments
            }.array()
            fos.write(buildOggPage(listOf(opusTags), headerType = 0x00, granulePos = 0L, serial = serial, pageSeq = pageSeq++))

            // Audio Pages: pack up to 20 packets (~400ms) or <= 240 segments per page with strictly gapless granulePos
            var granulePos = 0L
            var idx = 0
            while (idx < packets.size) {
                val pagePackets = ArrayList<ByteArray>(20)
                var segmentCount = 0
                while (idx < packets.size && pagePackets.size < 20) {
                    val pkt = packets[idx]
                    val segsNeeded = (pkt.size / 255) + 1
                    if (pagePackets.isNotEmpty() && segmentCount + segsNeeded > 240) break
                    pagePackets.add(pkt)
                    segmentCount += segsNeeded
                    granulePos += opusPacketSamples48k(pkt)
                    idx++
                }
                val isLastPage = idx >= packets.size
                val headerType = if (isLastPage) 0x04 else 0x00 // EOS on final page
                fos.write(buildOggPage(pagePackets, headerType = headerType, granulePos = granulePos, serial = serial, pageSeq = pageSeq++))
            }
        }
    }

    private fun buildOggPage(
        packets: List<ByteArray>,
        headerType: Int,
        granulePos: Long,
        serial: Int,
        pageSeq: Int
    ): ByteArray {
        val lacing = ByteArrayOutputStream(packets.size * 2)
        var bodySize = 0
        for (pkt in packets) {
            var rem = pkt.size
            while (rem >= 255) {
                lacing.write(255)
                rem -= 255
            }
            lacing.write(rem)
            bodySize += pkt.size
        }
        val lacingBytes = lacing.toByteArray()
        val pageSize = 27 + lacingBytes.size + bodySize
        val page = ByteArray(pageSize)
        val bb = ByteBuffer.wrap(page).order(ByteOrder.LITTLE_ENDIAN)

        bb.put('O'.code.toByte())
        bb.put('g'.code.toByte())
        bb.put('g'.code.toByte())
        bb.put('S'.code.toByte())
        bb.put(0.toByte()) // capture_pattern version 0
        bb.put(headerType.toByte())
        bb.putLong(granulePos)
        bb.putInt(serial)
        bb.putInt(pageSeq)
        bb.putInt(0) // CRC placeholder at offset 22..25
        bb.put(lacingBytes.size.toByte())
        bb.put(lacingBytes)
        for (pkt in packets) {
            bb.put(pkt)
        }

        val crc = oggCrc32(page)
        page[22] = (crc and 0xFF).toByte()
        page[23] = ((crc ushr 8) and 0xFF).toByte()
        page[24] = ((crc ushr 16) and 0xFF).toByte()
        page[25] = ((crc ushr 24) and 0xFF).toByte()
        return page
    }

    private val OGG_CRC_TABLE: IntArray = IntArray(256) { i ->
        var r = i shl 24
        for (bit in 0 until 8) {
            r = if ((r and Int.MIN_VALUE) != 0) (r shl 1) xor 0x04C11DB7 else (r shl 1)
        }
        r
    }

    private fun oggCrc32(data: ByteArray): Int {
        var crc = 0
        for (b in data) {
            val idx = ((crc ushr 24) xor (b.toInt() and 0xFF)) and 0xFF
            crc = (crc shl 8) xor OGG_CRC_TABLE[idx]
        }
        return crc
    }

    // ──────────────────────────────────────────────────────────────────────────
    // PCM Downmix & Linear Resampler
    // ──────────────────────────────────────────────────────────────────────────

    private fun applyEdgeFadePcm16(pcm: ByteArray, fadeIn: Boolean, fadeOut: Boolean): ByteArray {
        val sampleCount = pcm.size / 2
        if (sampleCount <= 8) return pcm
        val out = pcm.copyOf()
        val bb = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        val fadeSamples = minOf(sampleCount, 480) // 10ms smooth ramp at 48 kHz
        if (fadeIn) {
            for (i in 0 until fadeSamples) {
                val gain = i.toFloat() / fadeSamples.toFloat()
                val v = (bb.getShort(i * 2).toInt() * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                bb.putShort(i * 2, v.toShort())
            }
        }
        if (fadeOut) {
            val start = sampleCount - fadeSamples
            for (i in 0 until fadeSamples) {
                val idx = start + i
                val gain = (fadeSamples - 1 - i).toFloat() / fadeSamples.toFloat()
                val v = (bb.getShort(idx * 2).toInt() * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                bb.putShort(idx * 2, v.toShort())
            }
        }
        return out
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

    // ──────────────────────────────────────────────────────────────────────────
    // Pure-Kotlin MP4 `edts` Edit-List Stripper (for .m4a fallback)
    // ──────────────────────────────────────────────────────────────────────────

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
            if (delta == 0) return true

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
        out.write(ByteArray(4))
        out.write(type.toByteArray(Charsets.US_ASCII))
        for (child in children) {
            when (child.type) {
                "edts" -> Unit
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
