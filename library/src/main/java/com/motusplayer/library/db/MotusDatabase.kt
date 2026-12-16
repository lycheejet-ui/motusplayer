package com.motusplayer.library.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        SourceEntity::class,
        MediaEntity::class,
        FilePrefsEntity::class,
        FolderPrefsEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class MotusDatabase : RoomDatabase() {

    abstract fun mediaDao(): MediaDao
    abstract fun sourceDao(): SourceDao
    abstract fun prefsDao(): PrefsDao

    companion object {
        private const val NAME = "motus_v2.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media ADD COLUMN width INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media ADD COLUMN height INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media ADD COLUMN dateAdded INTEGER NOT NULL DEFAULT 0")
            }
        }

        @Volatile
        private var instance: MotusDatabase? = null

        fun get(context: Context): MotusDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MotusDatabase::class.java,
                    NAME
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
    }
}
