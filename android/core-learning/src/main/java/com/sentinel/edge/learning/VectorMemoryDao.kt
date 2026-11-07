package com.sentinel.edge.learning

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VectorMemoryDao {

    @Query("SELECT * FROM blocked_embeddings ORDER BY timestamp DESC")
    suspend fun getAllEmbeddings(): List<BlockedEmbeddingEntity>

    @Query("SELECT * FROM blocked_embeddings ORDER BY timestamp DESC")
    fun observeAllEmbeddings(): Flow<List<BlockedEmbeddingEntity>>

    @Query("SELECT * FROM blocked_embeddings WHERE id = :id LIMIT 1")
    suspend fun getEmbeddingById(id: Long): BlockedEmbeddingEntity?

    @Query("SELECT COUNT(*) FROM blocked_embeddings")
    suspend fun getCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: BlockedEmbeddingEntity): Long

    @Delete
    suspend fun delete(entity: BlockedEmbeddingEntity)

    @Query("DELETE FROM blocked_embeddings WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM blocked_embeddings")
    suspend fun clearAll()
}
