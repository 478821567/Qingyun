#!/usr/bin/env bash
# P0 本地定制保护：必须在打补丁之前执行。
#
# 远程配置能改「版号 / 接口主机 / 接口路径 / 网页域名」，靠的是下面 5 个 api 文件里的
# 入口方法（AppSource.applyRemoteHosts / WebSource.applyRemoteOrigin /
# AndroidPlaybackProfile.applyVersionOverride / VendorConstants 的 UA getter）。
# 上游整目录覆盖会把这些方法冲掉，而壳层有 7 处引用它们 —— 结果就是同步成功了、
# APK 构建却编译失败。这里在覆盖之后立刻回滚成 HEAD 版本：
# 这 5 个文件的改动一律以本地定制为准，上游对它们的变更需要人工核对后再合入。
KEEP_LOCAL_FILES=(
  "service/AppSource.java"
  "service/WebSource.java"
  "service/PublicEpisodeSource.java"
  "playback/AndroidPlaybackProfile.java"
  "playback/VendorConstants.kt"
)
API_DIR="${1:-app/src/main/java/com/hongguo/api}"
REPO_ROOT="$(git rev-parse --show-toplevel 2>/dev/null || pwd)"
for keep_file in "${KEEP_LOCAL_FILES[@]}"; do
  if git -C "$REPO_ROOT" cat-file -e "HEAD:${API_DIR}/${keep_file}" 2>/dev/null; then
    git -C "$REPO_ROOT" checkout HEAD -- "${API_DIR}/${keep_file}"
    echo "保留本地定制：${keep_file}"
  else
    echo "::error::本地定制文件在 HEAD 中不存在：${keep_file}，同步终止。" >&2
    exit 1
  fi
done

# 上游 api 补丁注入（H2 响应截断 / H3 JSON 递归深度 / M10 签名占位身份 / P1 官网入口可见性）
#
# 背景：线路 1（OOIUA）的 api 目录每天被 sync-upstream-api.yml 用上游文件整目录覆盖，
# 本地手改会在下一次同步后消失。这里把几处已确认的修复做成"同步后幂等重放"：
# 包名归一化之后调用本脚本，补丁命中即写入，未命中（上游已修）就跳过，绝不失败。
#
#   H2 util/Http.java：readAll 用 `while ((n = in.read(buf)) > 0)` 判结束，
#      read 返回 0 时会提前退出循环，把被截断的响应当完整响应交给解析层。
#      正确写法是 `!= -1` 判结束，并且对 0 字节返回 `continue`。
#   H3 util/Json.java：parseValue/parseObj/parseArr 互相递归但没有深度上限，
#      上游返回畸形 JSON（被劫持、截断后拼接、错误页 HTML 伪装）会打成 StackOverflowError。
#      这里补 MAX_DEPTH=64。
#   M10 playback/Signer.kt：签名在调用方没传身份时静默回退到 VendorConstants 里的共享静态
#      iid/device_id，服务端会把多台装机当成同一台（风控、限流、弹幕子集分配都受影响）。
#      这里只注入一次告警出口，不改签名结果：应用层接管后写 WARN 日志，未接管则静默。
#   P1 service/PublicEpisodeSource.java：官网游客解析入口原本是包私有静态方法，壳层的
#      OFFICIAL 线路在 api 目录之外，无法直接复用；这里放开为 public，避免在壳层再维护
#      一份官网解析副本（副本会随上游改版逐渐失效）。
#
# 用法：scripts/patch-upstream-api.sh [api 目录]
#   默认 app/src/main/java/com/hongguo/api

set -euo pipefail

API_DIR="${1:-app/src/main/java/com/hongguo/api}"

if [ ! -d "$API_DIR" ]; then
  echo "::warning::补丁注入的目标目录不存在：$API_DIR"
  exit 0
fi

python3 - "$API_DIR" <<'PY'
import pathlib
import sys

root = pathlib.Path(sys.argv[1])

H2_OLD = '''            while ((n = in.read(buf)) > 0) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("请求已取消");
                if (System.nanoTime() > deadline) throw new SocketTimeoutException("网络请求超时");
                if (bos.size() > 8 * 1024 * 1024 - n) throw new IOException("响应超过大小限制");
'''

H2_NEW = '''            // 必须用 != -1 判定结束：read 返回 0 只代表本次没读到字节，不代表流结束，
            // 用 > 0 会在 0 字节返回时提前退出，把被截断的响应当成完整响应交给解析层。
            while ((n = in.read(buf)) != -1) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("请求已取消");
                if (System.nanoTime() > deadline) throw new SocketTimeoutException("网络请求超时");
                if (n == 0) continue;
                if (bos.size() > 8 * 1024 * 1024 - n) throw new IOException("响应超过大小限制");
'''

# H3 拆成若干条互不重叠的定点替换，全部命中才算注入成功，避免只改一半留下编译不过的文件。
H3_PATCHES = [
    (
        '''        Object parseValue() {
            skipWs();''',
        '''        private static final int MAX_DEPTH = 64;

        Object parseValue() {
            return parseValue(0);
        }

        /**
         * 带嵌套层级的解析入口。上游返回畸形内容（被劫持、截断后拼接、错误页 HTML 伪装）时
         * 可能出现极深嵌套，递归不设上限会直接把线程栈打爆成 StackOverflowError。
         */
        Object parseValue(int depth) {
            if (depth > MAX_DEPTH) throw new JsonException("JSON 嵌套层级超过上限 " + MAX_DEPTH);
            skipWs();''',
    ),
    ("                case '{': return parseObj();", "                case '{': return parseObj(depth + 1);"),
    ("                case '[': return parseArr();", "                case '[': return parseArr(depth + 1);"),
    ("        private Map<String, Object> parseObj() {", "        private Map<String, Object> parseObj(int depth) {"),
    ("        private List<Object> parseArr() {", "        private List<Object> parseArr(int depth) {"),
    ("                m.put(k, parseValue());", "                m.put(k, parseValue(depth));"),
    ("                list.add(parseValue());", "                list.add(parseValue(depth));"),
]


def read_text(path: pathlib.Path) -> str:
    return path.read_text(encoding="utf-8")


def write_text(path: pathlib.Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")


def patch_http(api_dir: pathlib.Path) -> None:
    path = api_dir / "util" / "Http.java"
    if not path.is_file():
        print(f"::warning::{path} 不存在，跳过 H2 补丁")
        return
    text = read_text(path)
    if "!= -1" in text and "if (n == 0) continue;" in text:
        print(f"{path.name}：H2 已修复，跳过")
        return
    hits = text.count(H2_OLD)
    if hits == 0:
        print(f"::warning::{path.name}：未找到 H2 补丁锚点，上游实现可能已变，请人工确认读取循环。")
        return
    text = text.replace(H2_OLD, H2_NEW)
    write_text(path, text)
    print(f"{path.name}：已注入 H2 修复（{hits} 处）")


def patch_json(api_dir: pathlib.Path) -> None:
    path = api_dir / "util" / "Json.java"
    if not path.is_file():
        print(f"::warning::{path} 不存在，跳过 H3 补丁")
        return
    text = read_text(path)
    if "MAX_DEPTH" in text:
        print(f"{path.name}：H3 已修复，跳过")
        return
    missing = [old for old, _ in H3_PATCHES if text.count(old) != 1]
    if missing:
        print(f"::warning::{path.name}：H3 有 {len(missing)} 处锚点未唯一命中，"
              "上游实现可能已变，本次不做改动，请人工确认解析器结构。")
        for old in missing:
            print(f"  未命中：{old.strip().splitlines()[0]}")
        return
    for old, new in H3_PATCHES:
        text = text.replace(old, new, 1)
    write_text(path, text)
    print(f"{path.name}：已注入 H3 修复（MAX_DEPTH=64，{len(H3_PATCHES)} 处）")


SIGNER_DECL_OLD = '''    companion object {
        fun encode(values: Map<String, String>) =
'''

SIGNER_DECL_NEW = '''    companion object {
        /**
         * 占位设备身份的告警出口。协议层不依赖 Android 日志，应用层在启动时接管后写入 Log；
         * 未接管时静默丢弃，保证 JVM 对拍测试不受影响。
         */
        @Volatile
        var placeholderIdentityWarning: ((String) -> Unit)? = null
        private val placeholderWarned = java.util.concurrent.atomic.AtomicBoolean(false)

        fun encode(values: Map<String, String>) =
'''

SIGNER_WARN_BODY = '''    /**
     * 只在「调用方完全没有传身份」时上报一次：这时签名用的是 VendorConstants.device 里那份
     * 共享静态 iid/device_id，服务端会把本机与其它装机当成同一台设备。协议层不依赖 Android
     * 日志，事实通过 placeholderIdentityWarning 交给应用层记录，行为保持不变。
     */
    private fun warnPlaceholderIdentity() {
        if (!placeholderWarned.compareAndSet(false, true)) return
        placeholderIdentityWarning?.invoke(
            "播放签名回退到共享占位设备身份：调用方未传 iid/device_id，" +
                "服务端会把本机与其它设备识别为同一台",
        )
    }

'''

# deviceProto 有两种形态：上游原版是内联实现（声明后紧跟 proto( 调用），本地手工拆分过的
# 才是委托给 SignerCodec。工作流每次同步拿到的都是上游原版，只认拆分形态会让 M10 永远注入
# 不进去，verify 直接红灯，所以两种形态各准备一份锚点。
SIGNER_WARN_SPLIT_OLD = '''    private fun deviceProto(identity: Map<String, String>? = null) =
        SignerCodec.deviceProto(identity ?: device, processNonce, processStarted)
'''

SIGNER_WARN_RAW_OLD = '''    private fun deviceProto(identity: Map<String, String>? = null) =
        proto(
'''


SIGNER_MEDUSA_OLD = '''    fun medusa(url: String, body: ByteArray?, ts: Int, identity: Map<String, String>? = null): String {
        if (mobileV5) return medusaV5(url, body, ts, identity ?: device)
'''

SIGNER_MEDUSA_NEW = '''    fun medusa(url: String, body: ByteArray?, ts: Int, identity: Map<String, String>? = null): String {
        if (identity == null) warnPlaceholderIdentity()
        if (mobileV5) return medusaV5(url, body, ts, identity ?: device)
'''

def signer_patches(text: str) -> list:
    decl_old = SIGNER_WARN_SPLIT_OLD if SIGNER_WARN_SPLIT_OLD in text else SIGNER_WARN_RAW_OLD
    return [
        (SIGNER_DECL_OLD, SIGNER_DECL_NEW),
        (decl_old, SIGNER_WARN_BODY + decl_old),
        (SIGNER_MEDUSA_OLD, SIGNER_MEDUSA_NEW),
    ]


def patch_signer(api_dir: pathlib.Path) -> None:
    path = api_dir / "playback" / "Signer.kt"
    if not path.is_file():
        print(f"::warning::{path} 不存在，跳过 M10 补丁")
        return
    text = read_text(path)
    if "placeholderIdentityWarning" in text:
        print(f"{path.name}：M10 已注入，跳过")
        return
    patches = signer_patches(text)
    missing = [old for old, _ in patches if text.count(old) != 1]
    if missing:
        print(f"::warning::{path.name}：M10 有 {len(missing)} 处锚点未唯一命中，"
              "上游实现可能已变，本次不做改动，请人工确认签名入口。")
        for old in missing:
            print(f"  未命中：{old.strip().splitlines()[0]}")
        return
    for old, new in patches:
        text = text.replace(old, new, 1)
    write_text(path, text)
    print(f"{path.name}：已注入 M10 占位身份告警（{len(patches)} 处）")


OFFICIAL_DECL_OLD = (
    "    static Stream.VideoTrack fetch(String seriesId, String vid, long deadlineNanos) "
    "throws IOException {\n"
)

OFFICIAL_DECL_NEW = (
    "    /**\n"
    "     * 壳层 OFFICIAL 线路的唯一入口：只解析官网对匿名访客开放的那一集片源。\n"
    "     *\n"
    "     * 放开为 public 是为了让壳层直接复用本实现，不必在 api 目录之外再冻结一份副本；\n"
    "     * 带 transport 参数的重载保持包私有，仅本类内部使用。\n"
    "     */\n"
    "    public static Stream.VideoTrack fetch(String seriesId, String vid, long deadlineNanos) "
    "throws IOException {\n"
)


def patch_public_episode_source(api_dir: pathlib.Path) -> None:
    path = api_dir / "service" / "PublicEpisodeSource.java"
    if not path.is_file():
        print(f"::warning::{path} 不存在，跳过 P1 补丁")
        return
    text = read_text(path)
    if "public static Stream.VideoTrack fetch(" in text:
        print(f"{path.name}：P1 已注入，跳过")
        return
    hits = text.count(OFFICIAL_DECL_OLD)
    if hits != 1:
        print(f"::warning::{path.name}：P1 锚点命中 {hits} 次（期望 1 次），"
              "上游实现可能已变，本次不做改动，请人工确认官网解析入口。")
        return
    text = text.replace(OFFICIAL_DECL_OLD, OFFICIAL_DECL_NEW, 1)
    write_text(path, text)
    print(f"{path.name}：已注入 P1 官网入口可见性（{hits} 处）")


patch_http(root)
patch_json(root)
patch_signer(root)
patch_public_episode_source(root)
print("上游 api 补丁注入完成。")
PY