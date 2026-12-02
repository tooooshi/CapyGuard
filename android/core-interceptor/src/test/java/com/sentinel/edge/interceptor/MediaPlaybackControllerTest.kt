package com.sentinel.edge.interceptor

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaPlaybackControllerTest {

    private class FakeMediaBackend : MediaControlBackend {
        var focusRequestCount = 0
        var abandonFocusCount = 0
        var pauseKeyCount = 0
        var grantFocus = true

        override fun requestExclusiveAudioFocus(): Boolean {
            focusRequestCount++
            return grantFocus
        }

        override fun abandonExclusiveAudioFocus() {
            abandonFocusCount++
        }

        override fun dispatchPauseKey() {
            pauseKeyCount++
        }
    }

    @Test
    fun pauseActiveMedia_withHoldAudioFocus_requestsFocusAndDispatchesPauseUntilReleased() {
        val backend = FakeMediaBackend()
        val controller = MediaPlaybackController(backend = backend, clockMs = { 1_000L })

        controller.pauseActiveMedia(holdAudioFocus = true)
        assertEquals(1, backend.focusRequestCount)
        assertEquals(1, backend.pauseKeyCount)
        assertEquals(0, backend.abandonFocusCount)

        controller.releaseAudioFocus()
        assertEquals(1, backend.abandonFocusCount)

        // Second release is a no-op
        controller.releaseAudioFocus()
        assertEquals(1, backend.abandonFocusCount)
    }

    @Test
    fun pauseActiveMedia_withoutHoldAudioFocus_abandonsImmediatelyAndRateLimits() {
        var nowMs = 5_000L
        val backend = FakeMediaBackend()
        val controller = MediaPlaybackController(backend = backend, clockMs = { nowMs })

        controller.pauseActiveMedia(holdAudioFocus = false)
        assertEquals(1, backend.focusRequestCount)
        assertEquals(1, backend.pauseKeyCount)
        assertEquals(1, backend.abandonFocusCount)

        // Within 500ms cooldown -> suppressed
        nowMs += MediaPlaybackController.TRANSIENT_PAUSE_COOLDOWN_MS - 1L
        controller.pauseActiveMedia(holdAudioFocus = false)
        assertEquals(1, backend.focusRequestCount)
        assertEquals(1, backend.pauseKeyCount)
        assertEquals(1, backend.abandonFocusCount)

        // After cooldown elapses -> allowed again
        nowMs += 1L
        controller.pauseActiveMedia(holdAudioFocus = false)
        assertEquals(2, backend.focusRequestCount)
        assertEquals(2, backend.pauseKeyCount)
        assertEquals(2, backend.abandonFocusCount)
    }

    @Test
    fun pauseActiveMedia_transientCallWhileFocusHeld_doesNotPrematurelyAbandonHeldFocus() {
        val backend = FakeMediaBackend()
        val controller = MediaPlaybackController(backend = backend, clockMs = { 10_000L })

        controller.pauseActiveMedia(holdAudioFocus = true)
        assertEquals(0, backend.abandonFocusCount)

        controller.pauseActiveMedia(holdAudioFocus = false)
        assertEquals(2, backend.focusRequestCount)
        assertEquals(2, backend.pauseKeyCount)
        assertEquals(0, backend.abandonFocusCount)

        controller.releaseAudioFocus()
        assertEquals(1, backend.abandonFocusCount)
    }
}
