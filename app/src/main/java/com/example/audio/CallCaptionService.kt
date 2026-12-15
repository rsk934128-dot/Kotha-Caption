package com.example.audio

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.ai.CaptionAiEngine
import com.example.data.CallAppSource
import com.example.data.CallRecordingEntity
import com.example.data.CaptionLanguage
import com.example.data.CaptionSegmentEntity
import com.example.data.CaptionStatus
import com.example.data.CaptureMode
import com.example.data.LiveCaptionLine
import com.example.data.RecordingRepository
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "CallCaptionService"
private const val NOTIFICATION_ID = 4102
private const val LIVE_CHUNK_DURATION_MS = 12_000L
private const val LIVE_STREAM_INTERVAL_MS = 4_000L
private const val SILENCE_RMS_THRESHOLD = 0.015f

class CallCaptionService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val aiEngine by lazy { CaptionAiEngine() }
    private val repository by lazy { RecordingRepository(applicationContext) }

    private val isRecordingFlag = AtomicBoolean(false)
    private var recordingJob: Job? = null
    private var timerJob: Job? = null
    private var mediaProjection: MediaProjection? = null

    private var currentSource: CallAppSource = CallAppSource.WHATSAPP
    private var currentMode: CaptureMode = CaptureMode.MIC_SPEAKER
    private var currentLanguage: CaptionLanguage = CaptionLanguage.BILINGUAL
    private var liveChunkEnabled: Boolean = true
    private var currentOutputFile: File? = null
    private var recordingStartTimeMs: Long = 0L
    private var currentSessionId: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                if (isRecordingFlag.get()) return START_NOT_STICKY
                val sourceName = intent.getStringExtra(EXTRA_SOURCE) ?: CallAppSource.WHATSAPP.name
                val modeName = intent.getStringExtra(EXTRA_MODE) ?: CaptureMode.MIC_SPEAKER.name
                val langName = intent.getStringExtra(EXTRA_LANGUAGE) ?: CaptionLanguage.BILINGUAL.name
                liveChunkEnabled = intent.getBooleanExtra(EXTRA_LIVE_CHUNKS, true)

                currentSource = runCatching { CallAppSource.valueOf(sourceName) }.getOrDefault(CallAppSource.WHATSAPP)
                currentMode = runCatching { CaptureMode.valueOf(modeName) }.getOrDefault(CaptureMode.MIC_SPEAKER)
                currentLanguage = runCatching { CaptionLanguage.valueOf(langName) }.getOrDefault(CaptionLanguage.BILINGUAL)

                val projectionCode = intent.getIntExtra(EXTRA_PROJECTION_RESULT_CODE, Activity.RESULT_CANCELED)
                val projectionData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_PROJECTION_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_PROJECTION_DATA)
                }

                val hasProjection = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                    currentMode == CaptureMode.MIC_AND_INTERNAL &&
                    projectionCode == Activity.RESULT_OK &&
                    projectionData != null

                if (!startAsForeground(hasProjection)) {
                    return START_NOT_STICKY
                }

                if (hasProjection && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && projectionData != null) {
                    val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                    mediaProjection = mpm.getMediaProjection(projectionCode, projectionData)?.apply {
                        registerCallback(
                            object : MediaProjection.Callback() {
                                override fun onStop() {
                                    Log.d(TAG, "MediaProjection stopped by system")
                                }
                            },
                            Handler(Looper.getMainLooper())
                        )
                    }
                }

                beginCapture()
            }

            ACTION_STOP -> {
                stopCaptureAndProcess()
            }
        }
        return START_NOT_STICKY
    }

    private fun startAsForeground(includeMediaProjection: Boolean): Boolean {
        return runCatching {
            val notification = buildNotification(
                elapsedLabel = "00:00",
                latestCaption = "${currentSource.displayLabel} কল রেকর্ড হচ্ছে…"
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val fgsType = if (includeMediaProjection) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                }
                startForeground(NOTIFICATION_ID, notification, fgsType)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.onFailure { err ->
            Log.e(TAG, "Unable to promote CallCaptionService to foreground: ${err.message}", err)
            stopSelf()
        }.isSuccess
    }

    @SuppressLint("MissingPermission")
    private fun beginCapture() {
        isRecordingFlag.set(true)
        recordingStartTimeMs = System.currentTimeMillis()
        currentSessionId = "live_${recordingStartTimeMs}"
        CallRecordingBus.update {
            it.copy(
                isRecording = true,
                isProcessingFinalCaptions = false,
                activeSource = currentSource,
                activeMode = currentMode,
                elapsedMs = 0L,
                waveformBars = List(36) { 0.08f },
                liveCaptions = emptyList(),
                isChunkAnalyzing = false,
                lastCompletedRecordingId = null,
                errorMessage = null
            )
        }

        val recordingsDir = File(filesDir, "recordings").apply { mkdirs() }
        val fileName = "call_${System.currentTimeMillis()}.wav"
        val outFile = File(recordingsDir, fileName)
        currentOutputFile = outFile

        timerJob = serviceScope.launch {
            while (isActive && isRecordingFlag.get()) {
                val elapsed = System.currentTimeMillis() - recordingStartTimeMs
                CallRecordingBus.update { it.copy(elapsedMs = elapsed) }
                val latestText = CallRecordingBus.state.value.liveCaptions.lastOrNull()?.text
                    ?: "${currentSource.displayLabel} অডিও ক্যাপচার চালু আছে…"
                updateNotification(RecordingRepository.formatMs(elapsed), latestText)
                delay(1000L)
            }
        }

        recordingJob = serviceScope.launch {
            var micRecord: AudioRecord? = null
            var playbackRecord: AudioRecord? = null
            var totalPcmWritten = 0L
            val chunkBuffer = ByteArrayOutputStream()
            val liveStreamBuffer = ByteArrayOutputStream()
            var chunkMaxRms = 0f
            var lastChunkDispatchedAt = System.currentTimeMillis()
            var lastStreamDispatchedAt = System.currentTimeMillis()
            var liveStreamSeq = 0L
            val liveSyncSettings = runCatching {
                com.example.data.UserSettingsRepository(applicationContext).settingsFlow.first()
            }.getOrNull()

            try {
                val minBufSize = AudioRecord.getMinBufferSize(
                    WavFileUtils.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(4096)

                micRecord = createBestMicRecorder(minBufSize * 2)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mediaProjection != null) {
                    runCatching {
                        val captureConfig = AudioPlaybackCaptureConfiguration.Builder(mediaProjection!!)
                            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                            .addMatchingUsage(AudioAttributes.USAGE_GAME)
                            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                            .build()
                        val audioFormat = AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(WavFileUtils.SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                            .build()
                        playbackRecord = AudioRecord.Builder()
                            .setAudioFormat(audioFormat)
                            .setBufferSizeInBytes(minBufSize * 2)
                            .setAudioPlaybackCaptureConfig(captureConfig)
                            .build()
                    }.onFailure { err ->
                        Log.w(TAG, "Playback capture unavailable, falling back to mic only", err)
                    }
                }

                if (micRecord == null || micRecord.state != AudioRecord.STATE_INITIALIZED) {
                    throw IllegalStateException("Microphone failed to initialize.")
                }

                micRecord.startRecording()
                if (playbackRecord?.state == AudioRecord.STATE_INITIALIZED) {
                    playbackRecord?.startRecording()
                } else {
                    playbackRecord?.release()
                    playbackRecord = null
                }

                FileOutputStream(outFile).use { fos ->
                    fos.write(WavFileUtils.buildWavHeader(0L))
                    val micBuf = ByteArray(minBufSize)
                    val playBuf = ByteArray(minBufSize)
                    val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    var consecutiveZeroMs = 0L
                    var micBlockedWarned = false

                    while (isActive && isRecordingFlag.get()) {
                        val micRead = micRecord.read(micBuf, 0, micBuf.size)
                        if (micRead > 0) {
                            val activeBuffer = if (playbackRecord != null) {
                                val playRead = playbackRecord!!.read(playBuf, 0, micRead)
                                if (playRead > 0) {
                                    mixPcm16(micBuf, playBuf, minOf(micRead, playRead))
                                } else {
                                    micBuf
                                }
                            } else {
                                micBuf
                            }

                            fos.write(activeBuffer, 0, micRead)
                            totalPcmWritten += micRead

                            val rms = WavFileUtils.computeNormalizedRms(activeBuffer, micRead)
                            CallRecordingBus.pushWaveformSample(rms)
                            if (rms > chunkMaxRms) chunkMaxRms = rms

                            val frameMs = (micRead * 1000L) / WavFileUtils.BYTES_PER_SECOND
                            if (rms < 0.0002f) {
                                consecutiveZeroMs += frameMs
                                if (!micBlockedWarned && consecutiveZeroMs >= 5_000L &&
                                    audioManager?.mode == AudioManager.MODE_IN_COMMUNICATION
                                ) {
                                    micBlockedWarned = true
                                    CallRecordingBus.update {
                                        it.copy(
                                            errorMessage = "WhatsApp/imo কল চলাকালীন Android OS মাইক্রোফোন সীমিত করেছে। কল স্পিকার অন করুন অথবা কল শুরু করার আগেই Studio থেকে রেকর্ড চালু রাখুন।"
                                        )
                                    }
                                }
                            } else {
                                consecutiveZeroMs = 0L
                                if (micBlockedWarned) {
                                    micBlockedWarned = false
                                    CallRecordingBus.update { it.copy(errorMessage = null) }
                                }
                            }

                            val now = System.currentTimeMillis()
                            if (liveSyncSettings?.autoSyncWebsiteEnabled == true &&
                                com.google.firebase.Firebase.auth.currentUser != null
                            ) {
                                liveStreamBuffer.write(activeBuffer, 0, micRead)
                                if (now - lastStreamDispatchedAt >= LIVE_STREAM_INTERVAL_MS &&
                                    liveStreamBuffer.size() >= WavFileUtils.BYTES_PER_SECOND
                                ) {
                                    val streamPcm16k = liveStreamBuffer.toByteArray()
                                    liveStreamBuffer.reset()
                                    lastStreamDispatchedAt = now
                                    val seq = ++liveStreamSeq
                                    val elapsedNow = now - recordingStartTimeMs
                                    val latestCap = CallRecordingBus.state.value.liveCaptions.lastOrNull()?.text.orEmpty()
                                    dispatchLiveAudioStream(
                                        sessionId = currentSessionId,
                                        elapsedMs = elapsedNow,
                                        seq = seq,
                                        pcm16k = streamPcm16k,
                                        latestCaption = latestCap,
                                        webhookUrl = liveSyncSettings.websiteWebhookUrl
                                    )
                                }
                            }

                            if (liveChunkEnabled) {
                                chunkBuffer.write(activeBuffer, 0, micRead)
                                if (now - lastChunkDispatchedAt >= LIVE_CHUNK_DURATION_MS &&
                                    chunkBuffer.size() > WavFileUtils.BYTES_PER_SECOND * 2
                                ) {
                                    val chunkPcm = chunkBuffer.toByteArray()
                                    val hasSpeech = chunkMaxRms >= SILENCE_RMS_THRESHOLD
                                    chunkBuffer.reset()
                                    chunkMaxRms = 0f
                                    lastChunkDispatchedAt = now
                                    if (hasSpeech) {
                                        val stamp = RecordingRepository.formatMs(now - recordingStartTimeMs)
                                        dispatchLiveChunkCaption(chunkPcm, stamp)
                                    }
                                }
                            }
                        }
                    }
                    fos.flush()
                }
                WavFileUtils.updateWavHeader(outFile, totalPcmWritten)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Audio capture error", e)
                CallRecordingBus.update {
                    it.copy(errorMessage = e.localizedMessage ?: "Audio capture error.")
                }
            } finally {
                runCatching { micRecord?.stop() }
                runCatching { micRecord?.release() }
                runCatching { playbackRecord?.stop() }
                runCatching { playbackRecord?.release() }
                runCatching { mediaProjection?.stop() }
                mediaProjection = null
                if (outFile.exists()) {
                    WavFileUtils.updateWavHeader(outFile, totalPcmWritten)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createBestMicRecorder(bufferBytes: Int): AudioRecord? {
        val sources = listOf(
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.CAMCORDER
        )
        for (source in sources) {
            val candidate = runCatching {
                AudioRecord(
                    source,
                    WavFileUtils.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes
                )
            }.getOrNull()
            if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                return candidate
            }
            runCatching { candidate?.release() }
        }
        return null
    }

    private fun mixPcm16(micBytes: ByteArray, playBytes: ByteArray, byteCount: Int): ByteArray {
        val mixed = ByteArray(byteCount)
        var i = 0
        while (i + 1 < byteCount) {
            val micSample = ((micBytes[i + 1].toInt() shl 8) or (micBytes[i].toInt() and 0xFF))
            val playSample = ((playBytes[i + 1].toInt() shl 8) or (playBytes[i].toInt() and 0xFF))
            val sum = (micSample + playSample).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            mixed[i] = (sum and 0xFF).toByte()
            mixed[i + 1] = ((sum shr 8) and 0xFF).toByte()
            i += 2
        }
        return mixed
    }

    private fun dispatchLiveAudioStream(
        sessionId: String,
        elapsedMs: Long,
        seq: Long,
        pcm16k: ByteArray,
        latestCaption: String,
        webhookUrl: String
    ) {
        serviceScope.launch {
            runCatching {
                val pcm8k = WavFileUtils.downsample16kTo8k(pcm16k)
                if (pcm8k.isNotEmpty()) {
                    com.example.cloud.CloudSyncRepository(applicationContext).publishLiveCallChunk(
                        sessionId = sessionId,
                        appSource = currentSource,
                        elapsedMs = elapsedMs,
                        chunkSeq = seq,
                        pcm8kBytes = pcm8k,
                        latestCaption = latestCaption,
                        webhookUrl = webhookUrl
                    )
                }
            }
        }
    }

    private fun dispatchLiveChunkCaption(chunkPcm: ByteArray, timestampLabel: String) {
        serviceScope.launch {
            CallRecordingBus.update { it.copy(isChunkAnalyzing = true) }
            try {
                val wavBytes = WavFileUtils.wrapPcmAsWav(chunkPcm)
                val caption = aiEngine.transcribeLiveChunk(wavBytes, currentLanguage)
                if (caption.isNotBlank()) {
                    val line = LiveCaptionLine(
                        id = System.currentTimeMillis(),
                        timestampLabel = timestampLabel,
                        text = caption
                    )
                    CallRecordingBus.appendLiveCaption(line)
                    val elapsed = RecordingRepository.formatMs(System.currentTimeMillis() - recordingStartTimeMs)
                    updateNotification(elapsed, caption)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Live chunk caption skipped: ${e.message}")
            } finally {
                CallRecordingBus.update { it.copy(isChunkAnalyzing = false) }
            }
        }
    }

    private fun stopCaptureAndProcess() {
        if (!isRecordingFlag.compareAndSet(true, false)) {
            stopSelf()
            return
        }
        timerJob?.cancel()
        val durationMs = (System.currentTimeMillis() - recordingStartTimeMs).coerceAtLeast(1000L)
        val audioFile = currentOutputFile

        CallRecordingBus.update {
            it.copy(
                isRecording = false,
                isProcessingFinalCaptions = true
            )
        }

        serviceScope.launch {
            recordingJob?.join()
            if (audioFile == null || !audioFile.exists() || audioFile.length() <= WavFileUtils.HEADER_SIZE) {
                CallRecordingBus.update {
                    it.copy(
                        isProcessingFinalCaptions = false,
                        errorMessage = "No audio was captured."
                    )
                }
                stopForegroundCompat()
                stopSelf()
                return@launch
            }

            val timeLabel = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date())
            val currentUid = com.google.firebase.Firebase.auth.currentUser?.uid.orEmpty()
            val initialEntity = CallRecordingEntity(
                title = "${currentSource.displayLabel} Call • $timeLabel",
                appSource = currentSource,
                audioFilePath = audioFile.absolutePath,
                mimeType = "audio/wav",
                durationMs = durationMs,
                captionStatus = CaptionStatus.PROCESSING,
                syncStatus = com.example.data.SyncStatus.PENDING_UPLOAD,
                ownerUid = currentUid
            )
            val recordingId = repository.createRecording(initialEntity)

            try {
                val result = aiEngine.transcribeFullAudio(
                    audioFile = audioFile,
                    mimeType = "audio/wav",
                    sourceLabel = currentSource.displayLabel,
                    language = currentLanguage
                )
                val segments = result.segments.mapIndexed { idx, seg ->
                    CaptionSegmentEntity(
                        recordingId = recordingId,
                        startMs = seg.startMs,
                        endMs = seg.endMs,
                        speaker = seg.speaker,
                        text = seg.text,
                        translatedText = seg.translatedText,
                        sortOrder = idx
                    )
                }
                repository.replaceCaptions(recordingId, segments)
                repository.updateRecording(
                    initialEntity.copy(
                        id = recordingId,
                        title = result.title,
                        languageDetected = result.languageDetected,
                        summary = result.summary,
                        captionStatus = CaptionStatus.COMPLETED
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Full AI captioning deferred (may be offline)", e)
                repository.updateRecording(
                    initialEntity.copy(
                        id = recordingId,
                        captionStatus = CaptionStatus.FAILED,
                        errorMessage = e.localizedMessage ?: "AI captioning failed — will retry when online."
                    )
                )
            }

            // Mark live stream ended, then upload final recording & captions
            val cloudRepo = com.example.cloud.CloudSyncRepository(applicationContext)
            if (com.google.firebase.Firebase.auth.currentUser != null) {
                cloudRepo.endLiveCallSession(
                    sessionId = currentSessionId,
                    appSource = currentSource,
                    finalDurationMs = durationMs
                )
            }

            // Immediately attempt Cloud/Website upload if signed in & autoSync enabled; otherwise queue for online
            val settings = com.example.data.UserSettingsRepository(applicationContext).settingsFlow.first()
            if (settings.autoSyncWebsiteEnabled) {
                val item = repository.getRecording(recordingId)
                val user = com.google.firebase.Firebase.auth.currentUser
                if (item != null && user != null) {
                    val syncRes = cloudRepo.syncRecordingToCloudAndWebsite(
                        item = item,
                        localRepository = repository,
                        webhookUrl = settings.websiteWebhookUrl
                    )
                    if (syncRes.isFailure) {
                        com.example.cloud.CloudSyncWorker.enqueueWhenOnline(applicationContext)
                    }
                } else {
                    com.example.cloud.CloudSyncWorker.enqueueWhenOnline(applicationContext)
                }
            }

            CallRecordingBus.update {
                it.copy(
                    isProcessingFinalCaptions = false,
                    lastCompletedRecordingId = recordingId
                )
            }
            stopForegroundCompat()
            stopSelf()
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                getString(R.string.notification_channel_id),
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(elapsedLabel: String, latestCaption: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, CallCaptionService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, getString(R.string.notification_channel_id))
            .setSmallIcon(R.drawable.ic_stat_kotha)
            .setContentTitle("${currentSource.displayLabel} • Recording ($elapsedLabel)")
            .setContentText(latestCaption)
            .setStyle(NotificationCompat.BigTextStyle().bigText(latestCaption))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.notification_stop_action), stopIntent)
            .build()
    }

    private fun updateNotification(elapsedLabel: String, latestCaption: String) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            nm.notify(NOTIFICATION_ID, buildNotification(elapsedLabel, latestCaption))
        }.onFailure { err ->
            Log.w(TAG, "Notification update skipped: ${err.message}")
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        AlwaysOnGuardService.requestCallListenerRebind(applicationContext)
    }

    override fun onDestroy() {
        isRecordingFlag.set(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.example.audio.action.START_CAPTURE"
        const val ACTION_STOP = "com.example.audio.action.STOP_CAPTURE"
        const val EXTRA_SOURCE = "extra_source"
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_LANGUAGE = "extra_language"
        const val EXTRA_LIVE_CHUNKS = "extra_live_chunks"
        const val EXTRA_PROJECTION_RESULT_CODE = "extra_projection_code"
        const val EXTRA_PROJECTION_DATA = "extra_projection_data"
    }
}
