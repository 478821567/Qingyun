// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Bring up quieter dialogue without changing the device's media volume. Measure unmodified PCM
 * over time, independently of decoder buffer boundaries. Use the same gain on both channels so
 * a transient on one side cannot move the stereo image. No extra buffering or clock adjustment.
 *
 * 包络与限幅都按 10ms 块推进，采样循环里只剩“读短整型、累加能量、乘增益、写回”这几步。
 * 每一次 flush（起播、切集、seek）之后加两段保护，专门针对蓝牙耳机起播那一记“炸音”：
 * 1) 25ms 线性淡入，把链路刚唤醒时的起点从 0 拉满，避免波形从冷启动直接起跳；
 * 2) 300ms 预热，期间只用原始增益（人声增强不叠加），等电平估计收敛后再放开。
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal class PlaybackLoudnessProcessor : BaseAudioProcessor() {
    private var sampleRate = 1
    private var blockSize = 1
    private var channels = 1
    private var meanSquare = 0.0
    private var target = 1.0
    private var gain = 1.0
    private var scratch = FloatArray(0)
    private var warmupFrames = 0
    private var fadeFrames = 0
    private var fadeTotal = 1
    /** 上次配置的音频链路指纹（采样率/声道/编码），变化即代表 AudioTrack 被重建。 */
    private var lastLinkKey: String? = null
    /** 上一段出流结束时的增益与电平估计；同一链路 flush 后从这里接着走，不归零。 */
    private var resumeGain = 1.0
    private var resumeMeanSquare = 0.0

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT &&
            inputAudioFormat.channelCount in 1..2 && inputAudioFormat.sampleRate > 0
        ) inputAudioFormat else AudioFormat.NOT_SET

    /** sink 被整体释放时清掉链路指纹，下次配置必然是一次真正的重建。 */
    override fun onReset() {
        lastLinkKey = null
        resumeGain = 1.0
        resumeMeanSquare = 0.0
        fadeFrames = 0
    }

    override fun onFlush() {
        sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(1)
        channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        blockSize = (sampleRate / 100).coerceAtLeast(1)
        val linkKey = AudioLinkPolicy.linkKey(sampleRate, channels, inputAudioFormat.encoding)
        val rebuilt = AudioLinkPolicy.needsStartMask(lastLinkKey, linkKey, false)
        lastLinkKey = linkKey
        if (rebuilt) {
            // 链路真的被重建：功放刚从冷态上电，任何非零起始波形都会被放大成一记“啪”。
            // 从 0 起、60ms 淡入，并且 300ms 内只给原始增益，等电平估计重新收敛。
            meanSquare = 0.0
            target = 1.0
            gain = 1.0
            fadeTotal = AudioLinkPolicy.framesFor(sampleRate, FADE_IN_MS.toLong()).coerceAtLeast(1)
            fadeFrames = fadeTotal
            warmupFrames = (sampleRate * WARMUP_MS / 1000).coerceAtLeast(1)
        } else {
            // 同一个 AudioTrack 被复用：连播切集、seek、重新缓冲都走这里，链路本身没断过电。
            // 早先这里一律清零，每集开头的人声增强就被清掉 300ms，听成“切集后声音先轻一下
            // 再回来”，上下集明显不连贯。链路没重建，就不该丢掉已收敛的增益与电平估计。
            meanSquare = resumeMeanSquare
            target = resumeGain
            gain = resumeGain
            warmupFrames = 0
            // flush 处旧样被截断、新样接上，波形本身有一个台阶，这一记“咔哒”才是爆音来源。
            // 12ms 淡入足够吃掉台阶，又短到听不出音量变化。
            fadeTotal = AudioLinkPolicy.framesFor(sampleRate, CUT_FADE_IN_MS.toLong()).coerceAtLeast(1)
            fadeFrames = fadeTotal
        }
        val need = blockSize * channels
        if (scratch.size < need) scratch = FloatArray(need)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val output = replaceOutputBuffer(inputBuffer.remaining())
        val perFrame = 2 * channels
        val samples = scratch
        while (inputBuffer.remaining() >= perFrame) {
            val frames = minOf(blockSize, inputBuffer.remaining() / perFrame)
            val count = frames * channels

            // 第一遍：解码成 float，同时测出差分能量与本块峰值。
            var sum = 0L
            var peak = 0
            for (i in 0 until count) {
                val sample = inputBuffer.short.toInt()
                samples[i] = sample.toFloat()
                sum += sample.toLong() * sample
                val magnitude = if (sample < 0) -sample else sample
                if (magnitude > peak) peak = magnitude
            }
            updateTarget(sum.toDouble() / count, frames)

            val warming = warmupFrames > 0
            var applied = if (warming) 1.0f else gain.toFloat()
            // 留 0.8dB 余量：蓝牙 SBC/AAC 编码与耳机功放对贴满刻度的信号没有余量，
            // 顶满就破音，这里压到 -0.8dBFS 以下再送出去。
            if (peak > 0 && peak.toDouble() * applied > CEILING) {
                applied = (CEILING / peak).toFloat()
            }

            for (frame in 0 until frames) {
                var per = applied
                if (fadeFrames > 0) {
                    per *= (fadeTotal - fadeFrames + 1).toFloat() / fadeTotal
                    fadeFrames--
                }
                val base = frame * channels
                for (channel in 0 until channels) {
                    val scaled = (samples[base + channel] * per).roundToInt()
                    output.putShort(scaled.coerceIn(MIN_SAMPLE, MAX_SAMPLE).toShort())
                }
            }
            if (warming) warmupFrames = (warmupFrames - frames).coerceAtLeast(0)
        }
        // 不足一帧的尾巴（正常不会出现）原样带过去，绝不丢样。
        while (inputBuffer.hasRemaining()) output.put(inputBuffer.get())
        // 记住本段结束时的增益与电平：同一链路的下一次 flush（连播切集 / seek）从这里接着走。
        resumeGain = gain
        resumeMeanSquare = meanSquare
        output.flip()
    }

    private fun updateTarget(blockMeanSquare: Double, frames: Int) {
        // 系数按这一段真实时长换算，块长不再影响收敛速度：
        // 解码器送来不足 10ms 的小块时，增益不会被多推好几步。
        val seconds = frames.toDouble() / sampleRate
        val envelope = 1.0 - exp(-seconds / ENVELOPE_TAU_S)
        val attack = 1.0 - exp(-seconds / GAIN_TAU_S)
        meanSquare += (blockMeanSquare - meanSquare) * envelope
        val rms = sqrt(meanSquare) / 32768.0
        val active = ((rms - 0.002) / 0.008).coerceIn(0.0, 1.0)
        val headroom = ((0.36 - rms) / 0.14).coerceIn(0.0, 1.0)
        target = 1.0 + (MAX_GAIN - 1.0) * active * headroom
        gain = if (warmupFrames > 0) 1.0 else gain + (target - gain) * attack
    }

    private companion object {
        const val MAX_GAIN = 1.65 // +4.35 dB before peak limiting
        const val CEILING = 30_000.0 // 约 -0.77 dBFS，给蓝牙编码与耳机功放留余量
        const val MIN_SAMPLE = -32_768
        const val MAX_SAMPLE = 32_767
        const val FADE_IN_MS = 60
        /** 同一链路 flush 处的极短淡入，只为吃掉波形台阶（爆音），不做音量渐入。 */
        const val CUT_FADE_IN_MS = 12
        const val WARMUP_MS = 300
        const val ENVELOPE_TAU_S = 0.250
        const val GAIN_TAU_S = 0.080
    }
}
