package com.example.cloud

import android.content.Context
import android.util.Base64
import android.util.Log
import com.example.R
import com.example.audio.WavFileUtils
import com.example.data.CallAppSource
import com.example.data.CallRecordingEntity
import com.example.data.CaptionSegmentEntity
import com.example.data.CaptionStatus
import com.example.data.PhotoItemEntity
import com.example.data.PhotoRepository
import com.example.data.PhotoUtils
import com.example.data.RecordingRepository
import com.example.data.RecordingWithCaptions
import com.example.data.SyncStatus
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

private const val TAG = "CloudSyncRepository"

class CloudSyncRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing cloud sync.")
    }

    suspend fun ensureUserProfile(
        user: FirebaseUser,
        webhookUrl: String,
        autoSyncEnabled: Boolean
    ): Result<Unit> {
        val path = "users/${user.uid}"
        return try {
            val uid = requireUserId()
            check(uid == user.uid) { "Signed-in user mismatch" }
            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            val safeEmail = (user.email ?: "").take(200)
            val safeName = (user.displayName ?: "Kotha User").take(120)
            val safeWebhook = webhookUrl.trim().take(500)

            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "email" to safeEmail,
                    "displayName" to safeName,
                    "webhookUrl" to safeWebhook,
                    "autoSyncEnabled" to autoSyncEnabled,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                val updates = mapOf(
                    "email" to safeEmail,
                    "displayName" to safeName,
                    "webhookUrl" to safeWebhook,
                    "autoSyncEnabled" to autoSyncEnabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeUserProfile(userId: String): Flow<UserAccountProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserAccountProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeCloudRecordings(userId: String): Flow<List<CloudRecording>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/recordings"
        emitAll(
            db.collection("users").document(uid).collection("recordings")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CloudRecording::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeCloudPhotos(userId: String): Flow<List<CloudPhoto>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/photos"
        emitAll(
            db.collection("users").document(uid).collection("photos")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CloudPhoto::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeLiveCallSession(userId: String): Flow<CloudLiveSession?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/liveSessions/active"
        emitAll(
            db.collection("users").document(uid)
                .collection("liveSessions").document("active")
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(CloudLiveSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun syncRecordingToCloudAndWebsite(
        item: RecordingWithCaptions,
        localRepository: RecordingRepository,
        webhookUrl: String
    ): Result<String> {
        val rec = item.recording
        var currentPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/recordings"
        return try {
            val uid = requireUserId()
            val cloudDocId = rec.cloudDocId.ifBlank { "rec_${rec.id}_${rec.createdAt}" }
                .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                .take(120)

            localRepository.updateRecording(
                rec.copy(
                    syncStatus = SyncStatus.UPLOADING,
                    cloudDocId = cloudDocId,
                    syncError = null,
                    ownerUid = uid
                )
            )

            val audioFile = File(rec.audioFilePath)
            val (sampleRate, pcmChunks) = withContext(Dispatchers.IO) {
                if (audioFile.exists() && audioFile.length() > 0L) {
                    WavFileUtils.extractCloudAudioChunks(audioFile, rec.mimeType)
                } else {
                    WavFileUtils.CLOUD_SAMPLE_RATE to emptyList()
                }
            }

            val boundedCaptions = item.orderedSegments.take(300).map { seg ->
                mapOf(
                    "startMs" to seg.startMs,
                    "endMs" to seg.endMs,
                    "speaker" to seg.speaker.take(60),
                    "text" to seg.text.take(1000),
                    "translatedText" to seg.translatedText.take(1000)
                )
            }

            val docRef = db.collection("users").document(uid)
                .collection("recordings").document(cloudDocId)
            currentPath = docRef.path

            val existingSnap = docRef.get().await()
            val safeTitle = rec.title.ifBlank { "Call Recording" }.take(200)
            val safeLanguage = rec.languageDetected.take(100)
            val safeSummary = rec.summary.take(2000)

            if (!existingSnap.exists()) {
                val createPayload = mapOf(
                    "userId" to uid,
                    "localId" to rec.id,
                    "title" to safeTitle,
                    "appSource" to rec.appSource.name,
                    "durationMs" to rec.durationMs.coerceIn(0L, 86_400_000L),
                    "languageDetected" to safeLanguage,
                    "summary" to safeSummary,
                    "captionStatus" to rec.captionStatus.name,
                    "audioFormat" to rec.mimeType.take(40),
                    "audioChunkCount" to pcmChunks.size.toLong(),
                    "captions" to boundedCaptions,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            } else {
                val updatePayload = mapOf(
                    "title" to safeTitle,
                    "languageDetected" to safeLanguage,
                    "summary" to safeSummary,
                    "captionStatus" to rec.captionStatus.name,
                    "audioChunkCount" to pcmChunks.size.toLong(),
                    "captions" to boundedCaptions,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            }

            // Upload playable audio chunks under recordings/{cloudDocId}/audioChunks
            if (pcmChunks.isNotEmpty()) {
                val chunksColl = docRef.collection("audioChunks")
                val existingChunks = chunksColl.get().await()
                if (existingChunks.isEmpty) {
                    for ((index, slice) in pcmChunks.withIndex()) {
                        val chunkId = "chunk_$index"
                        currentPath = "${docRef.path}/audioChunks/$chunkId"
                        val b64 = Base64.encodeToString(slice, Base64.NO_WRAP).take(700_000)
                        val chunkPayload = mapOf(
                            "userId" to uid,
                            "recordingId" to cloudDocId,
                            "chunkIndex" to index.toLong(),
                            "totalChunks" to pcmChunks.size.toLong(),
                            "sampleRate" to sampleRate.toLong(),
                            "pcmBase64" to b64,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                        chunksColl.document(chunkId).set(chunkPayload).await()
                    }
                }
            }

            // Push to user's custom Website Webhook URL if configured
            val cleanWebhook = webhookUrl.trim()
            if (cleanWebhook.startsWith("https://") || cleanWebhook.startsWith("http://")) {
                postRecordingToWebhook(
                    webhookUrl = cleanWebhook,
                    userId = uid,
                    userEmail = auth.currentUser?.email.orEmpty(),
                    cloudDocId = cloudDocId,
                    item = item,
                    audioFile = audioFile
                )
            }

            localRepository.updateRecording(
                rec.copy(
                    syncStatus = SyncStatus.SYNCED,
                    cloudDocId = cloudDocId,
                    syncError = null,
                    ownerUid = uid
                )
            )
            Result.success(cloudDocId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, currentPath)
            localRepository.updateRecording(
                rec.copy(
                    syncStatus = SyncStatus.FAILED,
                    syncError = e.localizedMessage ?: "Sync failed — will retry when online"
                )
            )
            Result.failure(e)
        }
    }

    suspend fun downloadCloudAudioToFile(
        userId: String,
        cloudDocId: String,
        outputDir: File
    ): Result<File> {
        val path = "users/$userId/recordings/$cloudDocId/audioChunks"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val snap = db.collection("users").document(uid)
                .collection("recordings").document(cloudDocId)
                .collection("audioChunks")
                .orderBy("chunkIndex", Query.Direction.ASCENDING)
                .get()
                .await()

            val chunks = snap.toObjects(CloudAudioChunk::class.java)
            if (chunks.isEmpty()) {
                return Result.failure(IllegalStateException("No audio chunks found in cloud for this recording."))
            }

            val outFile = withContext(Dispatchers.IO) {
                outputDir.mkdirs()
                val target = File(outputDir, "cloud_$cloudDocId.wav")
                val sampleRate = chunks.first().sampleRate.toInt().coerceIn(8000, 48000)
                val pcmOut = ByteArrayOutputStream()
                chunks.sortedBy { it.chunkIndex }.forEach { chunk ->
                    val decoded = Base64.decode(chunk.pcmBase64, Base64.DEFAULT)
                    pcmOut.write(decoded)
                }
                val pcmBytes = pcmOut.toByteArray()
                FileOutputStream(target).use { fos ->
                    fos.write(WavFileUtils.buildWavHeader(pcmBytes.size.toLong(), sampleRate))
                    fos.write(pcmBytes)
                }
                target
            }
            Result.success(outFile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun materializeCloudRecordingLocally(
        cloud: CloudRecording,
        localRepository: RecordingRepository,
        recordingsDir: File
    ): Result<Long> {
        return try {
            val existing = localRepository.getRecordingByCloudDocId(cloud.id)
            if (existing != null) {
                val file = File(existing.recording.audioFilePath)
                if (!file.exists() && cloud.audioChunkCount > 0L) {
                    val dl = downloadCloudAudioToFile(cloud.userId, cloud.id, recordingsDir)
                    dl.getOrNull()?.let { downloaded ->
                        localRepository.updateRecording(
                            existing.recording.copy(audioFilePath = downloaded.absolutePath)
                        )
                    }
                }
                return Result.success(existing.recording.id)
            }

            var audioPath = ""
            if (cloud.audioChunkCount > 0L) {
                val dl = downloadCloudAudioToFile(cloud.userId, cloud.id, recordingsDir)
                audioPath = dl.getOrNull()?.absolutePath.orEmpty()
            }

            val source = enumValues<CallAppSource>().firstOrNull { it.name == cloud.appSource }
                ?: CallAppSource.OTHER
            val status = enumValues<CaptionStatus>().firstOrNull { it.name == cloud.captionStatus }
                ?: CaptionStatus.COMPLETED

            val entity = CallRecordingEntity(
                title = cloud.title.ifBlank { "Cloud Call Recording" },
                appSource = source,
                audioFilePath = audioPath,
                mimeType = cloud.audioFormat.ifBlank { "audio/wav" },
                durationMs = cloud.durationMs,
                createdAt = cloud.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                languageDetected = cloud.languageDetected,
                summary = cloud.summary,
                captionStatus = status,
                syncStatus = SyncStatus.SYNCED,
                cloudDocId = cloud.id,
                ownerUid = cloud.userId
            )
            val newId = localRepository.createRecording(entity)
            val segEntities = cloud.captions.mapIndexed { idx, cap ->
                CaptionSegmentEntity(
                    recordingId = newId,
                    startMs = cap.startMs,
                    endMs = cap.endMs,
                    speaker = cap.speaker.ifBlank { "Speaker 1" },
                    text = cap.text,
                    translatedText = cap.translatedText,
                    sortOrder = idx
                )
            }
            if (segEntities.isNotEmpty()) {
                localRepository.replaceCaptions(newId, segEntities)
            }
            Result.success(newId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to materialize cloud recording locally", e)
            Result.failure(e)
        }
    }

    suspend fun deleteCloudRecording(userId: String, cloudDocId: String): Result<Unit> {
        if (cloudDocId.isBlank()) return Result.success(Unit)
        val path = "users/$userId/recordings/$cloudDocId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val docRef = db.collection("users").document(uid)
                .collection("recordings").document(cloudDocId)
            val chunks = docRef.collection("audioChunks").get().await()
            for (chunk in chunks.documents) {
                chunk.reference.delete().await()
            }
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private suspend fun postRecordingToWebhook(
        webhookUrl: String,
        userId: String,
        userEmail: String,
        cloudDocId: String,
        item: RecordingWithCaptions,
        audioFile: File
    ) = withContext(Dispatchers.IO) {
        val rec = item.recording
        val captionsArr = JSONArray()
        item.orderedSegments.forEach { seg ->
            captionsArr.put(
                JSONObject().apply {
                    put("startMs", seg.startMs)
                    put("endMs", seg.endMs)
                    put("speaker", seg.speaker)
                    put("text", seg.text)
                    put("translatedText", seg.translatedText)
                }
            )
        }

        val audioBase64 = if (audioFile.exists() && audioFile.length() in 1L..(12 * 1024 * 1024L)) {
            Base64.encodeToString(audioFile.readBytes(), Base64.NO_WRAP)
        } else {
            ""
        }

        val payload = JSONObject().apply {
            put("recordingId", cloudDocId)
            put("userId", userId)
            put("userEmail", userEmail)
            put("title", rec.title)
            put("appSource", rec.appSource.name)
            put("durationMs", rec.durationMs)
            put("createdAt", rec.createdAt)
            put("languageDetected", rec.languageDetected)
            put("summary", rec.summary)
            put("captions", captionsArr)
            put("audioMimeType", rec.mimeType)
            put("audioBase64", audioBase64)
        }

        val conn = (URL(webhookUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Website webhook returned HTTP $code")
            }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun syncPhotoToCloudAndWebsite(
        photo: PhotoItemEntity,
        photoRepository: PhotoRepository,
        webhookUrl: String
    ): Result<String> {
        var currentPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/photos"
        return try {
            val uid = requireUserId()
            val cloudDocId = photo.cloudDocId.ifBlank { "photo_${photo.id}_${photo.createdAt}" }
                .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                .take(120)

            photoRepository.updatePhoto(
                photo.copy(
                    syncStatus = SyncStatus.UPLOADING,
                    cloudDocId = cloudDocId,
                    syncError = null,
                    ownerUid = uid
                )
            )

            val file = File(photo.localFilePath)
            val imageB64 = PhotoUtils.encodeFileToSafeBase64(file)
            if (imageB64.isBlank()) {
                throw IllegalStateException("Picture file missing or unreadable.")
            }

            val docRef = db.collection("users").document(uid)
                .collection("photos").document(cloudDocId)
            currentPath = docRef.path

            val existingSnap = docRef.get().await()
            val safeTitle = photo.title.ifBlank { "Shared Picture" }.take(200)
            val safeCaption = photo.caption.take(1000)

            if (!existingSnap.exists()) {
                val createPayload = mapOf(
                    "userId" to uid,
                    "localId" to photo.id,
                    "title" to safeTitle,
                    "appSource" to photo.appSource.name,
                    "caption" to safeCaption,
                    "mimeType" to photo.mimeType.take(40),
                    "width" to photo.width.coerceIn(0, 10000).toLong(),
                    "height" to photo.height.coerceIn(0, 10000).toLong(),
                    "imageBase64" to imageB64.take(700_000),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            } else {
                val updatePayload = mapOf(
                    "title" to safeTitle,
                    "caption" to safeCaption,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            }

            val cleanWebhook = webhookUrl.trim()
            if (cleanWebhook.startsWith("https://") || cleanWebhook.startsWith("http://")) {
                postPhotoToWebhook(
                    webhookUrl = cleanWebhook,
                    userId = uid,
                    userEmail = auth.currentUser?.email.orEmpty(),
                    cloudDocId = cloudDocId,
                    photo = photo,
                    imageBase64 = imageB64
                )
            }

            photoRepository.updatePhoto(
                photo.copy(
                    syncStatus = SyncStatus.SYNCED,
                    cloudDocId = cloudDocId,
                    syncError = null,
                    ownerUid = uid
                )
            )
            Result.success(cloudDocId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, currentPath)
            photoRepository.updatePhoto(
                photo.copy(
                    syncStatus = SyncStatus.FAILED,
                    syncError = e.localizedMessage ?: "Picture upload failed — will retry when online"
                )
            )
            Result.failure(e)
        }
    }

    suspend fun deleteCloudPhoto(userId: String, cloudDocId: String): Result<Unit> {
        if (cloudDocId.isBlank()) return Result.success(Unit)
        val path = "users/$userId/photos/$cloudDocId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            db.collection("users").document(uid)
                .collection("photos").document(cloudDocId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private suspend fun postPhotoToWebhook(
        webhookUrl: String,
        userId: String,
        userEmail: String,
        cloudDocId: String,
        photo: PhotoItemEntity,
        imageBase64: String
    ) = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("type", "IMAGE")
            put("photoId", cloudDocId)
            put("userId", userId)
            put("userEmail", userEmail)
            put("title", photo.title)
            put("appSource", photo.appSource.name)
            put("caption", photo.caption)
            put("width", photo.width)
            put("height", photo.height)
            put("createdAt", photo.createdAt)
            put("imageMimeType", photo.mimeType)
            put("imageBase64", imageBase64)
        }

        val conn = (URL(webhookUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Website webhook returned HTTP $code")
            }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun publishLiveCallChunk(
        sessionId: String,
        appSource: CallAppSource,
        elapsedMs: Long,
        chunkSeq: Long,
        pcm8kBytes: ByteArray,
        latestCaption: String,
        webhookUrl: String
    ) {
        val uid = auth.currentUser?.uid ?: return
        if (pcm8kBytes.isEmpty()) return
        val path = "users/$uid/liveSessions/active"
        try {
            val b64 = Base64.encodeToString(pcm8kBytes, Base64.NO_WRAP).take(350_000)
            val docRef = db.collection("users").document(uid)
                .collection("liveSessions").document("active")
            val snap = docRef.get().await()
            val safeCaption = latestCaption.take(1000)
            val safeSessionId = sessionId.take(128)
            val safeElapsed = elapsedMs.coerceIn(0L, 86_400_000L)
            val safeSeq = chunkSeq.coerceIn(0L, 100_000L)

            if (!snap.exists()) {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "sessionId" to safeSessionId,
                        "appSource" to appSource.name,
                        "active" to true,
                        "elapsedMs" to safeElapsed,
                        "chunkSeq" to safeSeq,
                        "sampleRate" to WavFileUtils.CLOUD_SAMPLE_RATE.toLong(),
                        "latestPcmBase64" to b64,
                        "latestCaption" to safeCaption,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "sessionId" to safeSessionId,
                        "appSource" to appSource.name,
                        "active" to true,
                        "elapsedMs" to safeElapsed,
                        "chunkSeq" to safeSeq,
                        "sampleRate" to WavFileUtils.CLOUD_SAMPLE_RATE.toLong(),
                        "latestPcmBase64" to b64,
                        "latestCaption" to safeCaption,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val cleanWebhook = webhookUrl.trim()
            if (cleanWebhook.startsWith("https://") || cleanWebhook.startsWith("http://")) {
                postLiveChunkToWebhook(
                    webhookUrl = cleanWebhook,
                    userId = uid,
                    userEmail = auth.currentUser?.email.orEmpty(),
                    sessionId = safeSessionId,
                    appSource = appSource,
                    elapsedMs = safeElapsed,
                    chunkSeq = safeSeq,
                    pcmBase64 = b64,
                    latestCaption = safeCaption
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Live chunk stream skipped (may be offline): ${e.message}")
        }
    }

    suspend fun endLiveCallSession(
        sessionId: String,
        appSource: CallAppSource,
        finalDurationMs: Long
    ) {
        val uid = auth.currentUser?.uid ?: return
        try {
            val docRef = db.collection("users").document(uid)
                .collection("liveSessions").document("active")
            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(
                    mapOf(
                        "sessionId" to sessionId.take(128),
                        "appSource" to appSource.name,
                        "active" to false,
                        "elapsedMs" to finalDurationMs.coerceIn(0L, 86_400_000L),
                        "latestPcmBase64" to "",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Unable to mark live session ended: ${e.message}")
        }
    }

    private suspend fun postLiveChunkToWebhook(
        webhookUrl: String,
        userId: String,
        userEmail: String,
        sessionId: String,
        appSource: CallAppSource,
        elapsedMs: Long,
        chunkSeq: Long,
        pcmBase64: String,
        latestCaption: String
    ) = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("type", "LIVE_AUDIO_CHUNK")
            put("sessionId", sessionId)
            put("userId", userId)
            put("userEmail", userEmail)
            put("appSource", appSource.name)
            put("elapsedMs", elapsedMs)
            put("chunkSeq", chunkSeq)
            put("sampleRate", WavFileUtils.CLOUD_SAMPLE_RATE)
            put("pcmBase64", pcmBase64)
            put("latestCaption", latestCaption)
        }
        val conn = (URL(webhookUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8_000
            readTimeout = 10_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }
            conn.responseCode
        } finally {
            conn.disconnect()
        }
    }
}
