package com.myhongguo.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.myhongguo.android.danmaku.DanmakuBudget
import com.myhongguo.android.source.PrefsPlaybackHealthStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 播放链路的设备侧冒烟用例。
 *
 * 这些逻辑都强依赖 Android 框架（SharedPreferences、ActivityManager、ConnectivityManager），
 * 用 JVM 单测只能靠 mock 猜行为，测不出真实设备上的写入与读取，所以在 instrumentation 侧守。
 * 目标不是覆盖率，而是「玩家长时间播放依赖的这几条旁路真的能跑通、且不会在真机上抛异常」。
 */
@RunWith(AndroidJUnit4::class)
class PlaybackSmokeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun setUp() {
        PlaybackDiag.attach(context)
        PlaybackDiag.clear()
    }

    /** 诊断记录必须真的能写进 SharedPreferences 并读回来，否则用户反馈卡顿时拿不到任何线索。 */
    @Test
    fun diagRecordsAndReadsBack() {
        PlaybackDiag.record("smoke: provider=ooiua elapsed=1200ms ok")
        val recent = PlaybackDiag.recent(limit = 5)
        assertTrue("诊断记录写入后应能读回", recent.isNotEmpty())
        assertTrue("读回内容应包含事件正文", recent.first().contains("provider=ooiua"))
    }

    /** 环形上限生效：写超过上限也不该无限增长。 */
    @Test
    fun diagKeepsBoundedHistory() {
        repeat(80) { PlaybackDiag.record("smoke:$it") }
        assertTrue("诊断记录应有条数上限", PlaybackDiag.recent(limit = 200).size <= 60)
    }

    /** 健康度落盘：写进去的值重启后仍可读，这是冷启动不再白等坏线路的前提。 */
    @Test
    fun healthStoreRoundTrip() {
        val store = PrefsPlaybackHealthStore(context)
        store.put("ooiua", 1_700_000_000_000L)
        assertEquals(1_700_000_000_000L, store.readAll()["ooiua"])
        store.remove("ooiua")
        assertFalse("移除后不应再读到该线路", store.readAll().containsKey("ooiua"))
    }

    /** 弹幕位图预算必须随同屏密度收紧，否则密集场景会反复分配大位图。 */
    @Test
    fun danmakuBudgetTightensWhenDense() {
        DanmakuBudget.attach(context)
        val sparse = DanmakuBudget.maxCachedBitmaps(10)
        val veryDense = DanmakuBudget.maxCachedBitmaps(200)
        assertTrue("高密度缓存上限不应高于稀疏场景", veryDense <= sparse)
        assertTrue("任何密度下都要留出可用缓存", veryDense >= 16)
        assertEquals("极端密集时单帧只建一张位图", 1, DanmakuBudget.bitmapsPerFrame(200))
        assertEquals("极端密集时位图宽度减半", 1024, DanmakuBudget.maxBitmapWidth(200))
    }

    /** 设备能力判断必须能在真机上下文里安全取值，不能抛异常打断播放器创建。 */
    @Test
    fun playbackTuningQueriesAreSafe() {
        val lowRam = PlaybackTuning.isLowRamDevice(context)
        val metered = PlaybackTuning.isMeteredNetwork(context)
        val targetBytes = PlaybackTuning.playerTargetBufferBytes(context)
        assertTrue(
            "目标缓冲必须落在合理区间（lowRam=$lowRam metered=$metered）",
            targetBytes in (4 * 1024 * 1024)..(24 * 1024 * 1024)
        )
    }
}
