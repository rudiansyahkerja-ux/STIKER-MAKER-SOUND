package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [StickerPackEntity::class, StickerItemEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class SuaraStikerDatabase : RoomDatabase() {
    abstract fun stickerDao(): StickerDao

    companion object {
        @Volatile
        private var INSTANCE: SuaraStikerDatabase? = null

        fun getInstance(context: Context): SuaraStikerDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SuaraStikerDatabase::class.java,
                    "suarastiker.db",
                ).build().also { INSTANCE = it }
            }
        }
    }
}
