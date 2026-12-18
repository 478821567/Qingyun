package com.myhongguo.android

import androidx.media3.common.C
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.upstream.DefaultAllocator
import kotlin.math.abs

/**
 * [DefaultLoadControl] with a runtime-tunable forward-buffer ceiling.
 *
 * The playback screen wants "buffer all the way to the end of the current episode" while the
 * feed preview must stay cheap (a few seconds), and a preview player can be handed over to the
 * playback screen without being rebuilt. [DefaultLoadControl] freezes its limits at construction
 * time, so instead of re-implementing the buffering heuristics this class delegates everything to
 * [DefaultLoadControl] and only truncates the forward ceiling through [shouldContinueLoading].
 *
 * The ceiling is expressed as "how much already-buffered duration is still worth loading against"
 * so callers simply feed it the remaining duration of the playing episode.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class DynamicLoadControl(
    minBufferMs: Int,
    playBufferMs: Int,
    bufferForPlaybackAfterRebufferMs: Int,
    targetBufferBytes: Int,
    initialCapUs: Long = CAP_FULL_EPISODE_US,
) : DefaultLoadControl(
    DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE),
    minBufferMs,
    MAX_BUFFER_MS,
    playBufferMs,
    bufferForPlaybackAfterRebufferMs,
    targetBufferBytes,
    true,
    BACK_BUFFER_MS,
    true,
) {
    @Volatile
    private var capUs: Long = initialCapUs.coerceIn(MIN_CAP_US, CAP_FULL_EPISODE_US)

    @Volatile
    private var appliedCapUs: Long = Long.MIN_VALUE

    /**
     * Sets the forward-buffer ceiling in microseconds; [CAP_FULL_EPISODE_US] means "no ceiling".
     * Sub-second changes are ignored so this stays cheap when called from per-frame snapshot code.
     */
    fun setForwardCapUs(capUs: Long) {
        val clamped = capUs.coerceIn(MIN_CAP_US, CAP_FULL_EPISODE_US)
        if (appliedCapUs != Long.MIN_VALUE && abs(clamped - appliedCapUs) < CAP_STEP_US) return
        appliedCapUs = clamped
        this.capUs = clamped
    }

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        // A ceiling of zero/negative would starve the playlist item entirely, so the value is
        // clamped in setForwardCapUs instead of here.
        if (parameters.bufferedDurationUs >= capUs) return false
        return super.shouldContinueLoading(parameters)
    }

    companion object {
        /** Upper bound for the internal buffer window; effectively "unbounded" for a short drama. */
        const val MAX_BUFFER_MS = 30 * 60 * 1000

        /** Keep the same look-back as the playback screen always had. */
        const val BACK_BUFFER_MS = 8_000

        /** Preview player = 6 MB, playback screen = 24 MB. */
        const val PREVIEW_TARGET_BUFFER_BYTES = 6 * 1024 * 1024
        const val PLAYER_TARGET_BUFFER_BYTES = 24 * 1024 * 1024

        /** Never cap below this, otherwise buffering would stop right after the startup threshold. */
        const val MIN_CAP_US = 8_000_000L

        /** "Buffer to the end of the episode". */
        const val CAP_FULL_EPISODE_US = MAX_BUFFER_MS * 1000L

        private const val CAP_STEP_US = 1_000_000L
    }
}
