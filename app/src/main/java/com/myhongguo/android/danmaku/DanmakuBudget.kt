package com.myhongguo.android.danmaku

import android.content.Context
import com.myhongguo.android.PlaybackTuning

/**
 * 弹幕位图缓存预算。
 *
 * 弹幕文字原本每条预渲染成一张位图再逐帧贴图，代价是内存随同屏条数线性上涨：
 * 弹幕一密集（活动场、首播），缓存张数固定 48 张 + 每张最宽 2048 像素，
 * 低端机就容易在 GC 上抖成掉帧。
 *
 * 这里把三件事改成「按同屏密度 + 设备内存」动态取值：
 * - 缓存张数上限：低内存设备直接减半；
 * - 每帧新建位图数量：高密度时降到 1，避免单帧内多次分配直接顶出卡顿；
 * - 单张位图最大宽度：高密度时减半，视觉上几乎看不出，内存占用减半。
 *
 * 取值刻意保守：宁可多贴几次文本，也不要在密集场景反复 allocate。
 */
internal object DanmakuBudget {
    /** 非低内存设备的缓存张数基准，与历史行为一致。 */
    private const val CACHE_BASE = 48

    /** 低内存设备的上限：位图总量减半。 */
    private const val CACHE_LOW_RAM = 24

    /** 同屏超过这个条数视为高密度，缓存上限收紧。 */
    private const val DENSE_COUNT = 48

    /** 同屏极端密集，进一步收紧并降低单帧分配。 */
    private const val VERY_DENSE_COUNT = 80

    private const val CACHE_DENSE = 32
    private const val CACHE_VERY_DENSE = 24

    private const val WIDTH_BASE = 2048
    private const val WIDTH_DENSE = 1024

    @Volatile
    private var lowRam = false

    fun attach(context: Context) {
        lowRam = PlaybackTuning.isLowRamDevice(context)
    }

    /** 当前同屏 [activeCount] 条弹幕允许缓存多少张位图。 */
    fun maxCachedBitmaps(activeCount: Int): Int {
        val base = when {
            activeCount > VERY_DENSE_COUNT -> CACHE_VERY_DENSE
            activeCount > DENSE_COUNT -> CACHE_DENSE
            else -> CACHE_BASE
        }
        return if (lowRam) minOf(base, CACHE_LOW_RAM) else base
    }

    /** 单帧最多新建几张位图；极端密集时降到 1，避免一帧里连续分配。 */
    fun bitmapsPerFrame(activeCount: Int): Int =
        if (lowRam || activeCount > VERY_DENSE_COUNT) 1 else 2

    /** 单张位图最大宽度；极端密集时减半，内存直接省一半。 */
    fun maxBitmapWidth(activeCount: Int): Int =
        if (activeCount > VERY_DENSE_COUNT) WIDTH_DENSE else WIDTH_BASE
}
