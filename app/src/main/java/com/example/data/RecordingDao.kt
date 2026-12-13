package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RecordingDao {
    @Transaction
    @Query("SELECT * FROM call_recordings ORDER BY createdAt DESC")
    fun observeAllRecordingsWithCaptions(): Flow<List<RecordingWithCaptions>>

    @Transaction
    @Query("SELECT * FROM call_recordings WHERE id = :id")
    fun observeRecordingById(id: Long): Flow<RecordingWithCaptions?>

    @Transaction
    @Query("SELECT * FROM call_recordings WHERE id = :id")
    suspend fun getRecordingById(id: Long): RecordingWithCaptions?

    @Transaction
    @Query("SELECT * FROM call_recordings WHERE syncStatus IN ('PENDING_UPLOAD', 'FAILED') AND captionStatus IN ('COMPLETED', 'FAILED')")
    suspend fun getPendingSyncRecordings(): List<RecordingWithCaptions>

    @Transaction
    @Query("SELECT * FROM call_recordings WHERE captionStatus = 'PROCESSING' AND createdAt < :olderThanMs")
    suspend fun getStuckProcessingRecordings(olderThanMs: Long): List<RecordingWithCaptions>

    @Transaction
    @Query("SELECT * FROM call_recordings WHERE cloudDocId = :cloudDocId LIMIT 1")
    suspend fun getRecordingByCloudDocId(cloudDocId: String): RecordingWithCaptions?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecording(recording: CallRecordingEntity): Long

    @Update
    suspend fun updateRecording(recording: CallRecordingEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSegments(segments: List<CaptionSegmentEntity>)

    @Query("DELETE FROM caption_segments WHERE recordingId = :recordingId")
    suspend fun deleteSegmentsForRecording(recordingId: Long)

    @Query("DELETE FROM call_recordings WHERE id = :id")
    suspend fun deleteRecordingById(id: Long)
}
