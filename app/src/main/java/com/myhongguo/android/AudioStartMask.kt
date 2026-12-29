// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.ExoPlayer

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
    /** 遮罩正在走（音量此刻被压在 0 到 1 之间）；非遮罩态下音量必须恒为满值。 */
    private var masking = false

    /**
     * 这一次“无声变有声”是否真的需要遮罩，由链路重建判定武装。
     *
     * 只有新建 AudioTrack（首次起播、参数变化、渲染器被关掉重开）才有通电瞬态值得遮；
     * AudioTrack 被复用时压 0 只会被听成换集空窗。首帧冷启动先假定要遮，随后
     * [onAudioInputFormatChanged] 按实际 sink 参数复核，判为复用就把武装撤掉。
     */
    private var maskArmed = true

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
        // 新一集要不要再遮，等 onAudioInputFormatChanged 按实际 sink 参数复核后再决定：
        // 这里先撤掉武装，免得下一集是预加载好的、切过去直接 READY，又被压 0 静默 32ms
        // 再淡入——那正是连播切集时“声音断一下、上下集不连贯”的来源。
        maskArmed = false
        // 但换集也不能只撤计时器就走：撤了计时器、音量还压在 0，而下一集是预加载好的、
        // 切过去就是 READY 且一直在播，之后不会有任何回调把音量拉回满值，
        // 表现正是「连播到下一集只有画面没有声音，手动拖一下进度才出声」。所以这里显式
        // 收尾并交还满音量；需要遮罩时由链路重建判定重新武装。
        endMask(restoreVolume = true)
    }

    // 只有"本集还没成功起播过"的信号才走短遮罩；已经放出声之后的重缓冲恢复、快播完时的
    // READY 抖动只把音量还原，不再压回 0，否则一集快结尾时会突然没声。
    // 旧写法每个信号都无条件重遮一遍，正是末尾断音的来源。
    override fun onPlaybackStateChanged(playbackState: Int) {
        if (closed || playbackState != Player.STATE_READY) return
        if (soundedThisItem || !maskArmed) ensureAudible() else begin()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (closed || !isPlaying) return
        if (soundedThisItem || !maskArmed) ensureAudible() else begin()
    }

    /** 已经在放音：保证音量没被别处压住，但不重新遮罩。 */
    private fun ensureAudible() {
        if (masking) return
        runCatching { player.volume = 1f }
    }

    /**
     * 结束遮罩：撤掉定时器，按需把音量交还满值。
     *
     * 不变量：只要遮罩不在走，音量就必须是满值。任何「撤掉定时器却不还原音量」的
     * 路径都会把播放器留在静音上，而下一集没有状态变化时也没人会来救——
     * 这是连播无声的根源，所有收尾都必须走这里。
     */
    private fun endMask(restoreVolume: Boolean) {
        masking = false
        cancelTasks()
        if (restoreVolume) runCatching { player.volume = 1f }
    }

    private fun begin() {
        cancelTasks()
        masking = true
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
                    masking = false
                    soundedThisItem = true
                    maskArmed = false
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
                    masking = false
                    soundedThisItem = true
                    maskArmed = false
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
        endMask(restoreVolume = false)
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
        if (AudioLinkPolicy.needsStartMask(previous, key, reuseRejected)) {
            rearm()
        } else {
            // 参数没变 = AudioTrack 被复用 = 没有通电瞬态：撤掉武装，重新出流时只还原满音量。
            maskArmed = false
        }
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
        maskArmed = false
        endMask(restoreVolume = true)
    }

    private fun rearm() {
        if (closed) return
        // 链路重建后本集要重新起播一次，完整重走一遍遮罩：只压 0 不启动恢复就是死静音。
        soundedThisItem = false
        maskArmed = true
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
