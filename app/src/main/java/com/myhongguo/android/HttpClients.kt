// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * 全应用共享的 OkHttp 底座。
 *
 * 每个 OkHttpClient 实例都自带独立的连接池、调度线程和 DNS 缓存：各处各 new 一个，等于同时
 * 挂着好几套连接池与线程（每个实例对同一域名都要重新握手），既费内存也让连接复用失效。
 * 这里只提供一个不可变的默认底座，业务侧用 `baseHttpClient.newBuilder()` 派生自己的
 * 超时/重定向策略——派生实例与原实例共享连接池和线程，成本几乎为零。
 *
 * 约定：新代码不要再直接 `OkHttpClient.Builder()`，统一从这里派生。
 */
internal val baseHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        // 与 OkHttp 默认值保持一致，显式写出来只是为了让人一眼看到底座的口径。
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
}
