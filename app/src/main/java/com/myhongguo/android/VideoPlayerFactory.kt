// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import java.util.WeakHashMap

/**
 * 每个播放器上的起播音量遮罩实例。
 *
 * 遮罩在 init 里把自己注册成播放器的 Listener/AnalyticsListener，并靠 Handler 上的
 * 延迟回调走完静音→淡入；播放器销毁前必须拿到实例调 close()，否则监听与计时器要等
 * 自己跑完才脱落。与 [playerLoadControls] 同款弱引用表，跟随播放器生命周期回收。
 */
internal val audioStartMasks = WeakHashMap<ExoPlayer, AudioStartMask>()

/** ExoPlayer 创建与预载/重试常量。 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun createVideoPlayer(context: Context, loadControl: LoadControl): ExoPlayer {
    val app = context.applicationContext
    // Keep Media3's PCM conversion and Sonic speed control. Each sink owns its gain history,
    // including when the same player moves from a preview to the episode screen.
    val renderers = object : DefaultRenderersFactory(app) {
        @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean,
        ): DefaultAudioSink = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessors(arrayOf(PlaybackLoudnessProcessor()))
            .build()
    }.setEnableDecoderFallback(true)
    val audioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
        .setSpatializationBehavior(C.SPATIALIZATION_BEHAVIOR_NEVER)
        .build()
    // 弱网/断网时多留给 ExoPlayer 自己重试几次，别一断流就判死整集。
    val mediaSourceFactory = androidx.media3.exoplayer.source.DefaultMediaSourceFactory(app)
        .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(2))
    val created = ExoPlayer.Builder(app, renderers)
        .setLoadControl(loadControl)
        .setMediaSourceFactory(mediaSourceFactory)
        .setAudioAttributes(audioAttributes, true)
        // 拔耳机/断开蓝牙的暂停交给播放页自己处理：内建策略只会暂停，从不负责在设备回来后续播。
        .setHandleAudioBecomingNoisy(false)
        .build()
    if (loadControl is DynamicLoadControl) playerLoadControls[created] = loadControl
    // 起播/换集第一次出声前先静音，把蓝牙链路的通电瞬态盖在静音里。
    // 实例必须登记：销毁播放器前要调它的 close()，否则监听与延迟回调会留到播放器之外。
    audioStartMasks[created] = AudioStartMask(created)
    return created
}

/**
 * 前台预加载下一集的预算：预读约 6 秒，手动切集/自动连播都能直接出画面。
 * 本集数据由播放器自身按 maxBuffer 连续缓冲，这里只补“下一集开头”。
 * 实测 720P 约 0.11MB/s，6 秒≈0.7MB；3 秒时连播切集赶上弱网抖动就会先停一下再出声，
 * 这点额外缓存放大了切集瞬间的安全余量，代价只有不到 1MB。
 */
internal const val FOREGROUND_PRELOAD_US = 6_000_000L

/**
 * 后台听剧（只解码音轨）的预加载预算：与前台一致预读约 3 秒。
 * 音频轨数据量极小（3 秒音频不到 0.05MB），比视频省得多，
 * 但能保证后台听完整集后切下一集不空等、不卡住。
 */
internal const val BACKGROUND_PRELOAD_US = FOREGROUND_PRELOAD_US

/**
 * 网络类播放错误（IOException 家族）自动重试：起点 3 秒，按 3/6/12/24 秒退避，
 * 整个重试窗口封顶 90 秒左右。窗口内自己退避重试，超出就停手等网络广播，
 * 避免一直断网时无谓地 seek + prepare 反复烧 CPU 和电。
 */
internal const val NETWORK_RETRY_DELAY_MS = 3_000L
internal const val NETWORK_RETRY_MAX_DELAY_MS = 24_000L
internal const val NETWORK_RETRY_WINDOW_MS = 90_000L
internal const val NETWORK_RETRY_LIMIT = 8
