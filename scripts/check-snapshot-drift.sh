#!/usr/bin/env bash
# MYLINE 快照漂移检查（内容级）。
#
# 为什么需要它：`sync-upstream-api.yml` 只比较「文件数」是否一致，而文件数相等不代表内容一致。
# 上游把某个方法体改了（签名算法微调、新增请求字段），文件数仍是 31 个，快照却已经落后，
# 表现就是「更新源码之后播放反而失败」。这里逐个文件做归一化比对，把差异摊开。
#
# 归一化规则：去掉 package / import 行、空行、行尾空白后再比。
# 上游是 `com.hongguo.api`，快照是 `com.myhongguo.android.source.myline`，包名差异不算漂移。
#
# 用法：
#   scripts/check-snapshot-drift.sh <上游 api 目录> <快照目录> [--strict]
# 退出码：0 = 无漂移或被判定为可接受；1 = 有漂移且带了 --strict。
set -uo pipefail

UPSTREAM_DIR="${1:-}"
SNAPSHOT_DIR="${2:-}"
STRICT="${3:-}"

if [ -z "$UPSTREAM_DIR" ] || [ -z "$SNAPSHOT_DIR" ]; then
  echo "用法: $0 <上游 api 目录> <快照目录> [--strict]" >&2
  exit 2
fi
if [ ! -d "$UPSTREAM_DIR" ]; then
  echo "上游目录不存在，跳过漂移检查：$UPSTREAM_DIR"
  exit 0
fi
if [ ! -d "$SNAPSHOT_DIR" ]; then
  echo "快照目录不存在，跳过漂移检查：$SNAPSHOT_DIR"
  exit 0
fi

# 快照里自维护、不参与漂移判断的文件。
KEEP_FILES="MylineSource.kt MylineBridge.java SignerCodec.kt"

normalize() {
  sed -e 's/\r$//' "$1" \
    | grep -v -E '^[[:space:]]*(package|import)[[:space:]]' \
    | sed -e 's/[[:space:]]*$//' \
    | grep -v -E '^[[:space:]]*$'
}

DRIFT=0
MISSING=0
EXTRA=0

# 用上游文件列表遍历：上游是唯一真源。
while IFS= read -r up_file; do
  rel="${up_file#"$UPSTREAM_DIR"/}"
  snap_file="$SNAPSHOT_DIR/$rel"
  if [ ! -f "$snap_file" ]; then
    echo "::warning::快照缺少上游文件：$rel"
    MISSING=$((MISSING + 1))
    continue
  fi
  diff_lines=$(diff -u <(normalize "$up_file") <(normalize "$snap_file") \
    | grep -c -E '^[+-][^+-]' || true)
  if [ "$diff_lines" != "0" ]; then
    echo "::warning::快照内容落后于上游：$rel（差异 $diff_lines 行）"
    DRIFT=$((DRIFT + 1))
  fi
done < <(find "$UPSTREAM_DIR" -type f \( -name '*.java' -o -name '*.kt' \) ! -name 'SignerCodec.kt')

while IFS= read -r snap_file; do
  rel="${snap_file#"$SNAPSHOT_DIR"/}"
  name=$(basename "$snap_file")
  case " $KEEP_FILES " in
    *" $name "*) continue ;;
  esac
  if [ ! -f "$UPSTREAM_DIR/$rel" ]; then
    echo "快照多出上游没有的文件（自维护，忽略）：$rel"
    EXTRA=$((EXTRA + 1))
  fi
done < <(find "$SNAPSHOT_DIR" -type f \( -name '*.java' -o -name '*.kt' \))

echo "漂移汇总：内容不一致 ${DRIFT} 个，快照缺失 ${MISSING} 个，自维护多出 ${EXTRA} 个"
if [ "$DRIFT" = "0" ] && [ "$MISSING" = "0" ]; then
  echo "MYLINE 快照与上游内容一致。"
  exit 0
fi
echo "存在漂移：请评估是否需要在 sync-myline-snapshot 里跑一次 apply-full 刷新快照。"
if [ "$STRICT" = "--strict" ]; then
  exit 1
fi
exit 0
