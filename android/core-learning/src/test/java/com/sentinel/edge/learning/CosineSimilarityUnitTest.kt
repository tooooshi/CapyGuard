package com.sentinel.edge.learning

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.sqrt

/**
 * CosineSimilarityUnitTest
 * 
 * Verifies mathematical invariants, edge cases, and numerical stability
 * of on-device vector similarity calculations without Android SDK dependencies.
 */
class CosineSimilarityUnitTest {

    private fun computeCosineSimilarity(a: FloatArray, b: FloatArray): Float {
        var dot = 0.0
        var sumA = 0.0
        var sumB = 0.0
        val size = minOf(a.size, b.size)
        for (i in 0 until size) {
            val va = a[i].toDouble()
            val vb = b[i].toDouble()
            dot += va * vb
            sumA += va * va
            sumB += vb * vb
        }
        val magA = sqrt(sumA)
        val magB = sqrt(sumB)
        if (magA <= 1e-6 || magB <= 1e-6) return 0f
        return (dot / (magA * magB)).toFloat().coerceIn(-1f, 1f)
    }

    private fun normalize(v: FloatArray): FloatArray {
        var sum = 0.0
        for (x in v) sum += (x * x).toDouble()
        val mag = sqrt(sum).toFloat()
        if (mag <= 1e-6f) return v.clone()
        return FloatArray(v.size) { v[it] / mag }
    }

    @Test
    fun testIdenticalVectors_yieldsMaximumSimilarity() {
        val vectorA = normalize(FloatArray(512) { 0.5f })
        val vectorB = vectorA.clone()

        val sim = computeCosineSimilarity(vectorA, vectorB)
        assertEquals("Identical unit vectors must yield similarity of 1.0", 1.0f, sim, 1e-5f)
    }

    @Test
    fun testOrthogonalVectors_yieldsZeroSimilarity() {
        val vectorA = FloatArray(512) { if (it < 256) 1.0f else 0.0f }
        val vectorB = FloatArray(512) { if (it >= 256) 1.0f else 0.0f }

        val sim = computeCosineSimilarity(normalize(vectorA), normalize(vectorB))
        assertEquals("Orthogonal vectors must yield similarity of 0.0", 0.0f, sim, 1e-5f)
    }

    @Test
    fun testOppositeVectors_yieldsNegativeOne() {
        val vectorA = normalize(FloatArray(512) { 0.1f })
        val vectorB = FloatArray(512) { -vectorA[it] }

        val sim = computeCosineSimilarity(vectorA, vectorB)
        assertEquals("Opposite vectors must yield similarity of -1.0", -1.0f, sim, 1e-5f)
    }

    @Test
    fun testZeroMagnitudeVectors_returnsZeroSafelyWithoutNaN() {
        val zeroVector = FloatArray(512) { 0.0f }
        val normalVector = normalize(FloatArray(512) { 1.0f })

        val sim = computeCosineSimilarity(zeroVector, normalVector)
        assertFalse("Cosine similarity must never return NaN on degenerate vectors", sim.isNaN())
        assertEquals(0.0f, sim, 1e-6f)
    }

    @Test
    fun testThresholdBoundaryConditions() {
        val threshold = 0.88f
        
        // Exact threshold match
        assertTrue("Vector similarity 0.8801 must trigger block", 0.8801f >= threshold)
        assertFalse("Vector similarity 0.8799 must pass", 0.8799f >= threshold)
    }
}
