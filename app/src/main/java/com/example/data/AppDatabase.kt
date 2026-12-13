package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class AppTypeConverters {
    @TypeConverter
    fun fromCallAppSource(value: CallAppSource): String = value.name

    @TypeConverter
    fun toCallAppSource(value: String): CallAppSource =
        runCatching { CallAppSource.valueOf(value) }.getOrDefault(CallAppSource.OTHER)

    @TypeConverter
    fun fromCaptionStatus(value: CaptionStatus): String = value.name

    @TypeConverter
    fun toCaptionStatus(value: String): CaptionStatus =
        runCatching { CaptionStatus.valueOf(value) }.getOrDefault(CaptionStatus.PROCESSING)

    @TypeConverter
    fun fromSyncStatus(value: SyncStatus): String = value.name

    @TypeConverter
    fun toSyncStatus(value: String): SyncStatus =
        runCatching { SyncStatus.valueOf(value) }.getOrDefault(SyncStatus.PENDING_UPLOAD)
}

@Database(
    entities = [CallRecordingEntity::class, CaptionSegmentEntity::class, PhotoItemEntity::class],
    version = 3,
    exportSchema = false
)
@TypeConverters(AppTypeConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun recordingDao(): RecordingDao
    abstract fun photoDao(): PhotoDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE call_recordings ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'PENDING_UPLOAD'")
                db.execSQL("ALTER TABLE call_recordings ADD COLUMN cloudDocId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE call_recordings ADD COLUMN syncError TEXT")
                db.execSQL("ALTER TABLE call_recordings ADD COLUMN ownerUid TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS shared_photos (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        appSource TEXT NOT NULL DEFAULT 'OTHER',
                        localFilePath TEXT NOT NULL,
                        mimeType TEXT NOT NULL DEFAULT 'image/jpeg',
                        width INTEGER NOT NULL DEFAULT 0,
                        height INTEGER NOT NULL DEFAULT 0,
                        caption TEXT NOT NULL DEFAULT '',
                        createdAt INTEGER NOT NULL,
                        syncStatus TEXT NOT NULL DEFAULT 'PENDING_UPLOAD',
                        cloudDocId TEXT NOT NULL DEFAULT '',
                        syncError TEXT,
                        ownerUid TEXT NOT NULL DEFAULT ''
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "kotha_caption_db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .fallbackToDestructiveMigrationOnDowngrade(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
