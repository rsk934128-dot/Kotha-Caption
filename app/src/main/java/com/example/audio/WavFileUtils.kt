package com.example.audio

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

object WavFileUtils {
    const val SAMPLE_RATE = 16_000
    const val CLOUD_SAMPLE_RATE = 8_000
    const val CHANNELS = 1
    const val BITS_PER_SAMPLE = 16
    const val HEADER_SIZE = 44
    const val BYTES_PER_SECOND = SAMPLE_RATE * CHANNELS * (BITS_PER_SAMPLE / 8)
    const val MAX_INLINE_CHUNK_BYTES = 14 * 1024 * 1024 // 14 MB per Gemini chunk (<20 MB limit)
    private const val MAX_CLOUD_PCM_SLICE_BYTES = 320_000 // ~20s at 8kHz (~427KB base64, well under 1MB Firestore doc limit)

    fun buildWavHeader(pcmDataSize: Long, sampleRate: Int = SAMPLE_RATE): ByteArray {
        val totalDataLen = pcmDataSize + 36
        val byteRate = sampleRate * CHANNELS * BITS_PER_SAMPLE / 8
        val blockAlign = (CHANNELS * BITS_PER_SAMPLE / 8).toShort()

        return ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(totalDataLen.toInt())
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM subchunk size
            putShort(1.toShort()) // AudioFormat = 1 (PCM)
            putShort(CHANNELS.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign)
            putShort(BITS_PER_SAMPLE.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcmDataSize.toInt())
        }.array()
    }

    fun updateWavHeader(file: File, pcmDataSize: Long) {
        if (!file.exists()) return
        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0)
            raf.write(buildWavHeader(pcmDataSize, SAMPLE_RATE))
        }
    }

    fun wrapPcmAsWav(pcmBytes: ByteArray, sampleRate: Int = SAMPLE_RATE): ByteArray {
        val out = ByteArrayOutputStream(HEADER_SIZE + pcmBytes.size)
        out.write(buildWavHeader(pcmBytes.size.toLong(), sampleRate))
        out.write(pcmBytes)
        return out.toByteArray()
    }

    fun splitWavIntoChunks(wavFile: File): List<Pair<Long, ByteArray>> {
        val allBytes = wavFile.readBytes()
        if (allBytes.size <= HEADER_SIZE) return emptyList()
        val pcmTotal = allBytes.size - HEADER_SIZE
        if (allBytes.size <= MAX_INLINE_CHUNK_BYTES) {
            return listOf(0L to allBytes)
        }

        val alignedChunkPcmSize = (MAX_INLINE_CHUNK_BYTES / 2) * 2
        val chunks = mutableListOf<Pair<Long, ByteArray>>()
        var offset = 0
        while (offset < pcmTotal) {
            val end = minOf(offset + alignedChunkPcmSize, pcmTotal)
            val slice = allBytes.copyOfRange(HEADER_SIZE + offset, HEADER_SIZE + end)
            val offsetMs = (offset.toLong() * 1000L) / BYTES_PER_SECOND
            chunks.add(offsetMs to wrapPcmAsWav(slice, SAMPLE_RATE))
            offset = end
        }
        return chunks
    }

    /**
     * Downsamples 16kHz 16-bit mono WAV to 8kHz 16-bit mono PCM slices (<= 320KB each)
     * for reliable Firestore chunked storage (<1MB doc limit) and universal web playback.
     */
    fun extractCloudAudioChunks(file: File, mimeType: String): Pair<Int, List<ByteArray>> {
        val raw = file.readBytes()
        if (raw.isEmpty()) return CLOUD_SAMPLE_RATE to emptyList()

        val pcm8k = if (mimeType == "audio/wav" && raw.size > HEADER_SIZE) {
            val pcm16kLen = raw.size - HEADER_SIZE
            val out = ByteArrayOutputStream(pcm16kLen / 2)
            // Keep every 2nd 16-bit sample (16kHz -> 8kHz)
            var i = HEADER_SIZE
            while (i + 3 < raw.size) {
                out.write(raw[i].toInt())
                out.write(raw[i + 1].toInt())
                i += 4
            }
            out.toByteArray()
        } else {
            raw
        }

        val slices = mutableListOf<ByteArray>()
        var offset = 0
        val maxChunks = 60
        while (offset < pcm8k.size && slices.size < maxChunks) {
            val end = minOf(offset + MAX_CLOUD_PCM_SLICE_BYTES, pcm8k.size)
            slices.add(pcm8k.copyOfRange(offset, end))
            offset = end
        }
        return CLOUD_SAMPLE_RATE to slices
    }

    fun downsample16kTo8k(pcm16kBytes: ByteArray): ByteArray {
        if (pcm16kBytes.size < 4) return ByteArray(0)
        val out = ByteArrayOutputStream(pcm16kBytes.size / 2)
        var i = 0
        while (i + 3 < pcm16kBytes.size) {
            out.write(pcm16kBytes[i].toInt())
            out.write(pcm16kBytes[i + 1].toInt())
            i += 4
        }
        return out.toByteArray()
    }

    fun computeNormalizedRms(pcmBytes: ByteArray, length: Int): Float {
        if (length < 2) return 0f
        var sumSquares = 0.0
        var sampleCount = 0
        var i = 0
        while (i + 1 < length) {
            val lo = pcmBytes[i].toInt() and 0xFF
            val hi = pcmBytes[i + 1].toInt()
            val sample = (hi shl 8) or lo
            sumSquares += sample.toDouble() * sample.toDouble()
            sampleCount++
            i += 2
        }
        if (sampleCount == 0) return 0f
        val rms = sqrt(sumSquares / sampleCount)
        return (rms / 12_000.0).toFloat().coerceIn(0f, 1f)
    }
}
