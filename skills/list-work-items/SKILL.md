---
name: list-work-items
description: 查询项目工作项列表
allowed-tools:
  - listWorkItems
  - getWorkItem
  - listProjectStatus
---

# 查询工作项

## 流程
1. 用 `listWorkItems` 分页查询，支持状态/类型/指派人筛选
2. 用 `getWorkItem` 查看单个工作项详情
3. 如需了解可用状态值，先调用 `listProjectStatus`

## 视图模式
- list：平铺列表（默认）
- tree：树形层级视图
