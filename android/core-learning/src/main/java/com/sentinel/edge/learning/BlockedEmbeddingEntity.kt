package com.sentinel.edge.learning

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * BlockedEmbeddingEntity
 * 
 * Room entity representing an on-device vector memory entry.
 * Stores 512-dimensional float feature embeddings without any cloud egress.
 */
@Entity(tableName = "blocked_embeddings")
data class BlockedEmbeddingEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    @ColumnInfo(name = "timestamp")
    val timestamp: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "vector", typeAffinity = ColumnInfo.BLOB)
    val vector: FloatArray,

    @ColumnInfo(name = "label")
    val label: String,

    @ColumnInfo(name = "source_package")
    val sourcePackage: String
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as BlockedEmbeddingEntity
        if (id != other.id) return false
        return vector.contentEquals(other.vector)
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + vector.contentHashCode()
        return result
    }
}

/**
 * High-performance binary serializer for 512-dim FloatArray to Room SQLite BLOB.
 * 512 floats * 4 bytes = 2048 bytes per vector record (ultra compact).
 */
class VectorTypeConverters {
    @TypeConverter
    fun fromFloatArray(array: FloatArray?): ByteArray? {
        if (array == null) return null
        val byteBuffer = ByteBuffer.allocate(array.size * 4).order(ByteOrder.nativeOrder())
        for (f in array) {
            byteBuffer.putFloat(f)
        }
        return byteBuffer.array()
    }

    @TypeConverter
    fun toFloatArray(bytes: ByteArray?): FloatArray? {
        if (bytes == null) return null
        val byteBuffer = ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder())
        val floatCount = bytes.size / 4
        val result = FloatArray(floatCount)
        for (i in 0 until floatCount) {
            result[i] = byteBuffer.float
        }
        return result
    }
}
