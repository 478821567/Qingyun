// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

/**
 * 「竖屏沉浸」无操作自动进入的时长设置。
 *
 * 只有一份口径：0 表示不开启，正数表示多少秒无操作后进入沉浸。
 * 播放器计时、更多设置弹层、按钮文案都从这里取，避免再出现写死的 90 秒。
 */
internal object PortraitImmersiveRules {
    /** 默认不开启：需要沉浸时由用户主动点画面或自己配一个时长。 */
    const val DEFAULT_SECONDS = 0

    /** 自定义输入页的初始秒数（默认不开启时不能拿 0 当起点）。 */
    const val CUSTOM_START_SECONDS = 90

    /** 自定义输入上限：一小时，够用也不会因为误输入近乎不触发。 */
    const val MAX_SECONDS = 3_600

    /** 自定义加减的步进（秒）。 */
    const val STEP_SECONDS = 5

    /** 弹层里的固定档位（不含「不开启」与「自定义」）。 */
    val PRESET_SECONDS = listOf(5, 10, 30, 60)

    /** 自定义输入页的快捷档位。 */
    val QUICK_SECONDS = listOf(90, 120, 180, 300)

    fun clamp(seconds: Int): Int = seconds.coerceIn(0, MAX_SECONDS)

    fun isEnabled(seconds: Int): Boolean = clamp(seconds) > 0

    /** 按钮与标题上的短状态文案：「未开启」「30秒」「90秒」。 */
    fun badge(seconds: Int): String = if (isEnabled(seconds)) "${clamp(seconds)}秒" else "未开启"

    fun description(seconds: Int): String = when {
        !isEnabled(seconds) -> "不自动进入，想沉浸时点一下画面即可"
        clamp(seconds) < 60 -> "${clamp(seconds)} 秒无操作后自动进入沉浸"
        else -> "${clamp(seconds) / 60} 分钟${minutesRest(seconds)}无操作后自动进入沉浸"
    }

    private fun minutesRest(seconds: Int): String {
        val rest = clamp(seconds) % 60
        return if (rest == 0) "" else " ${rest} 秒"
    }
}
