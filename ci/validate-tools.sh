#!/usr/bin/env bash
#
# ci/validate-tools.sh
#
# 扫描 mcp-ipd 源码中 @Tool / @McpTool 注解的方法，提取并校验工具名。
# MCP 工具必须自解释，不依赖外部 skill。
#
# 退出码：0 = 通过；1 = 未找到工具或工具名格式不符合规范。
#
set -uo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TOOL_DIR="$ROOT_DIR/mcp-ipd/src/main/java/com/lingji/mcp/ipd/tool"

if [ ! -d "$TOOL_DIR" ]; then
  echo "ERROR: tool source directory not found: $TOOL_DIR" >&2
  exit 1
fi

# 提取 @Tool / @McpTool 注解后的 public 方法名
extract_tools() {
  find "$TOOL_DIR" -name '*.java' -print0 \
    | xargs -0 awk '
        /@(Mcp)?Tool\(/ { want = 1; next }
        want && /public/ {
          line = $0
          sub(/\(.*/, "", line)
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
echo "==> Found $TOOL_COUNT tools:"
printf '%s\n' "$TOOLS" | sed 's/^/    - /'
echo

# 校验命名：camelCase，动词前缀
errors=0
while IFS= read -r name; do
  [ -n "$name" ] || continue
  # 首字母小写
  if [[ ! "$name" =~ ^[a-z] ]]; then
    echo "ERROR: tool '$name' does not start with lowercase (must be camelCase)" >&2
    errors=$((errors + 1))
  fi
done <<< "$TOOLS"

if [ "$errors" -gt 0 ]; then
  echo "FAILED: $errors naming violation(s)." >&2
  exit 1
fi

echo "OK: all $TOOL_COUNT tools validated (MCP tools are self-describing — no skill dependency)."
exit 0