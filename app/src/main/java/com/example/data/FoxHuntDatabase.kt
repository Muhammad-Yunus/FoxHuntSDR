package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        MissionEntity::class,
        BearingEntity::class,
        BreadcrumbEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class FoxHuntDatabase : RoomDatabase() {
    abstract fun missionDao(): MissionDao
    abstract fun bearingDao(): BearingDao
    abstract fun breadcrumbDao(): BreadcrumbDao

    companion object {
        @Volatile
        private var INSTANCE: FoxHuntDatabase? = null

        fun getInstance(context: Context): FoxHuntDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FoxHuntDatabase::class.java,
                    "foxhunt_sdr.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
