package com.sentinel.edge.learning

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class VectorStoreRepositoryTest {

    private class FakeVectorMemoryDao : VectorMemoryDao {
        private var nextId = 1L
        private val records = LinkedHashMap<Long, BlockedEmbeddingEntity>()
        private val flow = MutableStateFlow<List<BlockedEmbeddingEntity>>(emptyList())

        override suspend fun getAllEmbeddings(): List<BlockedEmbeddingEntity> =
            records.values.sortedByDescending { it.timestamp }

        override fun observeAllEmbeddings(): Flow<List<BlockedEmbeddingEntity>> = flow

        override suspend fun getEmbeddingById(id: Long): BlockedEmbeddingEntity? = records[id]

        override suspend fun getCount(): Int = records.size

        override suspend fun insert(entity: BlockedEmbeddingEntity): Long {
            val id = if (entity.id > 0L) entity.id else nextId++
            records[id] = entity.copy(id = id, vector = entity.vector.clone())
            flow.value = getAllEmbeddings()
            return id
        }

        override suspend fun delete(entity: BlockedEmbeddingEntity) {
            records.remove(entity.id)
            flow.value = getAllEmbeddings()
        }

        override suspend fun deleteById(id: Long) {
            records.remove(id)
            flow.value = getAllEmbeddings()
        }

        override suspend fun clearAll() {
            records.clear()
            flow.value = emptyList()
        }
    }

    private fun deterministicUnitVector(seed: Int, dims: Int = 512): FloatArray {
        val vec = FloatArray(dims)
        var s = seed * 1664525 + 1013904223
        var sumSq = 0.0
        for (i in 0 until dims) {
            s = s * 1664525 + 1013904223
            val v = ((s and 0x7FFFFFFF).toDouble() / Int.MAX_VALUE.toDouble()).toFloat() - 0.5f
            vec[i] = v
            sumSq += (v * v).toDouble()
        }
        val mag = sqrt(sumSq).toFloat()
        for (i in 0 until dims) {
            vec[i] /= mag
        }
        return vec
    }

    @Test
    fun learnFalsePositiveSafe_persistsSafePatternWithoutTriggeringNsfwMatchAndDeduplicates() = runBlocking {
        val dao = FakeVectorMemoryDao()
        val repo = VectorStoreRepository(dao)
        val kittenEmbedding = deterministicUnitVector(seed = 42)

        assertEquals(0, repo.getCount())

        // 1. Pressing "Not NSFW" on an empty DB must persist a USER_CONFIRMED_SAFE embedding and increment count
        val firstTrain = repo.learnFalsePositiveSafe(
            vector = kittenEmbedding,
            sourcePackage = "com.google.android.youtube"
        )
        assertNotNull(firstTrain.savedEntityId)
        assertFalse(firstTrain.alreadyLearned)
        assertEquals(1, repo.getCount())

        // Safe k-NN matches, NSFW k-NN must NOT match
        val safeMatch = repo.isKnownSafeMatch(kittenEmbedding)
        assertTrue(safeMatch.isMatch)
        assertEquals(VectorStoreRepository.LABEL_USER_CONFIRMED_SAFE, safeMatch.matchedLabel)

        val nsfwMatch = repo.isKnownNsfwMatch(kittenEmbedding)
        assertFalse(nsfwMatch.isMatch)

        // 2. Pressing "Not NSFW" again on a near-identical frame deduplicates without growing DB count
        val duplicateTrain = repo.learnFalsePositiveSafe(
            vector = kittenEmbedding,
            sourcePackage = "com.google.android.youtube"
        )
        assertTrue(duplicateTrain.alreadyLearned)
        assertEquals(firstTrain.savedEntityId, duplicateTrain.savedEntityId)
        assertEquals(1, repo.getCount())
    }

    @Test
    fun learnFalsePositiveSafe_lazilyWarmsCacheAndReplacesConflictingNsfwPattern() = runBlocking {
        val dao = FakeVectorMemoryDao()
        val adEmbedding = deterministicUnitVector(seed = 77)
        val nsfwId = dao.insert(
            BlockedEmbeddingEntity(
                vector = adEmbedding,
                label = VectorStoreRepository.LABEL_USER_CONFIRMED_NSFW,
                sourcePackage = "com.example.game"
            )
        )

        // Fresh repository instance simulates UI / service process with un-warmed in-memory cache
        val coldRepo = VectorStoreRepository(dao)
        val safeResult = coldRepo.learnFalsePositiveSafe(
            vector = adEmbedding,
            sourcePackage = "com.example.game"
        )

        assertEquals(listOf(nsfwId), safeResult.removedNsfwIds)
        assertNotNull(safeResult.savedEntityId)
        assertNull(dao.getEmbeddingById(nsfwId))
        assertEquals(1, coldRepo.getCount())
        assertTrue(coldRepo.isKnownSafeMatch(adEmbedding).isMatch)
        assertFalse(coldRepo.isKnownNsfwMatch(adEmbedding).isMatch)
    }

    @Test
    fun ingestConfirmedNsfw_clearsConflictingSafePatternWhenUserReclassifies() = runBlocking {
        val dao = FakeVectorMemoryDao()
        val repo = VectorStoreRepository(dao)
        val pattern = deterministicUnitVector(seed = 123)

        val safeResult = repo.learnFalsePositiveSafe(pattern, sourcePackage = "com.android.chrome")
        val safeId = safeResult.savedEntityId!!
        assertTrue(repo.isKnownSafeMatch(pattern).isMatch)

        val nsfwId = repo.ingestConfirmedNsfw(
            vector = pattern,
            label = VectorStoreRepository.LABEL_USER_CONFIRMED_NSFW,
            sourcePackage = "com.android.chrome"
        )

        assertNull(dao.getEmbeddingById(safeId))
        assertNotNull(dao.getEmbeddingById(nsfwId))
        assertEquals(1, repo.getCount())
        assertFalse(repo.isKnownSafeMatch(pattern).isMatch)
        assertTrue(repo.isKnownNsfwMatch(pattern).isMatch)
    }

    @Test
    fun removeClosestMatchingEmbedding_lazilyWarmsCacheAndLeavesSafePatternsIntact() = runBlocking {
        val dao = FakeVectorMemoryDao()
        val safeEmbedding = deterministicUnitVector(seed = 1)
        val nsfwEmbedding = deterministicUnitVector(seed = 999)

        val safeId = dao.insert(
            BlockedEmbeddingEntity(
                vector = safeEmbedding,
                label = VectorStoreRepository.LABEL_USER_CONFIRMED_SAFE,
                sourcePackage = "com.google.android.youtube"
            )
        )
        val nsfwId = dao.insert(
            BlockedEmbeddingEntity(
                vector = nsfwEmbedding,
                label = VectorStoreRepository.LABEL_USER_FLAGGED_NSFW,
                sourcePackage = "com.android.chrome"
            )
        )

        val coldRepo = VectorStoreRepository(dao)
        val safeTargetRemoval = coldRepo.removeClosestMatchingEmbedding(safeEmbedding)
        assertFalse(safeTargetRemoval.isRemoved)
        assertNotNull(dao.getEmbeddingById(safeId))

        val nsfwTargetRemoval = coldRepo.removeClosestMatchingEmbedding(nsfwEmbedding)
        assertTrue(nsfwTargetRemoval.isRemoved)
        assertEquals(nsfwId, nsfwTargetRemoval.removedEntityId)
        assertNull(dao.getEmbeddingById(nsfwId))
        assertNotNull(dao.getEmbeddingById(safeId))
    }
}
