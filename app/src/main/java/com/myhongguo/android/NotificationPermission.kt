package com.myhongguo.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/**
 * 通知权限的单一入口。
 *
 * 播放保活由 [BackgroundPlaybackService] 的前台服务与 WakeLock 承担，通知权限只决定
 * 通知栏/锁屏播控、离线下载与版本更新提示能不能显示。所以这里不在冷启动时弹系统框，
 * 只在真正需要通知的入口（开启后台播放、首次离线下载）发出请求，由 Activity 侧先给出
 * App 内说明，再决定是否拉起系统权限对话框。
 */
object NotificationPermission {
    private const val FILE = "notification_permission"
    private const val KEY_ASKED = "asked"

    private val _requests = MutableSharedFlow<Unit>(extraBufferCapacity = 8)

    /** 需要通知能力的入口调用它即可，弹不弹、怎么弹由 Activity 侧统一判断。 */
    val requests: SharedFlow<Unit> = _requests

    fun request() {
        _requests.tryEmit(Unit)
    }

    fun isSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun isGranted(context: Context): Boolean {
        if (!isSupported()) return true
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    /** 是否已经向用户解释并请求过一次，避免反复打扰。 */
    fun hasAsked(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY_ASKED, false)

    fun markAsked(context: Context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(KEY_ASKED, true).apply()
    }
}
