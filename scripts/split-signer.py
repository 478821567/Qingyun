#!/usr/bin/env python3
"""把 Signer.kt 的编解码原语拆到同目录 SignerCodec.kt，保证单文件低于 600 行。

背景：
    Signer.kt 有两份副本（com/hongguo/api/playback 与
    com/myhongguo/android/source/myline/playback），都由 workflow 从上游同步覆盖：
      * .github/workflows/sync-upstream-api.yml        每天覆盖 com/hongguo/api
      * .github/workflows/sync-myline-snapshot.yml     覆盖 myline 快照
    手工拆分会在下一次同步时被覆盖，所以拆分必须由 workflow 在同步之后自动重建。
    同步时上游文件会先把本目录的 SignerCodec.kt 删掉（上游没有该文件），
    本脚本因此每次都重新生成，不做增量合并。

幂等：
    已拆分的 Signer.kt 带 @signer-split 标记，再次执行直接跳过。

安全：
    任一锚点缺失（上游改了结构）时，脚本不修改任何文件并打印 warning，
    以 exit 0 结束，绝不阻断每日同步与构建；加 --strict 才以 exit 1 表示失败。

用法：
    python3 scripts/split-signer.py <Signer.kt> [<Signer.kt> ...] [--strict]
"""

from __future__ import annotations

import os
import sys
from typing import List, Tuple

MARKER = "// @signer-split v1: 编解码原语见同目录 SignerCodec.kt（scripts/split-signer.py 生成，勿手改）"

# codec 里可能用到的 JDK 类型 -> import 语句，按实际出现在代码里才写入
IMPORT_CANDIDATES = [
    ("java.io.ByteArrayOutputStream", "ByteArrayOutputStream"),
    ("java.nio.ByteBuffer", "ByteBuffer"),
    ("java.nio.ByteOrder", "ByteOrder"),
    ("java.net.URLEncoder", "URLEncoder"),
]


class SplitError(Exception):
    pass


def read_text(path: str) -> Tuple[str, str]:
    with open(path, "r", encoding="utf-8", newline="") as fh:
        raw = fh.read()
    newline = "\r\n" if "\r\n" in raw else "\n"
    return raw.replace("\r\n", "\n"), newline


def write_text(path: str, text: str, newline: str) -> None:
    if newline != "\n":
        text = text.replace("\n", newline)
    with open(path, "w", encoding="utf-8", newline="") as fh:
        fh.write(text)


def extract_block(lines: List[str], anchor: str) -> Tuple[int, int]:
    """按锚点定位声明，按大括号配平 + 表达式续行取出整块，返回 [start, end) 行区间。"""
    start = None
    for i, line in enumerate(lines):
        if line.rstrip() == anchor.rstrip():
            start = i
            break
    if start is None:
        raise SplitError("未找到锚点: %r" % anchor)

    depth = 0
    j = start
    while j < len(lines):
        line = lines[j]
        depth += line.count("{") - line.count("}")
        j += 1
        if depth > 0:
            continue
        nxt = lines[j].strip() if j < len(lines) else ""
        if nxt.startswith("."):
            continue
        if not nxt or nxt.startswith("}"):
            break
        if nxt.startswith(("private ", "fun ", "internal ", "data class", "@", "companion")):
            break
        continue  # 表达式体的续行，例如多行参数列表
    return start, j


def drop_private(block: str, prefix: str, replacement: str) -> str:
    if not block.startswith(prefix):
        raise SplitError("意外声明形态: %r" % block.split("\n")[0])
    return replacement + block[len(prefix):]


def plan() -> List[dict]:
    dev_sig = "    private fun deviceProto(identity: Map<String, String>? = null) ="
    return [
        {
            # 唯一调用点在 proto，随 proto 一起拆走，Signer 侧不再保留副本
            "anchor": "    private fun varint(value: Long): ByteArray {",
            "codec": lambda b: drop_private(b, "    private fun ", "    fun "),
            "replace": None,
        },
        {
            "anchor": '    private data class Field(val tag: Int, val value: Any, val type: String = "string")',
            "codec": lambda b: drop_private(b, "    private data class ", "    data class "),
            "replace": None,
        },
        {
            "anchor": '    private fun f(tag: Int, value: Any, type: String = "string") = Field(tag, value, type)',
            "codec": lambda b: drop_private(b, "    private fun ", "    fun "),
            "replace": '    private fun f(tag: Int, value: Any, type: String = "string") =\n'
                       "        SignerCodec.Field(tag, value, type)",
        },
        {
            "anchor": "    private fun proto(vararg fields: Field): ByteArray =",
            "codec": lambda b: '    @Suppress("NestedBlockDepth")\n'
                               + drop_private(b, "    private fun ", "    fun "),
            "replace": "    private fun proto(vararg fields: SignerCodec.Field): ByteArray =\n"
                       "        SignerCodec.proto(*fields)",
        },
        {
            # 只被 iv 调用，拆走后 Signer 侧无需保留
            "anchor": "    private fun getIv(initial: Int, data: ByteArray): Int {",
            "codec": lambda b: drop_private(b, "    private fun ", "    fun "),
            "replace": None,
        },
        {
            "anchor": "    private fun iv(query: ByteArray, body: ByteArray, ts: Int) =",
            "codec": lambda b: drop_private(b, "    private fun ", "    fun "),
            "replace": "    private fun iv(query: ByteArray, body: ByteArray, ts: Int) =\n"
                       "        SignerCodec.iv(query, body, ts)",
        },
        {
            "anchor": "    private fun sumMd5(data: ByteArray): Int {",
            "codec": lambda b: drop_private(b, "    private fun ", "    fun "),
            "replace": "    private fun sumMd5(data: ByteArray): Int = SignerCodec.sumMd5(data)",
        },
        {
            "anchor": dev_sig,
            "codec": lambda b: (
                "    fun deviceProto(\n"
                "        device: Map<String, String>,\n"
                "        processNonce: String,\n"
                "        processStarted: Long,\n"
                "        identity: Map<String, String>? = null,\n"
                "    ) =" + b[len(dev_sig):]
            ),
            "replace": "    private fun deviceProto(identity: Map<String, String>? = null) =\n"
                       "        SignerCodec.deviceProto(identity ?: device, processNonce, processStarted)",
        },
        {
            "anchor": "    private fun xmxor(data: ByteArray, key: ByteArray): ByteArray {",
            "codec": lambda b: drop_private(b, "    private fun ", "    fun "),
            "replace": "    private fun xmxor(data: ByteArray, key: ByteArray): ByteArray =\n"
                       "        SignerCodec.xmxor(data, key)",
        },
    ]


def prune_imports(text: str) -> str:
    """拆走代码后，Signer.kt 里可能有 import 变成未使用（detekt NoUnusedImports 会报错）。"""
    lines = text.split("\n")
    body = "\n".join(l for l in lines if not l.startswith("import "))
    kept: List[str] = []
    for line in lines:
        if line.startswith("import "):
            parts = line.strip().split()
            if len(parts) >= 2:
                simple = parts[-1].rstrip(".*").split(".")[-1]
                if simple and ("." in line) and (simple not in body):
                    continue
        kept.append(line)
    return "\n".join(kept)


def split_file(path: str) -> None:
    text, newline = read_text(path)
    if MARKER in text:
        print("跳过（已拆分）: %s" % path)
        return

    lines = text.split("\n")
    package_line = next((l for l in lines if l.startswith("package ")), None)
    if package_line is None:
        raise SplitError("未找到 package 声明")

    codec_blocks: List[str] = []
    replaced = text
    for spec in plan():
        start, end = extract_block(lines, spec["anchor"])
        block = "\n".join(lines[start:end])
        if block not in replaced:
            raise SplitError("块定位与文本不一致: %s" % spec["anchor"].strip())
        codec_blocks.append(spec["codec"](block))
        replaced = replaced.replace(block, spec["replace"] if spec["replace"] is not None else "", 1)

    while "\n\n\n" in replaced:  # 删块后收敛多余空行
        replaced = replaced.replace("\n\n\n", "\n\n")

    replaced = prune_imports(replaced)

    # 标记放在 package 之前，避免打断 package 与 import 之间的固定空行
    replaced = replaced.replace(package_line, MARKER + "\n" + package_line, 1)

    package_name = package_line[len("package "):].strip()
    codec_body = "\n\n".join(codec_blocks)
    needed = [(imp, name) for imp, name in IMPORT_CANDIDATES if name in codec_body]
    imports = "".join("import %s\n" % imp for imp, _ in needed)
    codec_text = (
        "// SPDX-License-Identifier: GPL-3.0-only\n"
        "// 由 scripts/split-signer.py 从同目录 Signer.kt 自动拆出的协议编解码原语。\n"
        "// 请勿手工修改：workflow 每次同步上游后都会重新生成本文件。\n"
        "package %s\n\n" % package_name
        + (imports + "\n" if imports else "")
        + "internal object SignerCodec {\n"
        + codec_body
        + "\n}\n"
    )

    for name, body in (("Signer.kt", replaced), ("SignerCodec.kt", codec_text)):
        if body.count("{") != body.count("}"):
            raise SplitError("%s 大括号不配平: { %d / } %d" % (name, body.count("{"), body.count("}")))
        if body.count("(") != body.count(")"):
            raise SplitError("%s 括号不配平: ( %d / ) %d" % (name, body.count("("), body.count(")")))

    codec_path = os.path.join(os.path.dirname(path), "SignerCodec.kt")
    write_text(codec_path, codec_text, newline)
    write_text(path, replaced, newline)
    print(
        "已拆分: %s\n  Signer.kt %d 行 -> %d 行\n  SignerCodec.kt %d 行"
        % (path, len(lines), replaced.count("\n") + 1, codec_text.count("\n") + 1)
    )


def main(argv: List[str]) -> int:
    strict = "--strict" in argv
    targets = [a for a in argv[1:] if not a.startswith("--")]
    if not targets:
        print("用法: split-signer.py <Signer.kt> [...] [--strict]")
        return 2
    failed = 0
    for path in targets:
        if not os.path.isfile(path):
            print("::warning::文件不存在，跳过: %s" % path)
            failed += 1
            continue
        try:
            split_file(path)
        except SplitError as exc:
            failed += 1
            print("::warning::拆分失败，保持原文件不动 (%s): %s" % (exc, path))
    if failed and strict:
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
