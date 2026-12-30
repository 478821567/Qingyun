#!/usr/bin/env bash
# 上游 api 补丁生效断言（配合 scripts/patch-upstream-api.sh 使用）
#
# 为什么需要这一步：patch-upstream-api.sh 是幂等脚本，锚点匹配不到就「跳过且不失败」。
# 上游自己修好时跳过是对的；但上游改了实现、锚点失效时同样静默跳过，
# sync 流程随后照常提交，把「没打补丁的上游代码」直接推上 main——
# 缺陷就这么悄悄回到主干，而工作流全程绿灯。
#
# 这里用「补丁生效后的代码特征」反向校验。任一缺失即 ::error:: 并以非零退出，
# 让同步流程停在提交之前，main 保持原样，等人工确认锚点后再放行。
#
# 用法：scripts/verify-upstream-patches.sh [api 目录]
#   默认 app/src/main/java/com/hongguo/api

set -euo pipefail

API_DIR="${1:-app/src/main/java/com/hongguo/api}"

if [ ! -d "$API_DIR" ]; then
  echo "::error::补丁断言失败：api 目录不存在（$API_DIR），上游目录结构可能已变化。"
  exit 1
fi

FAILED=0

require() {
  local file="$1"
  local pattern="$2"
  local label="$3"
  if [ ! -f "$file" ]; then
    echo "::error::补丁断言失败：$label 的目标文件不存在（$file）。"
    FAILED=1
    return
  fi
  if ! grep -qF -- "$pattern" "$file"; then
    echo "::error::补丁断言失败：$label 未生效，$file 中找不到「$pattern」。上游实现可能已变化，需确认补丁锚点后再同步。"
    FAILED=1
    return
  fi
  echo "补丁生效：$label"
}

# H2 util/Http.java：readAll 必须用 != -1 判流结束，否则 0 字节返回会被当成流结束。
require "$API_DIR/util/Http.java" "n = in.read(buf)) != -1" "H2 响应截断"
# H3 util/Json.java：递归解析必须有深度上限，否则畸形 JSON 打成 StackOverflowError。
require "$API_DIR/util/Json.java" "MAX_DEPTH" "H3 JSON 递归深度上限"
# M10 playback/Signer.kt：占位身份回退必须有告警出口，否则多台装机共用同一 iid 无人知晓。
require "$API_DIR/playback/Signer.kt" "placeholderIdentityWarning" "M10 签名占位身份告警"
# P1 service/PublicEpisodeSource.java：官网游客解析入口必须对壳层可见，否则得在 api 之外再冻一份副本。
require "$API_DIR/service/PublicEpisodeSource.java" "public static Stream.VideoTrack fetch(String seriesId, String vid, long deadlineNanos)" "P1 官网入口可见性"

# P2 本地定制文件：远程配置要能改版号 / 主机 / 接口路径 / 网页域名，
# 全靠下面这几个入口方法。它们被上游覆盖冲掉时壳层有 7 处引用直接编译失败，
# 所以逐个断言，缺任何一个都停在提交之前，main 保持可用。
require "$API_DIR/service/WebSource.java" "public static void applyRemoteOrigin(String rawHost)" "P2 网页域名可配置"
require "$API_DIR/service/WebSource.java" "static String SITE_ORIGIN()" "P2 网页域名取值入口"
require "$API_DIR/service/AppSource.java" "public static void applyRemoteHosts(List<String> hosts)" "P2 接口主机可配置"
require "$API_DIR/service/AppSource.java" "public static void applyRemoteEndpoints(String multiVideoModel, String videoModel)" "P2 接口路径可配置"
require "$API_DIR/service/AppSource.java" "public static void refreshIdentityConstants()" "P2 版号刷新入口"
require "$API_DIR/playback/AndroidPlaybackProfile.java" "public static void applyVersionOverride(String code, String name)" "P2 版号可覆盖"
require "$API_DIR/playback/VendorConstants.kt" "get() = AndroidPlaybackProfile.USER_AGENT" "P2 UA 跟随版号"
require "$API_DIR/service/PublicEpisodeSource.java" "WebSource.SITE_ORIGIN()" "P2 官网入口走可配域名"

if [ "$FAILED" -ne 0 ]; then
  echo "::error::上游 api 补丁校验未通过，本次同步已终止，main 未被改动。"
  exit 1
fi

echo "上游 api 补丁校验通过（H2 / H3 / M10 / P1 均已生效）。"
