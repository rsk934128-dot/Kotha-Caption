package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

data class PreparedPhotoFile(
    val file: File,
    val title: String,
    val width: Int,
    val height: Int,
    val mimeType: String = "image/jpeg"
)

object PhotoUtils {
    private const val MAX_DIMENSION = 1280
    private const val MAX_BASE64_LENGTH = 650_000

    suspend fun importAndCompressUri(
        context: Context,
        uri: Uri,
        fallbackTitle: String = "Shared Picture"
    ): PreparedPhotoFile = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val displayName = resolveName(context, uri)
            ?.substringBeforeLast('.')
            ?.ifBlank { null }
            ?: fallbackTitle

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        } ?: throw IllegalStateException("Could not open selected image.")

        val sampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, MAX_DIMENSION)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: throw IllegalStateException("Unsupported or unreadable image format.")

        val scaled = scaleDownIfNeeded(decoded, MAX_DIMENSION)
        if (scaled !== decoded) decoded.recycle()

        val photosDir = File(context.filesDir, "photos").apply { mkdirs() }
        val outFile = File(photosDir, "photo_${System.currentTimeMillis()}_${(100..999).random()}.jpg")
        FileOutputStream(outFile).use { fos ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, fos)
        }
        val finalW = scaled.width
        val finalH = scaled.height
        scaled.recycle()

        PreparedPhotoFile(
            file = outFile,
            title = displayName.take(180),
            width = finalW,
            height = finalH
        )
    }

    suspend fun encodeFileToSafeBase64(file: File): String = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext ""
        val rawBytes = file.readBytes()
        val directB64 = Base64.encodeToString(rawBytes, Base64.NO_WRAP)
        if (directB64.length <= MAX_BASE64_LENGTH) {
            return@withContext directB64
        }

        // Re-compress progressively if image is still above Firestore doc budget
        val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: return@withContext directB64.take(MAX_BASE64_LENGTH)
        try {
            var working = scaleDownIfNeeded(bmp, 960)
            for (quality in listOf(72, 58, 44, 32)) {
                val baos = ByteArrayOutputStream()
                working.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                if (b64.length <= MAX_BASE64_LENGTH) {
                    if (working !== bmp) working.recycle()
                    return@withContext b64
                }
            }
            if (working !== bmp) working.recycle()
            val small = scaleDownIfNeeded(bmp, 640)
            val baos = ByteArrayOutputStream()
            small.compress(Bitmap.CompressFormat.JPEG, 40, baos)
            if (small !== bmp) small.recycle()
            Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP).take(MAX_BASE64_LENGTH)
        } finally {
            bmp.recycle()
        }
    }

    private fun calculateInSampleSize(srcW: Int, srcH: Int, maxDim: Int): Int {
        var inSampleSize = 1
        if (srcW > maxDim || srcH > maxDim) {
            val halfW = srcW / 2
            val halfH = srcH / 2
            while ((halfW / inSampleSize) >= maxDim && (halfH / inSampleSize) >= maxDim) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = minOf(maxDim.toFloat() / w.toFloat(), maxDim.toFloat() / h.toFloat())
        val targetW = (w * ratio).toInt().coerceAtLeast(1)
        val targetH = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun resolveName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull()
    }
}
