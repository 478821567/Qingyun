package com.hongguo.api.util;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Privacy-preserving events: never emits caller text, responses, URLs or identities. */
public final class Log {
    private Log() {}
    public static Charset consoleCharset() { return StandardCharsets.UTF_8; }
    public static void initEncoding() { /* Android owns stdout and logcat encoding. */ }
    public static void info(String message) { write("INFO", message); }
    public static void warn(String message) { write("WARN", message); }
    public static void error(String message) { write("ERROR", message); }

    /**
     * 带异常的 error：以前这里直接把 Throwable 丢掉，线上出现失败时只剩一行事件名，
     * 无法判断是超时、解析失败还是空指针，等于没有日志。现在把异常类型链和栈帧输出出去。
     *
     * 隐私边界不放宽：异常 message 可能夹带 URL、视频地址或身份串，所以只输出
     * 异常类名 + 栈帧（类名:方法名:行号），不输出 message 原文；需要全量堆栈时由
     * CrashLogger 写到 App 私有目录，仅在用户主动导出时才会离开设备。
     */
    public static void error(String message, Throwable t) {
        write("ERROR", message);
        if (t == null) return;
        StringBuilder sb = new StringBuilder("Hongguo [ERROR] exception ");
        Throwable cur = t;
        boolean first = true;
        for (int depth = 0; cur != null && depth < 8; depth++) {
            if (!first) sb.append(" <- caused by ");
            sb.append(cur.getClass().getName());
            first = false;
            cur = cur.getCause() == cur ? null : cur.getCause();
        }
        System.err.println(sb);
        StackTraceElement[] frames = t.getStackTrace();
        int limit = Math.min(frames == null ? 0 : frames.length, 24);
        for (int i = 0; i < limit; i++) {
            StackTraceElement f = frames[i];
            System.err.println("Hongguo [ERROR]   at " + f.getClassName() + "."
                    + f.getMethodName() + "(" + f.getFileName() + ":" + f.getLineNumber() + ")");
        }
    }
    private static void write(String level, String message) {
        String event = "core_event";
        if (message != null) {
            if (message.contains("签名")) event = "signature_event";
            else if (message.contains("缓存")) event = "cache_event";
            else if (message.contains("官网")) event = "web_source_event";
            else if (message.contains("风控")) event = "upstream_risk_event";
            else if (message.contains("登录")) event = "authentication_event";
            else if (message.contains("解密") || message.contains("mp4")) event = "media_event";
        }
        System.err.println("Hongguo [" + level + "] " + event);
    }
    public static String env(String name, String def) {
        try {
            String value = System.getProperty(name);
            if (value == null || value.trim().isEmpty()) value = System.getenv(name);
            return value == null || value.trim().isEmpty() ? def : value.trim();
        } catch (SecurityException ignored) { return def; }
    }
    public static int envInt(String name, int def) {
        try { return Integer.parseInt(env(name, "")); }
        catch (NumberFormatException ignored) { return def; }
    }
    public static boolean envBool(String name, boolean def) {
        String value = env(name, null);
        if (value == null) return def;
        value = value.toLowerCase(Locale.ROOT);
        return value.equals("1") || value.equals("true") || value.equals("yes") || value.equals("on");
    }
}
