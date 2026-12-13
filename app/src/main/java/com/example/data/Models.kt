package com.example.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

enum class CallAppSource(val displayLabel: String) {
    WHATSAPP("WhatsApp"),
    IMO("imo"),
    VOICE_NOTE("Voice Note"),
    OTHER("Audio")
}

enum class CaptureMode(val displayLabel: String, val helperText: String) {
    MIC_SPEAKER(
        displayLabel = "Mic + Speaker",
        helperText = "সব ফোনে কাজ করে — কল স্পিকারফোনে রাখলে দুই পাশের কথাই পরিষ্কার রেকর্ড হবে"
    ),
    MIC_AND_INTERNAL(
        displayLabel = "Mic + System Audio",
        helperText = "Android 10+ ডিভাইসে ফোনের ভেতরের অডিও ও মাইক্রোফোন একসাথে ক্যাপচার করে"
    )
}

enum class CaptionLanguage(val displayLabel: String, val aiDirective: String) {
    BENGALI(
        displayLabel = "বাংলা (Bengali)",
        aiDirective = "Write captions in natural Bengali script (বাংলা). If someone speaks English words, transcribe them cleanly or keep commonly used terms naturally."
    ),
    ENGLISH(
        displayLabel = "English",
        aiDirective = "Write captions in clear, natural English. Translate any Bengali or Banglish speech accurately into English."
    ),
    BILINGUAL(
        displayLabel = "বাংলা + English (Dual)",
        aiDirective = "Write the spoken caption in its original spoken language (Bengali script for Bengali, English for English) and provide a natural translation in the 'translation' field (English translation for Bengali speech, Bengali translation for English speech)."
    )
}

enum class CaptionStatus {
    RECORDING,
    PROCESSING,
    COMPLETED,
    FAILED
}

enum class SyncStatus(val displayLabel: String) {
    PENDING_UPLOAD("অফলাইন কিউ — অনলাইনে পাঠানো হবে"),
    UPLOADING("ওয়েবসাইটে পাঠানো হচ্ছে…"),
    SYNCED("ক্লাউড ও ওয়েবসাইটে সিঙ্কড"),
    FAILED("আপলোড ব্যর্থ — পুনরায় চেষ্টা হবে")
}

@Entity(tableName = "call_recordings")
data class CallRecordingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val appSource: CallAppSource,
    val audioFilePath: String,
    val mimeType: String = "audio/wav",
    val durationMs: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val languageDetected: String = "",
    val summary: String = "",
    val captionStatus: CaptionStatus = CaptionStatus.PROCESSING,
    val errorMessage: String? = null,
    val syncStatus: SyncStatus = SyncStatus.PENDING_UPLOAD,
    val cloudDocId: String = "",
    val syncError: String? = null,
    val ownerUid: String = ""
)

@Entity(
    tableName = "caption_segments",
    foreignKeys = [
        ForeignKey(
            entity = CallRecordingEntity::class,
            parentColumns = ["id"],
            childColumns = ["recordingId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("recordingId")]
)
data class CaptionSegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recordingId: Long,
    val startMs: Long,
    val endMs: Long,
    val speaker: String,
    val text: String,
    val translatedText: String = "",
    val sortOrder: Int = 0
)

data class RecordingWithCaptions(
    @Embedded val recording: CallRecordingEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "recordingId"
    )
    val segments: List<CaptionSegmentEntity>
) {
    val orderedSegments: List<CaptionSegmentEntity>
        get() = segments.sortedBy { it.sortOrder }
}

data class LiveCaptionLine(
    val id: Long,
    val timestampLabel: String,
    val text: String
)

@Entity(tableName = "shared_photos")
data class PhotoItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val appSource: CallAppSource = CallAppSource.OTHER,
    val localFilePath: String,
    val mimeType: String = "image/jpeg",
    val width: Int = 0,
    val height: Int = 0,
    val caption: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val syncStatus: SyncStatus = SyncStatus.PENDING_UPLOAD,
    val cloudDocId: String = "",
    val syncError: String? = null,
    val ownerUid: String = ""
)

