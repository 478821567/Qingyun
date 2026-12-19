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
import com.myhongguo.android.source.myline.MylineSource
import com.myhongguo.android.source.myline.playback.AndroidPlaybackProfile as MylinePlaybackProfile
import java.security.SecureRandom

class HongguoApplication : Application() {
    /** The media and account requesters share lifecycle, never credentials or device identity. */
    val accountRepository: AccountRepository by lazy { AccountRepository(this) }

    override fun onCreate() {
        super.onCreate()
        val preferences = getSharedPreferences("installation", MODE_PRIVATE)
        val deviceId = preferences.getString("device_id", null) ?: run {
            val random = SecureRandom()
            val number = (random.nextLong().ushr(1) % 9_000_000_000_000_000L) + 1_000_000_000_000_000L
            number.toString().also { preferences.edit().putString("device_id", it).apply() }
        }
        val hardware = AndroidPlaybackProfile.Hardware(Build.MODEL, Build.BRAND, Build.MANUFACTURER)
        AndroidPlaybackProfile.setCurrentHardware(hardware)
        val config = assets.open("upstream.json").bufferedReader().use { it.readText() }
        Config.initialize(config, cacheDir.resolve("media").absolutePath, deviceId, hardware)
        AppSource.initializePlaybackIdentityStorage(noBackupFilesDir, hardware)
        PlaybackDevice.initializeRecommendationIdentityStorage(noBackupFilesDir, hardware)
        initializeMylineLine(config)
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
