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
import com.myhongguo.android.source.MainlineState
import com.myhongguo.android.source.PlaybackProviders
import com.myhongguo.android.source.PrefsPlaybackHealthStore
import com.myhongguo.android.source.myline.MylineSource
import java.security.SecureRandom
import com.hongguo.api.playback.Signer as MainlinePlaybackSigner
import com.myhongguo.android.source.myline.playback.AndroidPlaybackProfile as MylinePlaybackProfile
import com.myhongguo.android.source.myline.playback.Signer as MylinePlaybackSigner

class HongguoApplication : Application() {
    /** The media and account requesters share lifecycle, never credentials or device identity. */
    val accountRepository: AccountRepository by lazy { AccountRepository(this) }

    override fun onCreate() {
        super.onCreate()
        // 崩溃黑匣子必须最先装上：后面任何一步初始化炸掉都要留下堆栈，否则只表现为"打开就闪退"。
        CrashLogger.install(this)
        // 占位设备身份的告警出口：两条线路的签名一旦退回到共享静态 iid/device_id（调用方漏传
        // 身份），就在这里留一条 WARN 记录，线上可据此定位漏传的调用点；行为不变，不中断播放。
        MainlinePlaybackSigner.placeholderIdentityWarning = { message -> Log.warn(message) }
        MylinePlaybackSigner.placeholderIdentityWarning = { message -> Log.warn(message) }
        val preferences = getSharedPreferences("installation", MODE_PRIVATE)
        val deviceId = preferences.getString("device_id", null) ?: run {
            val random = SecureRandom()
            val number = (random.nextLong().ushr(1) % 9_000_000_000_000_000L) + 1_000_000_000_000_000L
            number.toString().also { preferences.edit().putString("device_id", it).apply() }
        }
        val hardware = AndroidPlaybackProfile.Hardware(Build.MODEL, Build.BRAND, Build.MANUFACTURER)
        AndroidPlaybackProfile.setCurrentHardware(hardware)
        val config = assets.open("upstream.json").bufferedReader().use { it.readText() }
        // 主线路初始化以前是裸调用：一旦 upstream.json 有变动或身份文件损坏，异常会直接从
        // onCreate 抛到主线程，App 开局即崩且没有任何可查线索。现在失败只降级主线路，
        // 其余线路（MYLINE / OFFICIAL）仍可用，并把失败原因写进黑匣子。
        runCatching {
            Config.initialize(config, cacheDir.resolve("media").absolutePath, deviceId, hardware)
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
        initializeMylineLine(config)
        // 取源健康度落盘：冷启动后仍知道哪条线路最近能用，第一次播放不必按登记顺序
        // 把已失效的线路先等一轮超时。
        PlaybackProviders.attachHealthStore(PrefsPlaybackHealthStore(this))
        // 播放诊断：设置页里的「播放诊断」直接读这份环形记录，出问题不必连电脑抓 logcat。
        PlaybackDiag.attach(this)
        registerActivityLifecycleCallbacks(RecommendationVisibility())
    }

    /**
     * 线路 2（MYLINE）与线路 3（OFFICIAL）使用一份与线路 1 完全独立的协议副本，
     * 因此它有自己的配置、硬件描述和匿名设备身份，必须单独初始化：
     * 目录、身份文件都与线路 1 分开，避免两条线路并发注册同一个设备身份。
     */
    private fun initializeMylineLine(config: String) {
        val mylineHardware = MylinePlaybackProfile.Hardware(Build.MODEL, Build.BRAND, Build.MANUFACTURER)
        val deviceId = getSharedPreferences("installation", MODE_PRIVATE)
            .getString("device_id", null) ?: return
        MylineSource.initialize(
            noBackupDirectory = noBackupFilesDir,
            configJson = config,
            cacheDirectory = cacheDir.resolve("myline-media"),
            deviceId = deviceId,
            hardware = mylineHardware,
        )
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
