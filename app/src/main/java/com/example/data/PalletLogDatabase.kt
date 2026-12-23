package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ScanRecordEntity::class],
    version = 1,
    exportSchema = false
)
abstract class PalletLogDatabase : RoomDatabase() {
    abstract fun scanRecordDao(): ScanRecordDao

    companion object {
        @Volatile
        private var INSTANCE: PalletLogDatabase? = null

        fun getInstance(context: Context): PalletLogDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    PalletLogDatabase::class.java,
                    "palletlog_database"
                ).build()
                INSTANCE = instance
                instance
            }
        }
    }
}
