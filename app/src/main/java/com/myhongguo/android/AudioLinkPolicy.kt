package com.myhongguo.android

/**
 * 音频链路重建判定 + 起播遮罩曲线的统一策略。
 *
 * 抽成纯逻辑是有原因的：build 1015 直接在播放器里改遮罩参数，没有回归护栏，
 * 结果把连播无缝听感改坏了才被发现。这里的每个函数都有 JVM 单测
 * （`AudioLinkPolicyTest`）锁着，以后再动音频链路，先跑测试就知道会不会
 * 把换集听感改坏。
 */
object AudioLinkPolicy {

    /** 静默窗口：只够链路把通电瞬态吐完，再长就会被听成“开头没声音”。 */
    const val HOLD_MS = 32L

    /** 每级淡入之间的间隔。 */
    const val STEP_MS = 8L

    /** 淡入级数；总遮罩时长 = [HOLD_MS] + [STEP_MS] * [RAMP_STEPS]。 */
    const val RAMP_STEPS = 6

    /** 喂给 AudioSink 的音频参数指纹；变化即代表 AudioTrack 被销毁重建。 */
    fun linkKey(sampleRate: Int, channelCount: Int, pcmEncoding: Int): String =
        "$sampleRate/$channelCount/$pcmEncoding"

    /**
     * 只有“链路真的被重建”才需要遮罩：
     * 首次出流（无旧指纹）、采样率/声道/编码变化、解码器被判定不可复用。
     *
     * 参数一致时 DefaultAudioSink 会复用同一 AudioTrack，压根没有通电瞬态，
     * 此时遮罩只会被听成连播空窗——这正是 build 1015 被否决的原因。
     */
    fun needsStartMask(
        previousKey: String?,
        currentKey: String,
        decoderReuseRejected: Boolean,
    ): Boolean {
        if (previousKey == null) return true
        if (previousKey != currentKey) return true
        return decoderReuseRejected
    }

    /** 淡入的每一级音量（不含起始的 0），最后一级一定是 1f。 */
    fun rampVolumes(steps: Int = RAMP_STEPS): List<Float> =
        if (steps <= 0) listOf(1f) else (1..steps).map { it.toFloat() / steps }

    /** 完整遮罩时长（毫秒），供兜底定时器与样本级淡入换算使用。 */
    fun totalMaskMs(steps: Int = RAMP_STEPS): Long = HOLD_MS + STEP_MS * steps

    /** 按采样率把一段时长换算成样本帧数。 */
    fun framesFor(sampleRate: Int, durationMs: Long): Int {
        if (sampleRate <= 0 || durationMs <= 0L) return 0
        val frames = sampleRate.toLong() * durationMs / 1000L
        return frames.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
}
