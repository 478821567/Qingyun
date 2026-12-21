package com.myhongguo.android

import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 定时暂停的时间换算全是纯逻辑，任何回退都只会在用户睡着后才暴露，必须锁死行为。 */
class SleepTimerRulesTest {

    private val zone: TimeZone = TimeZone.getTimeZone("Asia/Shanghai")

    private fun wallMs(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(zone).apply {
            clear()
            set(year, month - 1, day, hour, minute, 0)
        }.timeInMillis

    @Test
    fun `自定义时长按一分钟下限夹紧`() {
        val result = SleepTimerRules.clampCustomDuration(hours = 0, minutes = 0)
        assertEquals(1, result.totalMinutes)
        assertEquals(0, result.hours)
        assertEquals(1, result.minutes)
    }

    @Test
    fun `自定义时长按五分钟小时上限夹紧`() {
        val result = SleepTimerRules.clampCustomDuration(hours = 10, minutes = 0)
        assertEquals(SleepTimerRules.MAX_CUSTOM_MINUTES, result.totalMinutes)
        assertEquals(5, result.hours)
        assertEquals(0, result.minutes)
    }

    @Test
    fun `时长标签按小时与分钟组合`() {
        assertEquals("2小时30分", SleepTimerRules.durationDeadline(nowElapsedMs = 0L, hours = 2, minutes = 30).label)
        assertEquals("2小时", SleepTimerRules.durationDeadline(nowElapsedMs = 0L, hours = 2, minutes = 0).label)
        assertEquals("45分钟", SleepTimerRules.durationDeadline(nowElapsedMs = 0L, hours = 0, minutes = 45).label)
    }

    @Test
    fun `时长截止时间等于当前时长加总分钟`() {
        val result = SleepTimerRules.durationDeadline(nowElapsedMs = 1_000L, hours = 1, minutes = 1)
        assertEquals(1_000L + 61 * 60_000L, result.deadlineElapsedMs)
        assertEquals(61, result.totalMinutes)
    }

    @Test
    fun `剩余秒数向上取整且过期归零`() {
        assertEquals(2, SleepTimerRules.remainingSeconds(deadlineElapsedMs = 1_500L, nowElapsedMs = 0L))
        assertEquals(1, SleepTimerRules.remainingSeconds(deadlineElapsedMs = 1_000L, nowElapsedMs = 0L))
        assertEquals(2, SleepTimerRules.remainingSeconds(deadlineElapsedMs = 1_001L, nowElapsedMs = 0L))
        assertEquals(0, SleepTimerRules.remainingSeconds(deadlineElapsedMs = 5_000L, nowElapsedMs = 5_000L))
        assertEquals(0, SleepTimerRules.remainingSeconds(deadlineElapsedMs = 1L, nowElapsedMs = 5_000L))
    }

    @Test
    fun `当天未到的时间不跨天`() {
        val nowWall = wallMs(2026, 12, 21, 9, 0)
        val result = SleepTimerRules.clockDeadline(
            nowWallMs = nowWall,
            nowElapsedMs = 10_000L,
            hour = 10,
            minute = 30,
            timeZone = zone,
        )
        assertFalse(result.isTomorrow)
        assertEquals("10:30", result.label)
        assertEquals(10_000L + 90 * 60_000L, result.deadlineElapsedMs)
        assertEquals(90 * 60, result.remainingSeconds)
    }

    @Test
    fun `已过的时间顺延到次日并带次日前缀`() {
        val nowWall = wallMs(2026, 12, 21, 9, 0)
        val result = SleepTimerRules.clockDeadline(
            nowWallMs = nowWall,
            nowElapsedMs = 0L,
            hour = 8,
            minute = 0,
            timeZone = zone,
        )
        assertTrue(result.isTomorrow)
        assertEquals("次日 08:00", result.label)
        assertEquals(23 * 60 * 60, result.remainingSeconds)
    }

    @Test
    fun `同一分钟内仍保底一分钟避免立刻暂停`() {
        val nowWall = wallMs(2026, 12, 21, 9, 0)
        val result = SleepTimerRules.clockDeadline(
            nowWallMs = nowWall,
            nowElapsedMs = 0L,
            hour = 9,
            minute = 0,
            timeZone = zone,
        )
        assertTrue(result.isTomorrow)
        assertEquals(24 * 60 * 60, result.remainingSeconds)
    }

    @Test
    fun `越界时分参数按模规范化`() {
        val nowWall = wallMs(2026, 12, 21, 9, 0)
        val result = SleepTimerRules.clockDeadline(
            nowWallMs = nowWall,
            nowElapsedMs = 0L,
            hour = 25,
            minute = 61,
            timeZone = zone,
        )
        assertEquals("次日 01:01", result.label)
    }
}
