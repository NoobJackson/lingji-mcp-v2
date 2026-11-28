---
name: create-work-items
description: 创建 IPD 工作项（支持单条/批量/迭代）
allowed-tools:
  - listProjects
  - listProjectStatus
  - createWorkItems
  - getWorkItem
---

# 创建工作项

## 前置检查
1. 先用 `listProjects` 获取目标项目 ID
2. 用 `listProjectStatus` 获取该项目可用的工作项状态列表

## 创建流程
3. 调用 `createWorkItems` 创建工作项
   - 单条：传单个 WorkItemCreatePayload
   - 批量：传多个 WorkItemCreatePayload 数组
   - 迭代：同时传入 iterationId
4. 用 `getWorkItem` 验证创建结果

## 注意事项
- 必填字段已在工具 inputSchema 中标注，请查看工具描述获取字段约束
- 创建失败会返回中文错误提示，根据提示修正后重试
