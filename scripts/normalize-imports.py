#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""按 detekt formatting / ImportOrdering 的 layout 归一化 Kotlin 的 import 块。

layout 与 config/detekt/detekt.yml 保持一致（detekt 默认值）：

    *, java.**, javax.**, kotlin.**, ^        # ^ 表示带 as 的别名放最后

规则：

1. 分组顺序：普通 import -> java.* -> javax.* -> kotlin.* -> 带 as 的别名；
   组内按路径字典序（ASCII 比较，与 ktlint 一致），组间不插空行。
2. 只重排文件顶部的 import 块，其余字节原样保留（含行尾风格）。
3. 幂等：已符合规则的文件不会被改写。

为什么需要它：上游 OOIUA 与 MYLINE 快照的 import 风格不受本仓库控制，
同步覆盖后经常把 java.* 写在 org.* 前面，直接顶掉 detekt 的 ImportOrdering
门禁（build.gradle.kts 里 lintDebug 已绑定 detekt，maxIssues=0）。与其每次
上游覆盖后手工再修一遍，不如在同步提交前机械归一化一次。

用法：

    python3 scripts/normalize-imports.py              # 就地修正 app/src/main/java
    python3 scripts/normalize-imports.py --check      # 只检测，有差异返回 1
    python3 scripts/normalize-imports.py --quiet      # 不打印逐文件明细
    python3 scripts/normalize-imports.py <dir> [...]  # 指定目录或文件
"""

import os
import re
import sys

IMPORT_RE = re.compile(r"^\s*import\s+")


def _path_of(line):
    """取 import 行里 "import " 之后的路径部分。"""
    stripped = line.strip()
    return stripped[len("import "):].strip()


def _group_of(line):
    path = _path_of(line)
    if " as " in path:
        return 4
    if path.startswith("java."):
        return 1
    if path.startswith("javax."):
        return 2
    if path.startswith("kotlin."):
        return 3
    return 0


def _sort_key(line):
    return (_group_of(line), _path_of(line))


def normalize(text):
    """返回 (新文本, 是否发生变化)。"""
    lines = text.split("\n")
    import_indexes = [i for i, line in enumerate(lines) if IMPORT_RE.match(line)]
    if not import_indexes:
        return text, False

    start = import_indexes[0]
    end = start
    i = start
    while i < len(lines):
        if IMPORT_RE.match(lines[i]):
            end = i
            i += 1
            continue
        if lines[i].strip() == "":
            # 只有后面还接着 import 时，空行才算 import 块的一部分。
            j = i
            while j < len(lines) and lines[j].strip() == "":
                j += 1
            if j < len(lines) and IMPORT_RE.match(lines[j]):
                i = j
                continue
        break

    block = [lines[k] for k in range(start, end + 1) if IMPORT_RE.match(lines[k])]
    ordered = sorted(block, key=_sort_key)
    if ordered == block:
        return text, False

    new_lines = lines[:start] + ordered + lines[end + 1:]
    return "\n".join(new_lines), True


def iter_kotlin(paths):
    for path in paths:
        if os.path.isfile(path):
            if path.endswith(".kt"):
                yield path
            continue
        for root, _dirs, files in os.walk(path):
            for name in files:
                if name.endswith(".kt"):
                    yield os.path.join(root, name)


def main(argv):
    check = "--check" in argv
    quiet = "--quiet" in argv
    paths = [a for a in argv if not a.startswith("--")]
    if not paths:
        paths = ["app/src/main/java"]

    missing = [p for p in paths if not os.path.exists(p)]
    if missing:
        print("路径不存在：%s" % ", ".join(missing), file=sys.stderr)
        return 2

    changed = []
    for file_path in iter_kotlin(paths):
        with open(file_path, "r", encoding="utf-8", newline="") as handle:
            source = handle.read()
        result, diff = normalize(source)
        if not diff:
            continue
        changed.append(file_path)
        if not check:
            with open(file_path, "w", encoding="utf-8", newline="") as handle:
                handle.write(result)

    if not quiet:
        for file_path in changed:
            print(("需要修正" if check else "已修正") + "：" + file_path)
    print(
        ("检查完成：%d 个文件 import 顺序不符合 detekt ImportOrdering" % len(changed))
        if check
        else ("归一化完成：%d 个文件已修正" % len(changed))
    )
    if check and changed:
        print("请运行 python3 scripts/normalize-imports.py 后再提交。", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
