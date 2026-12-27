#!/usr/bin/env bash
# 上游 api 补丁注入（H2 响应截断 / H3 JSON 递归深度）
#
# 背景：线路 1（OOIUA）的 api 目录每天被 sync-upstream-api.yml 用上游文件整目录覆盖，
# 本地手改会在下一次同步后消失。这里把两处已确认的缺陷修复做成"同步后幂等重放"：
# 包名归一化之后调用本脚本，补丁命中即写入，未命中（上游已修）就跳过，绝不失败。
#
#   H2 util/Http.java：readAll 用 `while ((n = in.read(buf)) > 0)` 判结束，
#      read 返回 0 时会提前退出循环，把被截断的响应当完整响应交给解析层。
#      正确写法是 `!= -1` 判结束，并且对 0 字节返回 `continue`。
#   H3 util/Json.java：parseValue/parseObj/parseArr 互相递归但没有深度上限，
#      上游返回畸形 JSON（被劫持、截断后拼接、错误页 HTML 伪装）会打成 StackOverflowError。
#      这里补 MAX_DEPTH=64，与 MYLINE 快照里的实现保持一致。
#   M10 playback/Signer.kt：签名在调用方没传身份时静默回退到 VendorConstants 里的共享静态
#      iid/device_id，服务端会把多台装机当成同一台（风控、限流、弹幕子集分配都受影响）。
#      这里只注入一次告警出口，不改签名结果：应用层接管后写 WARN 日志，未接管则静默。
#
# 用法：scripts/patch-upstream-api.sh [api 目录]
#   默认 app/src/main/java/com/hongguo/api
#   MYLINE 快照目录同样可传入：
#   app/src/main/java/com/myhongguo/android/source/myline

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

SIGNER_WARN_OLD = '''    private fun deviceProto(identity: Map<String, String>? = null) =
        SignerCodec.deviceProto(identity ?: device, processNonce, processStarted)
'''

SIGNER_WARN_NEW = '''    /**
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

    private fun deviceProto(identity: Map<String, String>? = null) =
        SignerCodec.deviceProto(identity ?: device, processNonce, processStarted)
'''

SIGNER_MEDUSA_OLD = '''    fun medusa(url: String, body: ByteArray?, ts: Int, identity: Map<String, String>? = null): String {
        if (mobileV5) return medusaV5(url, body, ts, identity ?: device)
'''

SIGNER_MEDUSA_NEW = '''    fun medusa(url: String, body: ByteArray?, ts: Int, identity: Map<String, String>? = null): String {
        if (identity == null) warnPlaceholderIdentity()
        if (mobileV5) return medusaV5(url, body, ts, identity ?: device)
'''

SIGNER_PATCHES = [
    (SIGNER_DECL_OLD, SIGNER_DECL_NEW),
    (SIGNER_WARN_OLD, SIGNER_WARN_NEW),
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
    missing = [old for old, _ in SIGNER_PATCHES if text.count(old) != 1]
    if missing:
        print(f"::warning::{path.name}：M10 有 {len(missing)} 处锚点未唯一命中，"
              "上游实现可能已变，本次不做改动，请人工确认签名入口。")
        for old in missing:
            print(f"  未命中：{old.strip().splitlines()[0]}")
        return
    for old, new in SIGNER_PATCHES:
        text = text.replace(old, new, 1)
    write_text(path, text)
    print(f"{path.name}：已注入 M10 占位身份告警（{len(SIGNER_PATCHES)} 处）")


patch_http(root)
patch_json(root)
patch_signer(root)
print("上游 api 补丁注入完成。")
PY