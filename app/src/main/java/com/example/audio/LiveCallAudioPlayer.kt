package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Base64
import android.util.Log
import com.example.cloud.CloudLiveSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "LiveCallAudioPlayer"

class LiveCallAudioPlayer {
    private var audioTrack: AudioTrack? = null
    private var currentSampleRate: Int = 8_000
    private var lastSessionId: String = ""
    private var lastSeq: Long = -1L

    @Synchronized
    fun resetCursor() {
        lastSessionId = ""
        lastSeq = -1L
    }

    @Synchronized
    fun stop() {
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
        }
        audioTrack = null
        resetCursor()
    }

    suspend fun playSessionChunkIfNew(session: CloudLiveSession) {
        if (!session.active || session.latestPcmBase64.isBlank()) return
        if (session.sessionId == lastSessionId && session.chunkSeq <= lastSeq) return

        val pcmBytes = withContext(Dispatchers.Default) {
            runCatching { Base64.decode(session.latestPcmBase64, Base64.DEFAULT) }.getOrNull()
        } ?: return
        if (pcmBytes.isEmpty()) return

        lastSessionId = session.sessionId
        lastSeq = session.chunkSeq

        withContext(Dispatchers.IO) {
            writePcmToTrack(
                pcmBytes = pcmBytes,
                sampleRate = session.sampleRate.toInt().coerceIn(8_000, 48_000)
            )
        }
    }

    @Synchronized
    private fun writePcmToTrack(pcmBytes: ByteArray, sampleRate: Int) {
        try {
            if (audioTrack == null || currentSampleRate != sampleRate) {
                audioTrack?.release()
                currentSampleRate = sampleRate
                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(8192)

                audioTrack = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 4)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }

            val track = audioTrack ?: return
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                track.play()
            }
            var offset = 0
            while (offset < pcmBytes.size) {
                val written = track.write(pcmBytes, offset, pcmBytes.size - offset)
                if (written <= 0) break
                offset += written
            }
        } catch (e: Exception) {
            Log.w(TAG, "AudioTrack playback error: ${e.message}")
        }
    }
}
