#!/usr/bin/env bash
#
# ci/validate-tools.sh
#
# 交叉校验 MCP 工具名与 Skill allowed-tools 声明：
#   1. 扫描 mcp-ipd 源码中 @Tool / @McpTool 注解的方法，提取真实工具名；
#   2. 扫描 skills/*/SKILL.md frontmatter 的 allowed-tools 列表；
#   3. 报告悬空引用（allowed-tools 名称不是真实工具）与未覆盖工具（真实工具未被任何 skill 引用）。
#
# 退出码：存在悬空引用 -> 1；仅有告警（未覆盖工具）-> 0。
#
set -uo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TOOL_DIR="$ROOT_DIR/mcp-ipd/src/main/java/com/lingji/mcp/ipd/tool"
SKILLS_DIR="$ROOT_DIR/skills"

if [ ! -d "$TOOL_DIR" ]; then
  echo "ERROR: tool source directory not found: $TOOL_DIR" >&2
  exit 1
fi

if [ ! -d "$SKILLS_DIR" ]; then
  echo "ERROR: skills directory not found: $SKILLS_DIR" >&2
  exit 1
fi

# --- 1. 提取真实工具名 -------------------------------------------------------
# 注解行以 @Tool( 或 @McpTool( 开头，其后的 public 方法声明即工具名。
extract_tools() {
  find "$TOOL_DIR" -name '*.java' -print0 \
    | xargs -0 awk '
        /@(Mcp)?Tool\(/ { want = 1; next }
        want && /public/ {
          line = $0
          sub(/\(.*/, "", line)          # 去掉方法参数
          n = split(line, parts, /[ \t]+/)
          if (n > 0 && parts[n] != "") print parts[n]
          want = 0
        }
      '
}

TOOLS="$(extract_tools | sort -u)"
if [ -z "$TOOLS" ]; then
  echo "ERROR: no @Tool annotated methods found under $TOOL_DIR" >&2
  exit 1
fi

TOOL_COUNT="$(printf '%s\n' "$TOOLS" | grep -c .)"
echo "==> Found $TOOL_COUNT tools in source:"
printf '%s\n' "$TOOLS" | sed 's/^/    - /'
echo

# --- 2. 提取 skill allowed-tools ---------------------------------------------
# 每个 skill 输出 "name<TAB>skillPath" 的列表；同时汇总被引用的工具集合。
ALLOWED_REFS=""
skill_count=0
for skill in "$SKILLS_DIR"/*/SKILL.md; do
  [ -e "$skill" ] || continue
  skill_count=$((skill_count + 1))

  while IFS= read -r name; do
    [ -n "$name" ] || continue
    ALLOWED_REFS="${ALLOWED_REFS}${name}"$'\t'"${skill}"$'\n'
  done < <(awk '
      BEGIN { in_fm = 0; in_tools = 0 }
      NR == 1 && $0 == "---" { in_fm = 1; next }
      in_fm && $0 == "---" { in_tools = 0; in_fm = 0; next }
      in_fm {
        if ($0 ~ /^allowed-tools:[ \t]*$/) { in_tools = 1; next }
        if ($0 ~ /^allowed-tools:[ \t]*\[/) {
          line = $0
          sub(/^allowed-tools:[ \t]*\[/, "", line)
          sub(/\].*/, "", line)
          gsub(/[ \t]/, "", line)
          n = split(line, a, ",")
          for (i = 1; i <= n; i++) if (a[i] != "") print a[i]
          in_tools = 0
          next
        }
        if (in_tools) {
          if ($0 ~ /^[ \t]*-[ \t]*/) {
            v = $0
            sub(/^[ \t]*-[ \t]*/, "", v)
            sub(/[ \t]+$/, "", v)
            if (v != "") print v
            next
          } else if ($0 ~ /^[A-Za-z0-9_-]+:/) {
            in_tools = 0
          }
        }
      }
    ' "$skill")
done

echo "==> Scanned $skill_count skill file(s)."
echo

# --- 3. 校验悬空引用 ---------------------------------------------------------
dangling=0
while IFS=$'\t' read -r name path; do
  [ -n "$name" ] || continue
  if ! printf '%s\n' "$TOOLS" | grep -qxF "$name"; then
    echo "ERROR: dangling reference: '${name}' in ${path#${ROOT_DIR}/} is not a real tool" >&2
    dangling=$((dangling + 1))
  fi
done <<< "$ALLOWED_REFS"

# --- 4. 报告未覆盖工具（仅告警） ---------------------------------------------
uncovered=0
while IFS= read -r tool; do
  [ -n "$tool" ] || continue
  if ! printf '%s\n' "$ALLOWED_REFS" | cut -f1 | grep -qxF "$tool"; then
    echo "WARN: tool '${tool}' is not referenced by any skill" >&2
    uncovered=$((uncovered + 1))
  fi
done <<< "$TOOLS"

echo
if [ "$dangling" -gt 0 ]; then
  echo "FAILED: $dangling dangling tool reference(s) found." >&2
  exit 1
fi

echo "OK: no dangling references. ($uncovered tool(s) not yet covered by any skill — warnings only)"
exit 0
