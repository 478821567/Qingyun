// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android.source.myline.service;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * MYLINE 自维护副本的对外桥接。
 *
 * <p>副本内的 {@link PublicEpisodeSource#fetch} 是包私有入口，壳层的 OFFICIAL 线路
 * 需要走同一份协议代码，因此在这里暴露一个 public 方法，避免壳层使用反射
 * （反射在 R8 全量混淆下容易失效）。本类只做转发，不含任何协议逻辑。</p>
 */
public final class MylineBridge {
    private MylineBridge() {}

    /** 官网游客链路：只解析官网对匿名访客开放的那一集片源。 */
    public static Stream.VideoTrack official(String seriesId, String vid, long budgetMs) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(budgetMs);
        return PublicEpisodeSource.fetch(seriesId, vid, deadline);
    }
}
