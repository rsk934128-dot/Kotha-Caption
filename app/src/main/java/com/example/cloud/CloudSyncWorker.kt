package com.example.cloud

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.ai.CaptionAiEngine
import com.example.audio.CallRecordingBus
import com.example.data.CaptionSegmentEntity
import com.example.data.CaptionStatus
import com.example.data.PhotoRepository
import com.example.data.RecordingRepository
import com.example.data.UserSettingsRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.io.File
import java.util.concurrent.TimeUnit

private const val TAG = "CloudSyncWorker"
private const val UNIQUE_SYNC_WORK = "kotha_caption_cloud_sync_queue"
private const val PERIODIC_SYNC_WORK = "kotha_caption_periodic_sync_guard"

class CloudSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val currentUser = Firebase.auth.currentUser
        if (currentUser == null) {
            Log.d(TAG, "No authenticated user; skipping background sync until sign-in")
            return Result.success()
        }

        val localRepo = RecordingRepository(applicationContext)
        val photoRepo = PhotoRepository(applicationContext)
        val cloudRepo = CloudSyncRepository(applicationContext)
        val aiEngine = CaptionAiEngine()
        val settings = UserSettingsRepository(applicationContext).settingsFlow.first()
        com.example.audio.AlwaysOnGuardService.requestCallListenerRebind(applicationContext)

        if (!CallRecordingBus.state.value.isProcessingFinalCaptions) {
            localRepo.recoverStuckProcessingRecordings()
        }

        val pending = localRepo.getPendingSyncRecordings()
        val pendingPhotos = photoRepo.getPendingSyncPhotos()
        if (pending.isEmpty() && pendingPhotos.isEmpty()) {
            return Result.success()
        }

        var hadFailure = false
        for (item in pending) {
            try {
                var currentItem = item
                val rec = currentItem.recording

                // If recorded offline and AI captioning couldn't complete yet, run AI captioning now!
                if (rec.captionStatus == CaptionStatus.FAILED && rec.audioFilePath.isNotBlank()) {
                    val audioFile = File(rec.audioFilePath)
                    if (audioFile.exists() && audioFile.length() > 0L) {
                        runCatching {
                            val result = aiEngine.transcribeFullAudio(
                                audioFile = audioFile,
                                mimeType = rec.mimeType,
                                sourceLabel = rec.appSource.displayLabel,
                                language = settings.captionLanguage
                            )
                            val segments = result.segments.mapIndexed { idx, seg ->
                                CaptionSegmentEntity(
                                    recordingId = rec.id,
                                    startMs = seg.startMs,
                                    endMs = seg.endMs,
                                    speaker = seg.speaker,
                                    text = seg.text,
                                    translatedText = seg.translatedText,
                                    sortOrder = idx
                                )
                            }
                            localRepo.replaceCaptions(rec.id, segments)
                            localRepo.updateRecording(
                                rec.copy(
                                    title = result.title,
                                    languageDetected = result.languageDetected,
                                    summary = result.summary,
                                    captionStatus = CaptionStatus.COMPLETED,
                                    errorMessage = null
                                )
                            )
                            currentItem = localRepo.getRecording(rec.id) ?: currentItem
                        }.onFailure { err ->
                            Log.w(TAG, "Offline AI retry failed for ${rec.id}: ${err.message}")
                        }
                    }
                }

                val res = cloudRepo.syncRecordingToCloudAndWebsite(
                    item = currentItem,
                    localRepository = localRepo,
                    webhookUrl = settings.websiteWebhookUrl
                )
                if (res.isFailure) {
                    hadFailure = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed syncing recording ${item.recording.id}", e)
                hadFailure = true
            }
        }

        for (photo in pendingPhotos) {
            try {
                val res = cloudRepo.syncPhotoToCloudAndWebsite(
                    photo = photo,
                    photoRepository = photoRepo,
                    webhookUrl = settings.websiteWebhookUrl
                )
                if (res.isFailure) {
                    hadFailure = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed syncing photo ${photo.id}", e)
                hadFailure = true
            }
        }

        return if (hadFailure) Result.retry() else Result.success()
    }

    companion object {
        fun enqueueWhenOnline(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<CloudSyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_SYNC_WORK,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun ensurePeriodicSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val periodicRequest = PeriodicWorkRequestBuilder<CloudSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                PERIODIC_SYNC_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                periodicRequest
            )
        }
    }
}
