package com.example.cloud

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserAccountProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val webhookUrl: String = "",
    val autoSyncEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudCaptionItem(
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val speaker: String = "",
    val text: String = "",
    val translatedText: String = ""
)

@Keep
@IgnoreExtraProperties
data class CloudRecording(
    @DocumentId val id: String = "",
    val userId: String = "",
    val localId: Long = 0L,
    val title: String = "",
    val appSource: String = "OTHER",
    val durationMs: Long = 0L,
    val languageDetected: String = "",
    val summary: String = "",
    val captionStatus: String = "COMPLETED",
    val audioFormat: String = "audio/wav",
    val audioChunkCount: Long = 0L,
    val captions: List<CloudCaptionItem> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudAudioChunk(
    @DocumentId val id: String = "",
    val userId: String = "",
    val recordingId: String = "",
    val chunkIndex: Long = 0L,
    val totalChunks: Long = 1L,
    val sampleRate: Long = 8000L,
    val pcmBase64: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudPhoto(
    @DocumentId val id: String = "",
    val userId: String = "",
    val localId: Long = 0L,
    val title: String = "",
    val appSource: String = "OTHER",
    val caption: String = "",
    val mimeType: String = "image/jpeg",
    val width: Long = 0L,
    val height: Long = 0L,
    val imageBase64: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudLiveSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sessionId: String = "",
    val appSource: String = "WHATSAPP",
    val active: Boolean = false,
    val elapsedMs: Long = 0L,
    val chunkSeq: Long = 0L,
    val sampleRate: Long = 8000L,
    val latestPcmBase64: String = "",
    val latestCaption: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)


