package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PhotoDao {
    @Query("SELECT * FROM shared_photos ORDER BY createdAt DESC")
    fun observeAllPhotos(): Flow<List<PhotoItemEntity>>

    @Query("SELECT * FROM shared_photos WHERE syncStatus IN ('PENDING_UPLOAD', 'FAILED')")
    suspend fun getPendingSyncPhotos(): List<PhotoItemEntity>

    @Query("SELECT * FROM shared_photos WHERE id = :id LIMIT 1")
    suspend fun getPhotoById(id: Long): PhotoItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPhoto(photo: PhotoItemEntity): Long

    @Update
    suspend fun updatePhoto(photo: PhotoItemEntity)

    @Query("DELETE FROM shared_photos WHERE id = :id")
    suspend fun deletePhotoById(id: Long)
}
