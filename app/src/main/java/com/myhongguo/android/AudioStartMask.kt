// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.hongguo.api.service.Stream
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * 起播音量遮罩：只遮“从静默到有声”的那一次，不参与日常播放。
 *
 * 蓝牙耳机上音频链路每次从冷状态被唤醒（新建 AudioTrack、flush 后重新出流、切集重建渲染器），
 * 都会有一记几毫秒的爆音。那是编码器启动 + 耳机功放上电的通电瞬态，
 * 压在 PCM 上没用（样本级淡入时链路瞬态仍在），所以这里改到播放器音量这一级
 * （ExoPlayer.volume → AudioSink → AudioTrack.setVolume，纯软件乘，不重建轨道）：
 * 先按到 0 静默 [HOLD_MS]，让链路把开机瞬态吐完，再用 [RAMP_STEPS] 步（每步 [STEP_MS]）滑到满音量。
 * 遮罩只在状态由“无”变“有”时武装一次，普通重缓冲恢复不会再触发，避免声音忽大忽小。
 */
internal class AudioStartMask(private val player: ExoPlayer) : Player.Listener,
    androidx.media3.exoplayer.analytics.AnalyticsListener {
    private val handler = Handler(Looper.getMainLooper())
    private var hold: Runnable? = null
    private var step: Runnable? = null
    private var guard: Runnable? = null
    private var closed = false
    /** 本媒体项是否已经通过遮罩成功起播过；已起播后不再遮它。 */
    private var soundedThisItem = false
    /** 上次实际喂给 AudioSink 的音频参数；变化即代表 AudioTrack 被重建。 */
    private var sinkKey: String? = null

    init {
        // 还没出声就先压住，保证 AudioTrack 头几包数据是静音。
        runCatching { player.volume = 0f }
        player.addListener(this)
        runCatching { player.addAnalyticsListener(this) }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (closed) return
        // 换集不再在瞬间把音量压到 0：AudioTrack 在参数不变时会被 DefaultAudioSink 复用，
        // 此时链路根本没重建、没有瞬态，压 0 只会听成换集空窗（build 1015 的教训）。
        // 是否需要遮罩统一交给链路重建判定（onAudioInputFormatChanged 比对实际 sink 参数）。
        soundedThisItem = false
        cancelTasks()
    }

    // 只有"本集还没成功起播过"的信号才走短遮罩；已经放出声之后的重缓冲恢复、快播完时的
    // READY 抖动只把音量还原，不再压回 0，否则一集快结尾时会突然没声。
    // 旧写法每个信号都无条件重遮一遍，正是末尾断音的来源。
    override fun onPlaybackStateChanged(playbackState: Int) {
        if (closed || playbackState != Player.STATE_READY) return
        if (soundedThisItem) ensureAudible() else begin()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (closed || !isPlaying) return
        if (soundedThisItem) ensureAudible() else begin()
    }

    /** 已经在放音：保证音量没被别处压住，但不重新遮罩。 */
    private fun ensureAudible() {
        if (hold == null && step == null) runCatching { player.volume = 1f }
    }

    private fun begin() {
        cancelTasks()
        runCatching { player.volume = 0f }
        val holder = object : Runnable {
            override fun run() {
                hold = null
                if (!closed) ramp()
            }
        }
        hold = holder
        handler.postDelayed(holder, HOLD_MS)
        // 兜底：遮罩只该遮起播那一小段，任何情况下都不允许音量长时间停在 0。
        val safety = object : Runnable {
            override fun run() {
                guard = null
                if (closed) return
                if (hold == null && step == null) {
                    soundedThisItem = true
                    runCatching { player.volume = 1f }
                }
            }
        }
        guard = safety
        handler.postDelayed(safety, HOLD_MS + STEP_MS * RAMP_STEPS + 600L)
    }

    private fun ramp() {
        var index = 0
        val runner = object : Runnable {
            override fun run() {
                if (closed) return
                index++
                runCatching { player.volume = (index.toFloat() / RAMP_STEPS).coerceIn(0f, 1f) }
                if (index < RAMP_STEPS) {
                    handler.postDelayed(this, STEP_MS)
                } else {
                    step = null
                    soundedThisItem = true
                    runCatching { player.volume = 1f }
                }
            }
        }
        step = runner
        handler.postDelayed(runner, STEP_MS)
    }

    private fun cancelTasks() {
        hold?.let { handler.removeCallbacks(it) }
        hold = null
        step?.let { handler.removeCallbacks(it) }
        step = null
        guard?.let { handler.removeCallbacks(it) }
        guard = null
    }

    /** 释放前调用：断开监听并把音量还原，避免释放那一刻还在满音量上硬截断。 */
    fun close() {
        if (closed) return
        closed = true
        cancelTasks()
        player.removeListener(this)
        runCatching { player.removeAnalyticsListener(this) }
        runCatching { player.volume = 0f }
    }

    /**
     * AudioTrack 被重建（声道/采样率切换、音频轨临时禁用）时播放器会把音量打回满值，
     * 通电瞬态就直接顶出去。这里重新压住，并重走一遍静音 + 短淡入。
     */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun onAudioInputFormatChanged(
        eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
        format: androidx.media3.common.Format,
        decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
    ) {
        if (closed) return
        // 格式参数是「链路是否真的重建」的可靠信号：DefaultAudioSink 只有在采样率 / 声道 /
        // PCM 编码变化，或渲染器被关掉重开时才销毁并新建 AudioTrack；参数一致时它复用旧
        // track，压根没有通电瞬态。一致就不遮罩，连播换集才不会出现空窗。
        // 判定逻辑抽在 AudioLinkPolicy，有单测锁住，别再直接在这里改条件。
        val key = AudioLinkPolicy.linkKey(format.sampleRate, format.channelCount, format.pcmEncoding)
        val previous = sinkKey
        sinkKey = key
        val reuseRejected = decoderReuseEvaluation?.result == DecoderReuseEvaluation.REUSE_RESULT_NO
        if (AudioLinkPolicy.needsStartMask(previous, key, reuseRejected)) rearm()
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun onAudioDisabled(
        eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
        decoderCounters: androidx.media3.exoplayer.DecoderCounters,
    ) {
        if (closed) return
        // 渲染器被关掉说明这一刻之后本就不出声（暂停、结束、切集重建），
        // 这里还原音量并解除"已起播"标记，等真正再出声时重新走一遍遮罩。
        soundedThisItem = false
        sinkKey = null
        cancelTasks()
        runCatching { player.volume = 1f }
    }

    private fun rearm() {
        if (closed) return
        // 链路重建后本集要重新起播一次，完整重走一遍遮罩：只压 0 不启动恢复就是死静音。
        soundedThisItem = false
        begin()
    }

    private companion object {
        // 遮罩曲线统一由 AudioLinkPolicy 定义并有单测锁参数：
        // HOLD 32ms 静默 + 6 级 × 8ms 淡入 = 80ms 以内恢复满音量，
        // 比 build 1015 的 200ms 短得多，不会把连播听成空窗。
        val HOLD_MS = AudioLinkPolicy.HOLD_MS
        val STEP_MS = AudioLinkPolicy.STEP_MS
        val RAMP_STEPS = AudioLinkPolicy.RAMP_STEPS
    }
}
