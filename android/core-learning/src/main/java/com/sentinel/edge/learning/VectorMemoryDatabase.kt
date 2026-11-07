package com.sentinel.edge.learning

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(entities = [BlockedEmbeddingEntity::class], version = 1, exportSchema = false)
@TypeConverters(VectorTypeConverters::class)
abstract class VectorMemoryDatabase : RoomDatabase() {

    abstract fun vectorMemoryDao(): VectorMemoryDao

    companion object {
        @Volatile
        private var INSTANCE: VectorMemoryDatabase? = null

        fun getInstance(context: Context): VectorMemoryDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    VectorMemoryDatabase::class.java,
                    "sentinel_vector_memory.db"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
