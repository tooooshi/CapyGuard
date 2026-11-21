package com.sentinel.edge.ml

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TFLiteEmbeddingEngineRingBufferTest {

    @Test
    fun `matches exact and within hamming distance 1 without matching distant hashes`() {
        val ring = SafeDHashRingBuffer()
        val baseHash = 0x0F0F_0F0F_0F0F_0F0FL
        ring.record(baseHash)

        assertTrue("Exact dHash should match", ring.containsSimilar(baseHash))
        // Flip 1 bit -> hamming distance 1 -> should match
        assertTrue("dHash within hamming distance 1 should match", ring.containsSimilar(baseHash xor 0b1L))
        // Flip 2 bits -> hamming distance 2 -> should NOT match under tightened default
        assertFalse("dHash with hamming distance 2 should not match", ring.containsSimilar(baseHash xor 0b11L))
    }

    @Test
    fun `holds up to 32 multi-crop entries and evicts oldest FIFO on 33rd`() {
        val ring = SafeDHashRingBuffer(SAFE_DHASH_RING_SIZE)
        assertEquals(32, SAFE_DHASH_RING_SIZE)

        // Generate 33 well-separated 64-bit hashes (each separated by >= 16 bits from 0 and neighbors)
        val hashes = LongArray(33) { idx ->
            (idx.toLong() + 1L) * 0x0101_0101_0101_0101L
        }

        for (i in 0 until 32) {
            ring.record(hashes[i])
        }
        assertEquals(32, ring.size())
        assertTrue("First entry should still be cached when ring has 32 items", ring.containsSimilar(hashes[0], maxHammingDistance = 0))
        assertTrue("Last entry should be cached", ring.containsSimilar(hashes[31], maxHammingDistance = 0))

        // 33rd record should evict hashes[0]
        ring.record(hashes[32])
        assertEquals(32, ring.size())
        assertFalse("Oldest entry should be evicted after 33rd insert", ring.containsSimilar(hashes[0], maxHammingDistance = 0))
        assertTrue("Second entry should still be retained", ring.containsSimilar(hashes[1], maxHammingDistance = 0))
        assertTrue("33rd entry should be cached", ring.containsSimilar(hashes[32], maxHammingDistance = 0))
    }

    @Test
    fun `clear resets ring buffer entries and count`() {
        val ring = SafeDHashRingBuffer()
        ring.record(0x1234_5678_9ABC_DEF0L)
        assertEquals(1, ring.size())

        ring.clear()
        assertEquals(0, ring.size())
        assertFalse(ring.containsSimilar(0x1234_5678_9ABC_DEF0L))
    }
}
