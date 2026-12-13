package com.example.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class RecordingRepository(private val context: Context) {
    private val dao = AppDatabase.getInstance(context).recordingDao()

    val allRecordings: Flow<List<RecordingWithCaptions>> = dao.observeAllRecordingsWithCaptions()

    fun observeRecording(id: Long): Flow<RecordingWithCaptions?> = dao.observeRecordingById(id)

    suspend fun getRecording(id: Long): RecordingWithCaptions? = dao.getRecordingById(id)

    suspend fun getPendingSyncRecordings(): List<RecordingWithCaptions> = dao.getPendingSyncRecordings()

    suspend fun recoverStuckProcessingRecordings(olderThanMs: Long = System.currentTimeMillis() - 120_000L) {
        val stuck = dao.getStuckProcessingRecordings(olderThanMs)
        for (item in stuck) {
            dao.updateRecording(
                item.recording.copy(
                    captionStatus = CaptionStatus.FAILED,
                    syncStatus = SyncStatus.PENDING_UPLOAD,
                    errorMessage = "Interrupted while app was closed — retrying automatically."
                )
            )
        }
    }

    suspend fun getRecordingByCloudDocId(cloudDocId: String): RecordingWithCaptions? =
        dao.getRecordingByCloudDocId(cloudDocId)

    suspend fun createRecording(recording: CallRecordingEntity): Long =
        dao.insertRecording(recording)

    suspend fun updateRecording(recording: CallRecordingEntity) =
        dao.updateRecording(recording)

    suspend fun replaceCaptions(recordingId: Long, segments: List<CaptionSegmentEntity>) {
        dao.deleteSegmentsForRecording(recordingId)
        dao.insertSegments(segments)
    }

    suspend fun deleteRecording(recording: CallRecordingEntity) {
        withContext(Dispatchers.IO) {
            runCatching {
                if (recording.audioFilePath.isNotBlank()) {
                    val file = File(recording.audioFilePath)
                    if (file.exists()) file.delete()
                }
            }
        }
        dao.deleteRecordingById(recording.id)
    }

    fun formatPlainTranscript(item: RecordingWithCaptions): String {
        val builder = StringBuilder()
        builder.appendLine(item.recording.title)
        builder.appendLine("Source: ${item.recording.appSource.displayLabel}")
        if (item.recording.languageDetected.isNotBlank()) {
            builder.appendLine("Language: ${item.recording.languageDetected}")
        }
        if (item.recording.summary.isNotBlank()) {
            builder.appendLine()
            builder.appendLine("Summary: ${item.recording.summary}")
        }
        builder.appendLine()
        item.orderedSegments.forEach { seg ->
            val ts = formatMs(seg.startMs)
            builder.appendLine("[$ts] ${seg.speaker}: ${seg.text}")
            if (seg.translatedText.isNotBlank()) {
                builder.appendLine("       ↳ ${seg.translatedText}")
            }
        }
        return builder.toString().trim()
    }

    fun formatSrtSubtitles(item: RecordingWithCaptions): String {
        val builder = StringBuilder()
        item.orderedSegments.forEachIndexed { index, seg ->
            builder.appendLine(index + 1)
            val start = formatSrtTimestamp(seg.startMs)
            val end = formatSrtTimestamp(maxOf(seg.endMs, seg.startMs + 1000L))
            builder.appendLine("$start --> $end")
            builder.appendLine("${seg.speaker}: ${seg.text}")
            if (seg.translatedText.isNotBlank()) {
                builder.appendLine(seg.translatedText)
            }
            builder.appendLine()
        }
        return builder.toString().trim()
    }

    companion object {
        fun formatMs(ms: Long): String {
            val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
            val minutes = totalSeconds / 60L
            val seconds = totalSeconds % 60L
            return String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }

        private fun formatSrtTimestamp(ms: Long): String {
            val clamped = ms.coerceAtLeast(0L)
            val hours = clamped / 3_600_000L
            val minutes = (clamped % 3_600_000L) / 60_000L
            val seconds = (clamped % 60_000L) / 1000L
            val millis = clamped % 1000L
            return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
        }
    }
}
