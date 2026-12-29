// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android.config

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/** 读本机已安装的官方红果 App 版本号，用来自动跟随官方的版本门槛。 */
internal object OfficialAppVersion {
    /** 官方红果短剧包名。 */
    const val OFFICIAL_PACKAGE = "com.phoenix.read"

    /** 官方 App 的版本信息。 */
    data class Version(val versionCode: String, val versionName: String)

    /** 未安装或不可见时返回 null，调用方沿用原版本号。 */
    fun read(context: Context): Version? = runCatching {
        val manager = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.getPackageInfo(OFFICIAL_PACKAGE, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            manager.getPackageInfo(OFFICIAL_PACKAGE, 0)
        }
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        Version(code.toString(), info.versionName.orEmpty())
    }.getOrNull()
}
