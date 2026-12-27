// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android.source.myline

import com.myhongguo.android.source.myline.playback.AndroidPlaybackProfile
import com.myhongguo.android.source.myline.service.AppSource
import com.myhongguo.android.source.myline.service.MylineBridge
import com.myhongguo.android.source.myline.service.Stream
import com.myhongguo.android.source.myline.util.Config
import java.io.File

/**
 * 线路 2（MYLINE：自维护 API 快照）与线路 3（OFFICIAL：官网游客链路）的统一门面。
 *
 * ## 为什么是「快照 + 补丁」
 * 本包是从 OOIUA 上游整体复制并冻结的一份协议实现，与上游 `com.hongguo.api`
 * 完全独立编译、独立初始化、独立存放设备身份。上游每天变化时只影响线路 1，
 * MYLINE 仍然可用；只有上游出现协议级破坏性改动时，才需要人工在本包内打补丁
 * （通常只是签名/设备字段几处），不需要重新移植整个实现。
 *
 * ## 身份隔离
 * 两条线路各自注册匿名设备身份，落盘在不同文件（见 PlaybackIdentityCache）
 * 且位于不同目录，避免同一设备身份被两条线路并发注册而触发风控。
 *
 * ## 本文件是唯一维护入口
 * 补丁时优先只改本包内被上游改动的文件，不要改本文件的公开签名；
 * 壳层只依赖 [available] / [apiFetch] / [officialFetch] 三个入口。
 */
object MylineSource {
    /**
     * 官网链路自身有 6 秒单请求上限，整体预算给到 8 秒足够跑完页面 + 模型两次请求。
     * 取源调度层已经并行探路并封顶整轮 12 秒，这条线路不再预留 15 秒的长尾：
     * 官网链路慢到 8 秒还不出结果时，用户等下去也不会有更好的结果。
     */
    private const val OFFICIAL_BUDGET_MS = 8_000L

    @Volatile
    private var ready = false

    /** 是否已完成初始化；未初始化时 MYLINE 线路不参与取源与回退。 */
    val available: Boolean get() = ready

    /**
     * 初始化 MYLINE 副本的运行环境。必须在任何 [apiFetch] 之前调用一次。
     *
     * @param noBackupDirectory 应用私有 no-backup 目录（设备身份落盘根目录）
     * @param configJson        上游协议配置（与线路 1 共用同一份 assets/upstream.json）
     * @param cacheDirectory    本线路独立的数据目录，避免与线路 1 的缓存互相污染
     * @param deviceId          安装级设备编号
     */
    @Synchronized
    fun initialize(
        noBackupDirectory: File,
        configJson: String,
        cacheDirectory: File,
        deviceId: String,
        hardware: AndroidPlaybackProfile.Hardware,
    ) {
        if (ready) return
        try {
            AndroidPlaybackProfile.setCurrentHardware(hardware)
            cacheDirectory.mkdirs()
            Config.initialize(configJson, cacheDirectory.absolutePath, deviceId, hardware)
            val identityDirectory = File(noBackupDirectory, "myline")
            identityDirectory.mkdirs()
            AppSource.initializePlaybackIdentityStorage(identityDirectory, hardware)
            ready = true
        } catch (failure: Exception) {
            // 备用线路初始化失败只降级这条线路，绝不能把整个 App 的启动流程带崩：
            // 此时 available 保持 false，调度层会直接跳过 MYLINE / OFFICIAL。
            android.util.Log.w("MylineSource", "MYLINE 线路初始化失败，已降级", failure)
        }
    }

    /** 线路 2：自维护 API 快照取源，逐步重放上游 App 直连接口。 */
    @Throws(Exception::class)
    fun apiFetch(vid: String, quality: String, seriesId: String?): Stream.VideoTrack {
        check(ready) { "MYLINE 线路尚未初始化" }
        return AppSource.fetch(vid, quality, seriesId)
    }

    /**
     * 线路 3：官网游客链路取源。
     *
     * 官网只对匿名访客开放每部剧的部分分集，且需要剧集编号才能拼接播放页，
     * 因此 [seriesId] 缺失时直接失败，交由调度层回落其它线路。
     */
    @Throws(Exception::class)
    fun officialFetch(vid: String, quality: String, seriesId: String?): Stream.VideoTrack {
        check(ready) { "OFFICIAL 线路尚未初始化" }
        require(!seriesId.isNullOrBlank()) { "官网线路需要剧集编号才能取源" }
        return MylineBridge.official(seriesId, vid, OFFICIAL_BUDGET_MS)
    }
}
