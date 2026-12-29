package com.hongguo.api.service;

/**
 * 官网访客播放仍需读取页面中的嵌套 JSON。
 *
 * 移植参考：jackotom/hongguo-drama src/native/hongguo.js（GPL-3.0）。
 */
public final class WebSource {

    private WebSource() {}

    private static final String DEFAULT_ORIGIN = "https://hongguoduanju.com";

    /** 网页线路只认官网域名后缀，远程配置无法把「网页」指到别的主机。 */
    private static final String ALLOWED_SUFFIX = "hongguoduanju.com";

    private static volatile String siteOrigin = DEFAULT_ORIGIN;

    static String SITE_ORIGIN() {
        return siteOrigin;
    }

    /** 远程配置下发网页线路域名；不在官网后缀内的一律忽略。 */
    public static void applyRemoteOrigin(String rawHost) {
        String host = rawHost == null ? "" : rawHost.trim().toLowerCase(java.util.Locale.ROOT);
        host = host.replace("https://", "").replace("http://", "");
        int slash = host.indexOf('/');
        if (slash >= 0) host = host.substring(0, slash);
        if (host.isEmpty()) return;
        if (!host.equals(ALLOWED_SUFFIX) && !host.endsWith("." + ALLOWED_SUFFIX)) return;
        siteOrigin = "https://" + host;
    }

    /** 当前生效的网页线路地址，例如 https://hongguoduanju.com。 */
    public static String origin() {
        return siteOrigin;
    }

    /** 当前生效的网页线路主机名，用于 WebView 导航校验。 */
    public static String host() {
        return siteOrigin.replace("https://", "");
    }

    /** 从 openIdx 处的开括号做起平衡扫描，返回匹配闭括号下标（尊重字符串与转义）。 */
    static int matchBracket(String s, int openIdx, char open, char close) {
        int depth = 0;
        boolean inStr = false;
        for (int i = openIdx; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inStr) {
                if (c == '\\') { i++; continue; }
                if (c == '"') inStr = false;
                continue;
            }
            if (c == '"') { inStr = true; continue; }
            if (c == open) depth++;
            else if (c == close) {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }
}
