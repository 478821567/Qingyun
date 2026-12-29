package com.myhongguo.android

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import com.hongguo.account.AccountRepository
import com.hongguo.api.playback.AndroidPlaybackProfile
import com.hongguo.api.service.AppSource
import com.hongguo.api.service.PlaybackDevice
import com.hongguo.api.util.Config
import com.hongguo.api.util.Log
import com.myhongguo.android.config.RemoteConfigRepository
import com.myhongguo.android.source.MainlineState
import com.myhongguo.android.source.PlaybackProviders
import com.myhongguo.android.source.PrefsPlaybackHealthStore
import java.security.SecureRandom
import com.hongguo.api.playback.Signer as MainlinePlaybackSigner

class HongguoApplication : Application() {
    /** The media and account requesters share lifecycle, never credentials or device identity. */
    val accountRepository: AccountRepository by lazy { AccountRepository(this) }

    override fun onCreate() {
        super.onCreate()
        // 崩溃黑匣子必须最先装上：后面任何一步初始化炸掉都要留下堆栈，否则只表现为"打开就闪退"。
        CrashLogger.install(this)
        // 占位设备身份的告警出口：签名一旦退回到共享静态 iid/device_id（调用方漏传身份），
        // 就在这里留一条 WARN 记录，线上可据此定位漏传的调用点；行为不变，不中断播放。
        MainlinePlaybackSigner.placeholderIdentityWarning = { message -> Log.warn(message) }
        val preferences = getSharedPreferences("installation", MODE_PRIVATE)
        val deviceId = preferences.getString("device_id", null) ?: run {
            val random = SecureRandom()
            val number = (random.nextLong().ushr(1) % 9_000_000_000_000_000L) + 1_000_000_000_000_000L
            number.toString().also { preferences.edit().putString("device_id", it).apply() }
        }
        val hardware = AndroidPlaybackProfile.Hardware(Build.MODEL, Build.BRAND, Build.MANUFACTURER)
        AndroidPlaybackProfile.setCurrentHardware(hardware)
        // 远程配置接管接口主机、接口路径与协议版号：先套本地缓存，再后台拉远端。
        // 任何异常都只降级配置，不允许拖垮启动。
        runCatching { RemoteConfigRepository.install(this) }
            .onFailure { failure -> Log.warn("远程配置初始化失败: " + failure.javaClass.name) }
        // upstream.json 一旦没打进包或内容损坏，这行会在 onCreate 里把异常抛到主线程，
        // 开局即崩且没有任何可查线索；读取失败在这里就地收口，降级成「主线路不可用」，
        // 官网线路仍可播放，失败原因写进黑匣子。
        val config = runCatching {
            assets.open("upstream.json").bufferedReader().use { it.readText() }
        }.onFailure { failure ->
            CrashLogger.updatePlayback(
                stage = "upstream-config-read-failed",
                extra = failure.javaClass.name,
            )
        }.getOrNull()
        // 主线路初始化以前是裸调用：一旦 upstream.json 有变动或身份文件损坏，异常会直接从
        // onCreate 抛到主线程，App 开局即崩且没有任何可查线索。现在失败只降级主线路，
        // 官网线路（OFFICIAL）仍可用，并把失败原因写进黑匣子。
        runCatching {
            // config 为 null 说明上面读取已失败，走同一条降级路径，不再往下初始化。
            Config.initialize(
                config ?: error("upstream.json 不可用"),
                cacheDir.resolve("media").absolutePath,
                deviceId,
                hardware,
            )
            AppSource.initializePlaybackIdentityStorage(noBackupFilesDir, hardware)
            PlaybackDevice.initializeRecommendationIdentityStorage(noBackupFilesDir, hardware)
        }.onFailure { failure ->
            MainlineState.available = false
            com.hongguo.api.util.Log.error("主线路初始化失败", failure)
            CrashLogger.updatePlayback(
                stage = "mainline-init-failed",
                extra = failure.javaClass.name,
            )
        }
        // 取源健康度落盘：冷启动后仍知道哪条线路最近能用，第一次播放不必按登记顺序
        // 把已失效的线路先等一轮超时。
        PlaybackProviders.attachHealthStore(PrefsPlaybackHealthStore(this))
        // 播放诊断：设置页里的「播放诊断」直接读这份环形记录，出问题不必连电脑抓 logcat。
        PlaybackDiag.attach(this)
        registerActivityLifecycleCallbacks(RecommendationVisibility())
    }

    private class RecommendationVisibility : Application.ActivityLifecycleCallbacks {
        private val visibleActivities = mutableSetOf<Activity>()

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            // Allow initial recommendation loading before the first Activity reaches onStart.
            markVisible(activity)
        }

        override fun onActivityStarted(activity: Activity) = markVisible(activity)
        override fun onActivityStopped(activity: Activity) = markHidden(activity)
        override fun onActivityDestroyed(activity: Activity) = markHidden(activity)
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

        private fun markVisible(activity: Activity) {
            // The isolated login process only hosts its WebView.
            if (activity is OfficialLoginActivity) return
            if (visibleActivities.add(activity) && visibleActivities.size == 1) {
                PlaybackDevice.setRecommendationForeground(true)
            }
        }

        private fun markHidden(activity: Activity) {
            if (visibleActivities.remove(activity) && visibleActivities.isEmpty()) {
                PlaybackDevice.setRecommendationForeground(false)
            }
        }
    }
}
