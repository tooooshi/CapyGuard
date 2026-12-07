package com.sentinel.edge.learning

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

/**
 * VectorStoreRepository
 * 
 * Provides an on-device vector memory store and k-NN cosine similarity search service.
 * Enables zero-backpropagation incremental learning at the edge.
 * 
 * Mathematical Foundation:
 *   Cosine Similarity(A, B) = (A · B) / (||A|| * ||B||)
 * 
 * When vectors are normalized (||A|| = ||B|| = 1.0), this reduces to the inner product:
 *   Cosine Similarity(A, B) = sum(A[i] * B[i])
 */
class VectorStoreRepository(
    private val dao: VectorMemoryDao
) {
    companion object {
        private const val TAG = "VectorStoreRepository"
        const val DEFAULT_SIMILARITY_THRESHOLD = 0.88f
        const val SAFE_SIMILARITY_THRESHOLD = 0.88f
        const val DUPLICATE_SAFE_THRESHOLD = 0.96f
        const val CONFLICT_REMOVAL_THRESHOLD = 0.80f
        const val LABEL_USER_FLAGGED_NSFW = "USER_FLAGGED_NSFW"
        const val LABEL_USER_CONFIRMED_NSFW = "USER_CONFIRMED_NSFW"
        const val LABEL_USER_CONFIRMED_SAFE = "USER_CONFIRMED_SAFE"

        @Volatile
        private var instance: VectorStoreRepository? = null

        fun isSafeLabel(label: String): Boolean = label == LABEL_USER_CONFIRMED_SAFE

        fun create(context: Context): VectorStoreRepository {
            instance?.let { return it }
            return synchronized(this) {
                instance ?: VectorStoreRepository(
                    VectorMemoryDatabase.getInstance(context.applicationContext).vectorMemoryDao()
                ).also { instance = it }
            }
        }
    }

    /**
     * In-memory cache of normalized vectors to eliminate DB query latency
     * during real-time 1-2 FPS screen inspection.
     */
    private val cachedVectors = ArrayList<CachedVector>()

    @Volatile
    private var isCacheLoaded = false

    suspend fun warmUpCache() = withContext(Dispatchers.IO) {
        val entities = dao.getAllEmbeddings()
        synchronized(this@VectorStoreRepository) {
            cachedVectors.clear()
            for (entity in entities) {
                val normalized = normalizeCopy(entity.vector) ?: entity.vector
                cachedVectors.add(
                    CachedVector(
                        id = entity.id,
                        timestamp = entity.timestamp,
                        vector = normalized,
                        label = entity.label,
                        sourcePackage = entity.sourcePackage
                    )
                )
            }
            isCacheLoaded = true
            Log.i(TAG, "Vector memory cache loaded: ${cachedVectors.size} entries.")
        }
    }

    suspend fun ensureCacheWarmedUp() {
        if (!isCacheLoaded) {
            warmUpCache()
        }
    }

    fun observeAllEmbeddings(): Flow<List<BlockedEmbeddingEntity>> = dao.observeAllEmbeddings()

    suspend fun getCount(): Int = withContext(Dispatchers.IO) {
        dao.getCount()
    }

    /**
     * Performs a fast on-device k-NN similarity search across stored NSFW embeddings.
     */
    @Synchronized
    fun findClosestMatch(queryVector: FloatArray): NearestNeighborResult? =
        findClosestMatchByPolarity(queryVector, matchSafe = false)

    /**
     * Performs a fast on-device k-NN similarity search across stored user-confirmed SAFE embeddings.
     */
    @Synchronized
    fun findClosestSafeMatch(queryVector: FloatArray): NearestNeighborResult? =
        findClosestMatchByPolarity(queryVector, matchSafe = true)

    private fun findClosestMatchByPolarity(
        queryVector: FloatArray,
        matchSafe: Boolean
    ): NearestNeighborResult? {
        if (cachedVectors.isEmpty()) return null

        val queryMagnitude = computeMagnitude(queryVector)
        if (queryMagnitude <= 1e-6f) return null

        var maxSimilarity = -1.0f
        var bestMatch: CachedVector? = null

        for (candidate in cachedVectors) {
            if (isSafeLabel(candidate.label) != matchSafe) continue
            val similarity = computeCosineSimilarity(queryVector, queryMagnitude, candidate.vector)
            if (similarity > maxSimilarity) {
                maxSimilarity = similarity
                bestMatch = candidate
            }
        }

        return bestMatch?.let {
            NearestNeighborResult(
                entityId = it.id,
                similarity = maxSimilarity,
                label = it.label,
                sourcePackage = it.sourcePackage,
                timestamp = it.timestamp
            )
        }
    }

    /**
     * Checks if the live query vector matches any stored NSFW embedding
     * above the decision threshold (0.88).
     */
    fun isKnownNsfwMatch(queryVector: FloatArray, threshold: Float = DEFAULT_SIMILARITY_THRESHOLD): MemoryMatchDecision {
        val match = findClosestMatch(queryVector) ?: return MemoryMatchDecision(isMatch = false)
        return MemoryMatchDecision(
            isMatch = match.similarity >= threshold,
            bestSimilarity = match.similarity,
            matchedEntityId = match.entityId,
            matchedLabel = match.label
        )
    }

    /**
     * Checks if the live query vector matches any stored user-confirmed SAFE embedding
     * above [threshold] so repeated false positives can be skipped automatically.
     */
    fun isKnownSafeMatch(queryVector: FloatArray, threshold: Float = SAFE_SIMILARITY_THRESHOLD): MemoryMatchDecision {
        val match = findClosestSafeMatch(queryVector) ?: return MemoryMatchDecision(isMatch = false)
        return MemoryMatchDecision(
            isMatch = match.similarity >= threshold,
            bestSimilarity = match.similarity,
            matchedEntityId = match.entityId,
            matchedLabel = match.label
        )
    }

    /**
     * Trains on-device vector memory that a blocked visual frame is SAFE ("Not NSFW"):
     * removes any conflicting NSFW patterns and persists a normalized [LABEL_USER_CONFIRMED_SAFE]
     * vector (deduplicating near-identical safe memories above [DUPLICATE_SAFE_THRESHOLD]).
     */
    suspend fun learnFalsePositiveSafe(
        vector: FloatArray,
        sourcePackage: String = "unknown",
        conflictThreshold: Float = CONFLICT_REMOVAL_THRESHOLD
    ): SafeLearningResult = withContext(Dispatchers.IO) {
        val normalized = normalizeCopy(vector)
            ?: return@withContext SafeLearningResult(
                message = "Cannot train safe pattern from an empty visual embedding."
            )

        ensureCacheWarmedUp()
        val removedNsfwIds = removeMatchingVectorsByPolarity(
            normalizedQuery = normalized,
            matchSafe = false,
            minSimilarityThreshold = conflictThreshold
        )

        val existingSafe = synchronized(this@VectorStoreRepository) {
            findClosestMatchByPolarity(normalized, matchSafe = true)
        }
        if (existingSafe != null && existingSafe.similarity >= DUPLICATE_SAFE_THRESHOLD) {
            val clearedNote = if (removedNsfwIds.isNotEmpty()) {
                " Cleared ${removedNsfwIds.size} conflicting NSFW pattern(s)."
            } else {
                ""
            }
            return@withContext SafeLearningResult(
                savedEntityId = existingSafe.entityId,
                removedNsfwIds = removedNsfwIds,
                alreadyLearned = true,
                message = "Safe pattern already learned (#${existingSafe.entityId}).$clearedNote"
            )
        }

        val entity = BlockedEmbeddingEntity(
            vector = normalized,
            label = LABEL_USER_CONFIRMED_SAFE,
            sourcePackage = sourcePackage,
            timestamp = System.currentTimeMillis()
        )
        val generatedId = dao.insert(entity)

        synchronized(this@VectorStoreRepository) {
            cachedVectors.add(
                CachedVector(
                    id = generatedId,
                    timestamp = entity.timestamp,
                    vector = entity.vector,
                    label = entity.label,
                    sourcePackage = entity.sourcePackage
                )
            )
        }
        val clearedNote = if (removedNsfwIds.isNotEmpty()) {
            " (Cleared ${removedNsfwIds.size} conflicting NSFW pattern(s).)"
        } else {
            ""
        }
        Log.i(TAG, "Trained SAFE pattern ID: $generatedId, Total: ${cachedVectors.size}")
        SafeLearningResult(
            savedEntityId = generatedId,
            removedNsfwIds = removedNsfwIds,
            alreadyLearned = false,
            message = "Trained Safe pattern #$generatedId for future inspections.$clearedNote"
        )
    }

    /**
     * Ingests a confirmed NSFW embedding into the local index, clearing any conflicting
     * [LABEL_USER_CONFIRMED_SAFE] entries first.
     */
    suspend fun ingestConfirmedNsfw(
        vector: FloatArray,
        label: String = LABEL_USER_FLAGGED_NSFW,
        sourcePackage: String = "unknown"
    ): Long = withContext(Dispatchers.IO) {
        ensureCacheWarmedUp()
        val storedVector = normalizeCopy(vector) ?: vector.clone()
        removeMatchingVectorsByPolarity(
            normalizedQuery = storedVector,
            matchSafe = true,
            minSimilarityThreshold = CONFLICT_REMOVAL_THRESHOLD
        )

        val entity = BlockedEmbeddingEntity(
            vector = storedVector,
            label = label,
            sourcePackage = sourcePackage,
            timestamp = System.currentTimeMillis()
        )
        val generatedId = dao.insert(entity)

        synchronized(this@VectorStoreRepository) {
            cachedVectors.add(
                CachedVector(
                    id = generatedId,
                    timestamp = entity.timestamp,
                    vector = entity.vector,
                    label = entity.label,
                    sourcePackage = entity.sourcePackage
                )
            )
        }
        Log.i(TAG, "Ingested new vector embedding ID: $generatedId, Total: ${cachedVectors.size}")
        generatedId
    }

    /**
     * Removes the closest matching NSFW embedding when user reports a false positive ("Not NSFW").
     * Finds the nearest NSFW neighbor vector in the database; if similarity >= minSimilarityThreshold (e.g. 0.80),
     * it purges it from the Room SQLite table and active memory cache.
     */
    suspend fun removeClosestMatchingEmbedding(
        queryVector: FloatArray,
        minSimilarityThreshold: Float = CONFLICT_REMOVAL_THRESHOLD
    ): RemovalResult = withContext(Dispatchers.IO) {
        ensureCacheWarmedUp()
        val match = findClosestMatch(queryVector)
        if (match == null || match.similarity < minSimilarityThreshold) {
            Log.w(TAG, "False positive reported, but no matching vector found above threshold ($minSimilarityThreshold)")
            return@withContext RemovalResult(
                isRemoved = false,
                message = "No close embedding matched the reported false positive (Max similarity: ${match?.similarity ?: 0f})"
            )
        }

        // Delete from database
        dao.deleteById(match.entityId)

        // Remove from in-memory cache
        synchronized(this@VectorStoreRepository) {
            cachedVectors.removeAll { it.id == match.entityId }
        }

        Log.i(TAG, "Removed false-positive embedding ID ${match.entityId} (Similarity was ${match.similarity})")
        RemovalResult(
            isRemoved = true,
            removedEntityId = match.entityId,
            similarity = match.similarity,
            label = match.label,
            message = "Removed matching pattern (ID #${match.entityId}, similarity ${"%.3f".format(match.similarity)})"
        )
    }

    /**
     * Directly deletes an embedding by its Primary Key ID.
     */
    suspend fun deleteById(entityId: Long) = withContext(Dispatchers.IO) {
        dao.deleteById(entityId)
        synchronized(this@VectorStoreRepository) {
            cachedVectors.removeAll { it.id == entityId }
        }
    }

    /**
     * Clears all learned vector memories.
     */
    suspend fun clearAll() = withContext(Dispatchers.IO) {
        dao.clearAll()
        synchronized(this@VectorStoreRepository) {
            cachedVectors.clear()
            isCacheLoaded = true
        }
    }

    private suspend fun removeMatchingVectorsByPolarity(
        normalizedQuery: FloatArray,
        matchSafe: Boolean,
        minSimilarityThreshold: Float
    ): List<Long> {
        val matchingIds = synchronized(this@VectorStoreRepository) {
            val queryMag = computeMagnitude(normalizedQuery)
            if (queryMag <= 1e-6f) {
                emptyList()
            } else {
                cachedVectors.filter { candidate ->
                    isSafeLabel(candidate.label) == matchSafe &&
                        computeCosineSimilarity(normalizedQuery, queryMag, candidate.vector) >= minSimilarityThreshold
                }.map { it.id }
            }
        }
        if (matchingIds.isEmpty()) return emptyList()
        for (id in matchingIds) {
            dao.deleteById(id)
        }
        synchronized(this@VectorStoreRepository) {
            val idSet = matchingIds.toHashSet()
            cachedVectors.removeAll { it.id in idSet }
        }
        return matchingIds
    }

    private fun normalizeCopy(vector: FloatArray): FloatArray? {
        if (vector.isEmpty()) return null
        val mag = computeMagnitude(vector)
        if (mag <= 1e-6f) return null
        val copy = FloatArray(vector.size)
        for (i in vector.indices) {
            copy[i] = vector[i] / mag
        }
        return copy
    }

    // --- Vector Math Utilities ---

    private fun computeMagnitude(vector: FloatArray): Float {
        var sumSquares = 0.0
        for (v in vector) {
            sumSquares += (v * v).toDouble()
        }
        return sqrt(sumSquares).toFloat()
    }

    /**
     * High-performance 4-way unrolled dot product optimized for ARM NEON SIMD auto-vectorization.
     * Pre-normalized vectors bypass sqrt calculations to evaluate in under 0.3ms.
     */
    private fun computeCosineSimilarity(
        vectorA: FloatArray,
        magnitudeA: Float,
        vectorB: FloatArray
    ): Float {
        val size = minOf(vectorA.size, vectorB.size)
        var sum0 = 0.0
        var sum1 = 0.0
        var sum2 = 0.0
        var sum3 = 0.0

        var i = 0
        val unrolledLimit = size - 3
        while (i < unrolledLimit) {
            sum0 += vectorA[i].toDouble() * vectorB[i].toDouble()
            sum1 += vectorA[i + 1].toDouble() * vectorB[i + 1].toDouble()
            sum2 += vectorA[i + 2].toDouble() * vectorB[i + 2].toDouble()
            sum3 += vectorA[i + 3].toDouble() * vectorB[i + 3].toDouble()
            i += 4
        }
        var dotProduct = sum0 + sum1 + sum2 + sum3
        while (i < size) {
            dotProduct += vectorA[i].toDouble() * vectorB[i].toDouble()
            i++
        }

        // Fast path: When vectors are pre-normalized unit vectors (mag ~ 1.0), dot product is cosine similarity
        if (magnitudeA in 0.999f..1.001f) {
            return dotProduct.toFloat().coerceIn(-1.0f, 1.0f)
        }

        var sumSquaresB = 0.0
        for (v in vectorB) {
            sumSquaresB += (v * v).toDouble()
        }
        val magnitudeB = sqrt(sumSquaresB).toFloat()
        if (magnitudeA <= 1e-6f || magnitudeB <= 1e-6f) return 0.0f

        val similarity = (dotProduct / (magnitudeA.toDouble() * magnitudeB.toDouble())).toFloat()
        return similarity.coerceIn(-1.0f, 1.0f)
    }
}

private data class CachedVector(
    val id: Long,
    val timestamp: Long,
    val vector: FloatArray,
    val label: String,
    val sourcePackage: String
)

data class NearestNeighborResult(
    val entityId: Long,
    val similarity: Float,
    val label: String,
    val sourcePackage: String,
    val timestamp: Long
)

data class MemoryMatchDecision(
    val isMatch: Boolean,
    val bestSimilarity: Float = 0.0f,
    val matchedEntityId: Long? = null,
    val matchedLabel: String? = null
)

data class RemovalResult(
    val isRemoved: Boolean,
    val removedEntityId: Long? = null,
    val similarity: Float = 0.0f,
    val label: String? = null,
    val message: String
)

data class SafeLearningResult(
    val savedEntityId: Long? = null,
    val removedNsfwIds: List<Long> = emptyList(),
    val alreadyLearned: Boolean = false,
    val message: String
)
