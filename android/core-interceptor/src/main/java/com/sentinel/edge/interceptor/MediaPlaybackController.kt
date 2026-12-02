package com.sentinel.edge.interceptor

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent

/**
 * Abstracts Android AudioManager calls for deterministic unit testing.
 */
internal interface MediaControlBackend {
    fun requestExclusiveAudioFocus(): Boolean
    fun abandonExclusiveAudioFocus()
    fun dispatchPauseKey()
}

/**
 * Production [MediaControlBackend] backed by Android's [AudioManager].
 *
 * Uses [AudioManager.AUDIOFOCUS_GAIN] (non-transient) so media players such as YouTube,
 * Chrome, Twitch, and ExoPlayer receive `AUDIOFOCUS_LOSS` and pause permanently rather than
 * auto-resuming when focus is released. Also dispatches `KEYCODE_MEDIA_PAUSE` as an
 * idempotent fallback for muted videos or WebView players without audio focus.
 */
internal class AndroidMediaControlBackend(context: Context) : MediaControlBackend {

    private companion object {
        const val TAG = "CapyGuardMedia"
    }

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var activeFocusRequest: AudioFocusRequest? = null
    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { }

    override fun requestExclusiveAudioFocus(): Boolean {
        val manager = audioManager ?: return false
        return try {
            val existing = activeFocusRequest
            if (existing != null) {
                manager.abandonAudioFocusRequest(existing)
            }
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build()
            activeFocusRequest = request
            manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to request exclusive audio focus", t)
            false
        }
    }

    override fun abandonExclusiveAudioFocus() {
        val manager = audioManager ?: return
        val request = activeFocusRequest ?: return
        try {
            manager.abandonAudioFocusRequest(request)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to abandon audio focus", t)
        } finally {
            activeFocusRequest = null
        }
    }

    override fun dispatchPauseKey() {
        val manager = audioManager ?: return
        try {
            manager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
            manager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to dispatch KEYCODE_MEDIA_PAUSE", t)
        }
    }
}

/**
 * Coordinates pausing active background video/audio playback whenever a CapyGuard blocker
 * overlay appears or when a gated app is detected playing in Picture-in-Picture (PiP).
 */
class MediaPlaybackController internal constructor(
    private val backend: MediaControlBackend,
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() }
) {

    constructor(context: Context) : this(AndroidMediaControlBackend(context.applicationContext))

    companion object {
        internal const val TRANSIENT_PAUSE_COOLDOWN_MS = 500L
    }

    private var hasHeldAudioFocus = false
    private var lastTransientPauseMs = 0L

    /**
     * Pauses active media playback by requesting exclusive audio focus and dispatching
     * `KEYCODE_MEDIA_PAUSE`.
     *
     * @param holdAudioFocus If true, holds audio focus until [releaseAudioFocus] is called
     * (recommended while a fullscreen blocker overlay is visible). If false, immediately
     * abandons focus after delivering `AUDIOFOCUS_LOSS`, with a short rate-limit.
     */
    @Synchronized
    fun pauseActiveMedia(holdAudioFocus: Boolean = true) {
        val now = clockMs()
        if (!holdAudioFocus &&
            !hasHeldAudioFocus &&
            lastTransientPauseMs > 0L &&
            now - lastTransientPauseMs < TRANSIENT_PAUSE_COOLDOWN_MS
        ) {
            return
        }

        backend.requestExclusiveAudioFocus()
        backend.dispatchPauseKey()

        if (holdAudioFocus) {
            hasHeldAudioFocus = true
        } else {
            if (!hasHeldAudioFocus) {
                backend.abandonExclusiveAudioFocus()
            }
            lastTransientPauseMs = now
        }
    }

    /**
     * Releases any audio focus held while a fullscreen blocker overlay was displayed.
     */
    @Synchronized
    fun releaseAudioFocus() {
        if (hasHeldAudioFocus) {
            backend.abandonExclusiveAudioFocus()
            hasHeldAudioFocus = false
        }
    }
}
