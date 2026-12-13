package com.example.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class PhotoRepository(context: Context) {
    private val dao = AppDatabase.getInstance(context).photoDao()

    val allPhotos: Flow<List<PhotoItemEntity>> = dao.observeAllPhotos()

    suspend fun getPendingSyncPhotos(): List<PhotoItemEntity> = dao.getPendingSyncPhotos()

    suspend fun getPhoto(id: Long): PhotoItemEntity? = dao.getPhotoById(id)

    suspend fun insertPhoto(photo: PhotoItemEntity): Long = dao.insertPhoto(photo)

    suspend fun updatePhoto(photo: PhotoItemEntity) = dao.updatePhoto(photo)

    suspend fun deletePhoto(photo: PhotoItemEntity) {
        withContext(Dispatchers.IO) {
            runCatching {
                if (photo.localFilePath.isNotBlank()) {
                    val file = File(photo.localFilePath)
                    if (file.exists()) file.delete()
                }
            }
        }
        dao.deletePhotoById(photo.id)
    }
}
