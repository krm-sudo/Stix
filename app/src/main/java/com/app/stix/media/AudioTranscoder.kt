package com.app.stix.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Fast Pure-Android audio extractor & transcoder for WhatsApp Native Sticker Sounds.
 * Supports up to 60 seconds with adaptive bitrate (48k/32k/24k) and guaranteed EOS termination.
 */
object AudioTranscoder {
    const val MAX_SOUND_MS = 60_000L
    private const val TIMEOUT_US = 2_000L
    private const val MAX_TRANSCODE_WALL_MS = 25_000L

    data class TranscodeResult(
        val success: Boolean,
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

    fun transcodeToStickerM4a(
        context: Context,
        sourceUri: Uri,
        startMs: Long,
        endMs: Long,
        outFile: File
    ): TranscodeResult {
        val clipDurMs = (endMs - startMs).coerceIn(300L, MAX_SOUND_MS)
        val clampedStartUs = startMs.coerceAtLeast(0L) * 1000L
        val clampedEndUs = clampedStartUs + clipDurMs * 1000L

        // Adaptive bitrate so longer clips (up to 60s) stay compact and fast
        val targetBitrate = when {
            clipDurMs <= 10_000L -> 48_000
            clipDurMs <= 25_000L -> 32_000
            else -> 24_000
        }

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
                return TranscodeResult(false, 0, "Track audio tidak ditemukan")
            }

            extractor.selectTrack(audioTrackIndex)
            extractor.seekTo(clampedStartUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            val inMime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: return TranscodeResult(false, 0, "Format audio tidak didukung")
            val inSampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceIn(8000, 48000)
            val inChannels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

            decoder = MediaCodec.createDecoderByType(inMime).apply {
                configure(inputFormat, null, null, 0)
                start()
            }

            val encFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, inSampleRate, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, targetBitrate)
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

            val decInfo = MediaCodec.BufferInfo()
            val encInfo = MediaCodec.BufferInfo()
            var extractorDone = false
            var decoderDone = false
            var eosSentToEncoder = false
            var encoderDone = false
            var totalMonoSamples = 0L
            val startedWall = System.currentTimeMillis()

            while (!encoderDone) {
                if (System.currentTimeMillis() - startedWall > MAX_TRANSCODE_WALL_MS) {
                    return TranscodeResult(false, 0, "Proses audio melebihi batas waktu")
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

                // 2. Drain decoder -> mono PCM -> feed encoder
                if (!decoderDone) {
                    val outIdx = decoder.dequeueOutputBuffer(decInfo, TIMEOUT_US)
                    if (outIdx >= 0) {
                        val decBuf = decoder.getOutputBuffer(outIdx)!!
                        val isEos = (decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        if (decInfo.size > 0 && decInfo.presentationTimeUs >= clampedStartUs) {
                            val monoBytes = downmixToMono(decBuf, decInfo.offset, decInfo.size, inChannels)
                            var offset = 0
                            while (offset < monoBytes.size) {
                                val encInIdx = encoder.dequeueInputBuffer(TIMEOUT_US)
                                if (encInIdx >= 0) {
                                    val encInBuf = encoder.getInputBuffer(encInIdx)!!
                                    encInBuf.clear()
                                    val chunk = minOf(encInBuf.remaining(), monoBytes.size - offset)
                                    encInBuf.put(monoBytes, offset, chunk)
                                    val ptsUs = (totalMonoSamples * 1_000_000L) / inSampleRate
                                    encoder.queueInputBuffer(encInIdx, 0, chunk, ptsUs, 0)
                                    totalMonoSamples += chunk / 2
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
                        if (isEos) {
                            decoderDone = true
                        }
                    }
                }

                // 3. Guaranteed EOS delivery to encoder (retries if input buffer was temporarily busy)
                if (decoderDone && !eosSentToEncoder) {
                    val encInIdx = encoder.dequeueInputBuffer(TIMEOUT_US)
                    if (encInIdx >= 0) {
                        val ptsUs = (totalMonoSamples * 1_000_000L) / inSampleRate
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
            if (size >= 400) {
                TranscodeResult(true, size)
            } else {
                outFile.delete()
                TranscodeResult(false, 0, "File audio hasil kompresi kosong")
            }
        } catch (e: Exception) {
            outFile.delete()
            TranscodeResult(false, 0, e.message ?: "Gagal mengompres audio")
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
}
