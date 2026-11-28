# IPD Skills

本目录存放 IPD MCP Server 的 **Skill 编排说明**。Skill 描述「如何组合调用多个 MCP 工具完成一类用户目标」，
而不是重复工具本身的参数文档。

## 目录规范

每个 skill 是 `skills/` 下的一个子目录，目录内必须包含 `SKILL.md`：

```
skills/
  <skill-name>/
    SKILL.md
```

`<skill-name>` 使用小写短横线命名（kebab-case），并与 frontmatter 的 `name` 保持一致。

## SKILL.md 结构

`SKILL.md` 由 YAML frontmatter 与 Markdown 正文组成：

```markdown
---
name: <skill-name>
description: <一句话说明该 skill 的用途>
allowed-tools:
  - <toolName>
  - <toolName>
---

# <标题>

## 流程
1. ...
```

### frontmatter 必填字段

| 字段 | 说明 |
| --- | --- |
| `name` | skill 名称，kebab-case，与目录名一致 |
| `description` | 一句话描述该 skill 的用途 |
| `allowed-tools` | 该 skill 允许调用的 MCP 工具名列表（camelCase，须为真实存在的工具） |

## 编写约束

- **只写编排流程**：说明调用顺序、前置检查、分支与注意事项。
- **不重复 schema 参数文档**：字段约束（必填、类型、枚举、取值范围）以工具的 `inputSchema` 与工具描述为准，
  不要在此处照抄。
- **工具名必须真实**：`allowed-tools` 中的每个名称都必须能在 `mcp-ipd` 源码的 `@Tool` 注解方法中找到，
  否则 `ci/validate-tools.sh` 会失败。

## 校验

```bash
bash ci/validate-tools.sh
```

脚本会交叉校验 `allowed-tools` 与真实工具名：

- **悬空引用**：`allowed-tools` 引用了不存在的工具 → 报错并返回非 0，CI 失败。
- **未覆盖工具**：存在未被任何 skill 引用的真实工具 → 仅告警，不失败。
