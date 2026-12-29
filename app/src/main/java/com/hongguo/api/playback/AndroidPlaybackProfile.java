// SPDX-License-Identifier: GPL-3.0-only
package com.hongguo.api.playback;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Anonymous Android protocol template with per-installation hardware labels for native playback.
 * Protocol fields are aligned with Amor5207/lvguo-core 98e13a6 (core 1.1.9).
 */
public final class AndroidPlaybackProfile {
    private AndroidPlaybackProfile() {}
    /**
     * 内置协议版本号候选：远程配置与本机官方 App 都取不到时的兜底顺序。
     * 只在重建 APK 时才需要动这里，日常改版号走 {@link #applyVersionOverride}。
     */
    public static final String[] VERSION_CODE_CANDIDATES = {"74332", "75232", "76600", "72232"};
    public static final String[] VERSION_NAME_CANDIDATES = {"7.4.3.32", "7.5.2.32", "7.6.6.32", "7.2.2.32"};

    /** 当前生效的协议版本号；启动时由远程配置或本机官方 App 覆盖。 */
    public static volatile String VERSION_CODE = VERSION_CODE_CANDIDATES[0];
    public static volatile String VERSION_NAME = VERSION_NAME_CANDIDATES[0];
    public static final String CHANNEL = "vivo_8662_64";
    public static final String MODEL = "PGT-AN10";
    public static final String BRAND = "HONOR";
    public static final String OS_VERSION = "12";
    public static final int OS_API = 31;
    public static final int DPI = 280;
    public static final String BUILD = "V417IR";
    public static final String ROM_VERSION = BUILD + "+release-keys";
    public static volatile String USER_AGENT = buildUserAgent(MODEL);

    /** 按当前生效的版本号拼出播放 UA；版本号一变就必须重新生成。 */
    private static String buildUserAgent(String model) {
        return "com.phoenix.read/" + VERSION_CODE + " (Linux; U; Android " + OS_VERSION
                + "; zh_CN_#Hans; " + model + "; Build/" + BUILD + ";tt-ok/3.12.13.20)";
    }

    /**
     * 运行时覆盖协议版本号：远程配置、或本机已装官方 App 读到的版本号都从这里进来。
     * code 必须是纯数字，否则整次覆盖被忽略，避免坏配置把 UA 拼坏后所有请求一起失效。
     */
    public static void applyVersionOverride(String code, String name) {
        if (code == null) return;
        String trimmedCode = code.trim();
        if (!trimmedCode.matches("\\d{4,9}")) return;
        String trimmedName = name == null ? "" : name.trim();
        String resolvedName = trimmedName.isEmpty() ? trimmedCode : trimmedName;
        if (trimmedCode.equals(VERSION_CODE) && resolvedName.equals(VERSION_NAME)) return;
        VERSION_CODE = trimmedCode;
        VERSION_NAME = resolvedName;
        USER_AGENT = buildUserAgent(MODEL);
        Hardware hardware = localHardware;
        if (hardware != null) hardware.refreshUserAgent();
    }
    public static final Hardware DEFAULT_HARDWARE = new Hardware(MODEL, BRAND, BRAND);
    private static volatile Hardware localHardware;

    /** Configures the runtime local device labels once from Android Application startup. */
    public static void setCurrentHardware(Hardware hardware) {
        localHardware = hardware;
    }

    /** Returns the configured local hardware, or null in headless/JVM test environments. */
    public static Hardware localHardware() {
        return localHardware;
    }

    /** Returns the configured local hardware, falling back to DEFAULT_HARDWARE in tests. */
    public static Hardware currentHardware() {
        Hardware current = localHardware;
        return current != null ? current : DEFAULT_HARDWARE;
    }

    /** Builds the playback User-Agent matching the device_type present in values, or DEFAULT_HARDWARE. */
    public static String userAgent(Map<String, String> values) {
        String model = values == null ? null : values.get("device_type");
        if (model == null || model.trim().isEmpty() || MODEL.equals(model)) return USER_AGENT;
        String safe = Hardware.reportedValue(model);
        return "com.phoenix.read/" + VERSION_CODE + " (Linux; U; Android " + OS_VERSION
                + "; zh_CN_#Hans; " + Hardware.headerModel(safe) + "; Build/" + BUILD + ";tt-ok/3.12.13.20)";
    }

    /** The three Build labels, without hardware serial numbers or Android IDs. */
    public static final class Hardware {
        public final String model;
        public final String brand;
        public final String manufacturer;
        private volatile String userAgent;

        public Hardware(String model, String brand, String manufacturer) {
            this.model = reportedValue(model);
            this.brand = reportedValue(brand);
            this.manufacturer = reportedValue(manufacturer);
            this.userAgent = buildUserAgent(headerModel(this.model));
        }

        public String userAgent() {
            return userAgent;
        }

        /** 版本号被远程配置改写后，重算这个实例缓存的 UA。 */
        void refreshUserAgent() {
            this.userAgent = buildUserAgent(headerModel(model));
        }

        public static String reportedValue(String value) {
            if (value == null || value.trim().isEmpty() || value.length() > 128
                    || value.chars().anyMatch(c -> c < 32 || c == 127)) return "unknown";
            return value;
        }

        public static String headerModel(String value) {
            if (value.chars().allMatch(c -> c < 127)) return value;
            try {
                return URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20");
            } catch (java.io.UnsupportedEncodingException e) {
                throw new AssertionError(e);
            }
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof Hardware)) return false;
            Hardware hardware = (Hardware) other;
            return model.equals(hardware.model) && brand.equals(hardware.brand)
                    && manufacturer.equals(hardware.manufacturer);
        }

        @Override public int hashCode() {
            return Objects.hash(model, brand, manufacturer);
        }
    }

    /** Fresh ordered map: callers may append identity without mutating the shared profile. */
    public static LinkedHashMap<String, String> query() {
        return query(DEFAULT_HARDWARE);
    }

    public static LinkedHashMap<String, String> query(Hardware hardware) {
        LinkedHashMap<String, String> q = new LinkedHashMap<>();
        q.put("device_platform", "android"); q.put("os", "android"); q.put("ssmix", "a");
        q.put("channel", CHANNEL); q.put("aid", "8662"); q.put("app_name", "novelread");
        q.put("version_code", VERSION_CODE); q.put("version_name", VERSION_NAME);
        q.put("manifest_version_code", VERSION_CODE); q.put("update_version_code", VERSION_CODE);
        q.put("resolution", "1920*1080"); q.put("dpi", String.valueOf(DPI));
        q.put("device_type", hardware.model); q.put("device_brand", hardware.brand); q.put("language", "zh");
        q.put("os_api", String.valueOf(OS_API)); q.put("os_version", OS_VERSION); q.put("ac", "wifi");
        q.put("host_abi", "arm64-v8a"); q.put("dragon_device_type", "phone"); q.put("pv_player", VERSION_CODE);
        q.put("compliance_status", "0"); q.put("need_personal_recommend", "1"); q.put("player_so_load", "1");
        q.put("is_android_pad_screen", "0"); q.put("rom_version", ROM_VERSION);
        return q;
    }

    /** Read the final encoded query used by legacy signers; absent fields use the shared profile. */
    public static String queryValue(String query, String name) {
        for (String part : query.split("&")) {
            int eq = part.indexOf('=');
            if (eq >= 0 && part.substring(0, eq).equals(name)) {
                try { return URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8.name()); }
                catch (java.io.UnsupportedEncodingException e) { throw new AssertionError(e); }
            }
        }
        return query().getOrDefault(name, "");
    }
}
