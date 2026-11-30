package com.example.download

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/**
 * Native Android MediaExtractor + MediaMuxer stream-copy remuxer (zero re-encoding).
 * - Combines separate HLS/DASH video + audio tracks into a single standard MP4.
 * - Remuxes MPEG-TS (.ts) into standard MP4 when H.264/HEVC + AAC codecs are compatible
 *   so Android Gallery and sharing apps play it universally.
 */
object MediaRemuxer {

    /**
     * Muxes separate video and audio files into one MP4 file.
     * Returns true if muxing succeeded and outputFile is non-empty.
     */
    fun muxVideoAndAudio(videoFile: File, audioFile: File, outputFile: File): Boolean {
        if (!videoFile.exists() || !audioFile.exists()) return false
        var muxer: MediaMuxer? = null
        var videoExtractor: MediaExtractor? = null
        var audioExtractor: MediaExtractor? = null

        return runCatching {
            videoExtractor = MediaExtractor().apply { setDataSource(videoFile.absolutePath) }
            audioExtractor = MediaExtractor().apply { setDataSource(audioFile.absolutePath) }

            val videoTrackIdx = findTrackIndex(videoExtractor!!, "video/")
            val audioTrackIdx = findTrackIndex(audioExtractor!!, "audio/")
            if (videoTrackIdx < 0 || audioTrackIdx < 0) return false

            videoExtractor!!.selectTrack(videoTrackIdx)
            audioExtractor!!.selectTrack(audioTrackIdx)

            val videoFormat = videoExtractor!!.getTrackFormat(videoTrackIdx)
            val audioFormat = audioExtractor!!.getTrackFormat(audioTrackIdx)

            if (outputFile.exists()) outputFile.delete()
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val muxVideoTrack = muxer!!.addTrack(videoFormat)
            val muxAudioTrack = muxer!!.addTrack(audioFormat)
            if (videoFormat.containsKey(MediaFormat.KEY_ROTATION)) {
                runCatching { muxer!!.setOrientationHint(videoFormat.getInteger(MediaFormat.KEY_ROTATION)) }
            }
            muxer!!.start()

            val buffer = ByteBuffer.allocate(1024 * 1024)
            copyTrackSamples(videoExtractor!!, muxer!!, muxVideoTrack, buffer)
            copyTrackSamples(audioExtractor!!, muxer!!, muxAudioTrack, buffer)

            muxer!!.stop()
            outputFile.exists() && outputFile.length() > 0L
        }.getOrElse {
            runCatching { outputFile.delete() }
            false
        }.also {
            runCatching { muxer?.release() }
            runCatching { videoExtractor?.release() }
            runCatching { audioExtractor?.release() }
        }
    }

    /**
     * Remuxes a single container (e.g., MPEG-TS .ts) into a standard MP4 file
     * if its video/audio tracks are MP4-compatible.
     */
    fun remuxToMp4(inputFile: File, outputFile: File): Boolean {
        if (!inputFile.exists() || inputFile.length() <= 0L) return false
        var muxer: MediaMuxer? = null
        var extractor: MediaExtractor? = null

        return runCatching {
            extractor = MediaExtractor().apply { setDataSource(inputFile.absolutePath) }
            val trackCount = extractor!!.trackCount
            if (trackCount <= 0) return false

            val sourceToMuxer = mutableMapOf<Int, Int>()
            if (outputFile.exists()) outputFile.delete()
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            var rotationHint: Int? = null
            for (i in 0 until trackCount) {
                val format = extractor!!.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (isMp4CompatibleMime(mime)) {
                    extractor!!.selectTrack(i)
                    val muxTrack = muxer!!.addTrack(format)
                    sourceToMuxer[i] = muxTrack
                    if (mime.startsWith("video/") && format.containsKey(MediaFormat.KEY_ROTATION)) {
                        rotationHint = runCatching { format.getInteger(MediaFormat.KEY_ROTATION) }.getOrNull()
                    }
                }
            }

            if (sourceToMuxer.isEmpty()) return false

            rotationHint?.let { runCatching { muxer!!.setOrientationHint(it) } }
            muxer!!.start()
            val buffer = ByteBuffer.allocate(1024 * 1024)
            val info = MediaCodec.BufferInfo()
            val lastPtsByTrack = mutableMapOf<Int, Long>()

            while (true) {
                val sampleTrack = extractor!!.sampleTrackIndex
                if (sampleTrack < 0) break
                val muxTrack = sourceToMuxer[sampleTrack]
                if (muxTrack == null) {
                    extractor!!.advance()
                    continue
                }
                buffer.clear()
                val size = extractor!!.readSampleData(buffer, 0)
                if (size < 0) break

                val rawPts = extractor!!.sampleTime.coerceAtLeast(0L)
                val prevPts = lastPtsByTrack[muxTrack] ?: -1L
                val safePts = if (rawPts <= prevPts) prevPts + 1L else rawPts
                lastPtsByTrack[muxTrack] = safePts

                info.offset = 0
                info.size = size
                info.presentationTimeUs = safePts
                info.flags = mapSampleFlags(extractor!!.sampleFlags)
                muxer!!.writeSampleData(muxTrack, buffer, info)
                extractor!!.advance()
            }

            muxer!!.stop()
            outputFile.exists() && outputFile.length() > 0L
        }.getOrElse {
            runCatching { outputFile.delete() }
            false
        }.also {
            runCatching { muxer?.release() }
            runCatching { extractor?.release() }
        }
    }

    private fun findTrackIndex(extractor: MediaExtractor, mimePrefix: String): Int {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith(mimePrefix)) return i
        }
        return -1
    }

    private fun isMp4CompatibleMime(mime: String): Boolean {
        return mime == MediaFormat.MIMETYPE_VIDEO_AVC ||
            mime == MediaFormat.MIMETYPE_VIDEO_HEVC ||
            mime == MediaFormat.MIMETYPE_VIDEO_MPEG4 ||
            mime == MediaFormat.MIMETYPE_AUDIO_AAC ||
            mime == MediaFormat.MIMETYPE_AUDIO_MPEG
    }

    private fun copyTrackSamples(
        extractor: MediaExtractor,
        muxer: MediaMuxer,
        muxTrackIndex: Int,
        buffer: ByteBuffer
    ) {
        val info = MediaCodec.BufferInfo()
        var lastPts = -1L
        while (true) {
            buffer.clear()
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) break
            val rawPts = extractor.sampleTime.coerceAtLeast(0L)
            val safePts = if (rawPts <= lastPts) lastPts + 1L else rawPts
            lastPts = safePts

            info.offset = 0
            info.size = size
            info.presentationTimeUs = safePts
            info.flags = mapSampleFlags(extractor.sampleFlags)
            muxer.writeSampleData(muxTrackIndex, buffer, info)
            extractor.advance()
        }
    }

    private fun mapSampleFlags(extractorFlags: Int): Int {
        var flags = 0
        if ((extractorFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
            flags = flags or MediaCodec.BUFFER_FLAG_KEY_FRAME
        }
        return flags
    }
}
