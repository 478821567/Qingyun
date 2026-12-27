package com.myhongguo.android

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build

/**
 * 播放缓冲的运行期自适应。
 *
 * 缓冲目标值是「稳态内存占用」与「弱网抗卡能力」之间的取舍：
 * - 低内存设备（isLowRamDevice）本身可用堆就小，24MB 的前向缓冲会把整个进程推到 GC 边缘，
 *   减半后抗卡能力略降，但换来的是不再频繁 GC 抖动；
 * - 移动数据下用户付的是流量，而缓冲的一大半是「下一集开头」这种当下用不到的预读，
 *   打个六折对观感没有影响，却能实打实少花流量。
 *
 * 只在创建播放器时计算一次，不参与每帧逻辑。
 */
internal object PlaybackTuning {
    /** 低内存设备的目标缓冲除数。 */
    private const val LOW_RAM_DIVISOR = 2

    /** 移动数据下保留的目标缓冲百分比。 */
    private const val METERED_PERCENT = 60

    /** 再省也不能低于这个值，否则起播后立刻又要开始等数据。 */
    private const val MIN_TARGET_BUFFER_BYTES = 4 * 1024 * 1024

    /** 正片播放器的目标缓冲字节数。 */
    fun playerTargetBufferBytes(context: Context): Int =
        scale(context, DynamicLoadControl.PLAYER_TARGET_BUFFER_BYTES)

    /** 预览播放器的目标缓冲字节数。 */
    fun previewTargetBufferBytes(context: Context): Int =
        scale(context, DynamicLoadControl.PREVIEW_TARGET_BUFFER_BYTES)

    fun isLowRamDevice(context: Context): Boolean =
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true

    /** 当前网络是否按流量计费（移动数据、部分热点）。判断不出来时按「不是」处理，保持原预算。 */
    fun isMeteredNetwork(context: Context): Boolean {
        // NET_CAPABILITY_NOT_METERED 是 API 28 才有的常量，低版本系统上无法判断，直接不降档。
        if (Build.VERSION.SDK_INT < 28) return false
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork ?: return false) ?: return false
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        return !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    private fun scale(context: Context, baseBytes: Int): Int {
        var bytes = baseBytes
        if (isMeteredNetwork(context)) bytes = bytes * METERED_PERCENT / 100
        if (isLowRamDevice(context)) bytes /= LOW_RAM_DIVISOR
        return bytes.coerceAtLeast(MIN_TARGET_BUFFER_BYTES)
    }
}
