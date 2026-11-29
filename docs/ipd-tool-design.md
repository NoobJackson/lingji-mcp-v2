# IPD 域 MCP 工具设计方案

> **版本**: v3.6  
> **日期**: 2026-11-29  
> **变更**: 优化 LLM 易用性——describe 默认值改为必选、补 @Tool description、confirmToken 补丢失处理、hint 面向 LLM 优化。  
> **日期**: 2026-11-29  
> **原则**: 按任务场景聚合，不按资源 CRUD 拆分；工具自解释，不依赖外部 skill。  
> **本次变更**: 修正 query projectId 适用范围、ipd_create(plan) 字段对齐旧工程 required、delete 补 projectId、workitem detail 补 category 依赖说明、字段命名统一。

---

## 一、设计目标

| 目标 | 说明 |
|------|------|
| 工具数 ≤ 10 | 从 22 个压到 6 个，LLM 路由选择精准 |
| 回合数 1~2 | 内联关联操作，一次调用完成"改+记工时" |
| Token 可控 | `fields` 默认返回摘要，`returnFields` 控制更新返回 |
| 三层安全 | `read-only` / `write-confirm` / `tool-groups` |
| 下游兼容 | 所有路由基于旧工程 `AdapterApiClient` 事实，不做假设 |

---

## 二、下游网关概览

基于旧工程 `AdapterApiClient.java` 和 `mcp-configs/*.json` 的代码事实：

| 网关 | 配置变量 | 承载操作 |
|------|----------|------|
| `codebuild` | `codebuildAccessBaseUrl` | 项目列表查询 |
| `codearts` | `codeartsAccessBaseUrl` | **workitem CRUD**、**plan CRUD**、**工时**、项目详情、成员查询、状态查询 |
| `custom` | `customAccessBaseUrl` | 项目 CRUD（/addProject /deleteProject /updateProject）、成员管理（/addMember /deleteMember /updateMember）、组织架构（/getGroup）、projectId→serviceCode 映射 |

> **关键事实**：workitem/plan/工时 全部走 `codearts`，不走 `custom`。这个知识点在旧工程 `AdapterApiClient` 的方法体中直接可见（如 `post(codeartsAccessBaseUrl, "/project/issue/create", ...)`）。

---

## 三、关键契约差异（MCP 层 vs 下游层）

以下字段在 MCP 层和下游层存在格式差异，Service 层负责转换：

| MCP 层（LLM 看到） | 下游层（旧工程事实） | 转换时机 |
|---|------|------|
| `projectId: string` | member 管理接口需要 `serviceCode: string` | Service 层内部查 `queryAppStageProjectMappings` 做 projectId→serviceCode |
| 日期 `yyyy-MM-dd` | 毫秒 Unix 时间戳 `integer` | Service 层转发前转换 |
| `role: string` (owner/member/guest) | `roleCode: integer` | Service 层映射后转发 |
| `templateId: string` | 旧工程无此字段 | **新增字段**，需下游确认 API |

---

## 四、安全配置

```yaml
mcp:
  ipd:
    read-only: false          # true = 所有写操作返回 403
    write-confirm: true       # true = delete 先返回预览，等用户携带 confirmToken 确认
    tool-groups:              # 按场景白名单加载
      - query                 # 只读，必开
      - manage                # 增删改工作项/计划/成员，默认开
      - project-admin         # 项目增删改，需显式开启
    rate-limit:               # 每个 MCP 会话的调用频率上限
      query: 60/min
      write: 20/min
      delete: 5/min
```

---

## 五、统一错误响应规范

所有工具在失败时返回统一结构：

```json
{
  "error": {
    "code": "INVALID_SCOPE",
    "message": "scope must be one of: project, workitem, plan, member",
    "field": "scope",
    "retryable": false
  }
}
```

**错误码表**：

| code | HTTP | retryable | 说明 |
|------|:---:|:---:|------|
| `INVALID_SCOPE` | 400 | ❌ | scope 不在合法值范围内，或对当前工具不适用 |
| `MISSING_REQUIRED_FIELD` | 400 | ❌ | 必填字段缺失，message 指明字段名 |
| `INVALID_FIELD_VALUE` | 400 | ❌ | 字段值非法 |
| `RESOURCE_NOT_FOUND` | 404 | ❌ | 指定 ID 的资源不存在 |
| `DOWNSTREAM_ERROR` | 502 | ✅ | 下游服务调用失败，可稍后重试 |
| `DOWNSTREAM_TIMEOUT` | 504 | ✅ | 下游超时，可稍后重试 |
| `PERMISSION_DENIED` | 403 | ❌ | 无权限（read-only 模式下写操作，或 tool-group 未开启） |
| `RATE_LIMITED` | 429 | ✅ | 频率超限，稍后重试 |
| `CONFIRM_REQUIRED` | 200 | — | delete 确认模式的预览响应（非错误） |
| `CONFIRM_EXPIRED` | 400 | ❌ | confirmToken 已过期或无效 |
| `CONFIRM_MISMATCH` | 400 | ❌ | confirmToken 对应的 scope/ids 与当前请求不一致，需重新发起 |
| `PARTIAL_SUCCESS` | 200 | — | manageMembers / update 内联部分成功，见响应体 |

---

## 六、工具清单（6 个）

> **scope 适用性**: `ipd_query` 支持全部 scope（含 workbench）。`ipd_create` / `ipd_update` / `ipd_delete` 仅支持 `project | workitem | plan`，不支持 `member`（成员管理请用 `ipd_manageMembers`）。误传 scope=member 时返回 `INVALID_SCOPE`。

### 6.1 `ipd_query` — 万能查询入口

> **@Tool description**: `统一查询入口。先选 scope 确定查什么类型（project/workitem/plan/member），再填对应参数。查详情传 {resource}Id，查列表不传。fields 控制返回字段，默认返回摘要（不含描述全文）。include=["children"] 内联子项但子项始终返回摘要。`

**替代原有**：`listProjects` / `getProject` / `listWorkItems` / `getWorkItem` / `listPlans` / `listProjectMembers` / `listProjectStatus` / `getDashboard`（8 → 1）

```
ipd_query(
    scope:        string,            // 必填: "project" | "workitem" | "plan" | "member" | "workbench"
                                     // workbench=个人工作台，不需要 projectId，返回当前用户的跨项目任务

    // ── 定位 ──
    projectId?:   string,            // scope=workitem/plan 时必填（下游 API 强制要求）；
                                     // scope=project 时可选（不填=列表，填=详情）；
                                     // scope=member 时必填
    workItemId?:  string,            // scope=workitem，填=查单条详情，不填=列表
    planId?:      string,            // scope=plan，填=查单条详情，不填=列表

    // ── 条件筛选 ──
    keyword?:     string,            // 模糊匹配名称/标题
    filters?: {                      // 按 scope 不同
        status?:        string,
        workItemType?:  string,
        assigneeId?:    string,
        iterationId?:   string,
        parentId?:      string,
    },

    // ── 排序与分页 ──
    sortBy?:      string,            // 默认 scope=workitem 时 "updatedTime"，其余 "createdTime"
    sortOrder?:   "ASC" | "DESC",    // 默认 "DESC"
    view?:        "LIST" | "TREE",   // scope=workitem 可用，默认 LIST
    pageSize?:    int,               // 默认 20，最大 100
    pageNum?:     int,               // 默认 1

    // ── 响应控制 ──
    fields?:      string,            // 逗号分隔返回字段。不填=摘要字段，填 "full"=全部
                                     // fields 仅控制主资源字段，
                                     // include 内联的关联资源始终返回其摘要字段集
    include?:     string[]           // 内联关联数据。关联资源始终返回摘要字段集
                                     // scope=workitem: ["children"]（子项列表）
                                     //   view=TREE 时返回嵌套树形 JSON；
                                     //   include=["children"] 返回平铺列表+每项 children 数组，互补不重叠
                                     // 待下游支持后扩展: ["parent","comments","workHours"]
                                     // scope=project: ["members","iterations","plans"]
)
```

**`fields` 默认摘要字段集**：

```
scope=project  → id, name, projectType, createdTime
scope=workitem → id, title, status, assigneeId, priority, workItemType, updatedTime
scope=plan     → id, name, startDate, endDate, status, projectId
scope=member   → userId, name, role, email
scope=workbench → id, title, status, projectId, projectName, workItemType, updatedTime
```

**路由规则（基于旧工程 AdapterApiClient 代码事实）**：

```
scope=project,   projectId 为空 → codebuild GET  /v1/domain/project/getProjectList
scope=project,   projectId 有值 → codearts  POST /project/info/detail/get
scope=workitem,  workItemId 有值 → codearts  GET  /project/issue/detail
                                     // 注意: 下游需要 projectId + issueId + category 三个参数
                                     // Service 层内部按 workItemId 先查列表获取 category 再调 detail
scope=workitem,  workItemId 为空 → codearts  POST /project/issue/list
                                     // 旧工程下游 issueType 为 query param 必填；
                                     // Service 层: filters.workItemType 为空时不传 issueType 参数或传通配值
scope=plan,      planId 有值     → codearts  GET  /project/plans/details
scope=plan,      planId 为空     → codearts  GET  /project/plans/list
scope=member,    projectId 有值  → codearts  GET  /projectAPI/queryProjectUsers
scope=workbench, 无需 projectId    → codearts  POST /project/issue/myWorkbench/issues
```

---

### 6.2 `ipd_create` — 统一创建入口

> **@Tool description**: `统一创建入口。根据 scope 选填对应的子对象（project/workitems/plan）。scope=workitem 时 workitems 为数组：一个元素=单条，多个元素=批量创建。创建前先调 describe 获取可用状态/类型/优先级等枚举值。成功后返回资源摘要。`

**替代原有**：`createProject` / `createWorkItems` / `createPlan`（3 → 1）

```
ipd_create(
    scope:        string,            // 必填: "project" | "workitem" | "plan"

    // ── scope 专属子对象（LLM 根据 scope 填对应的，不会串字段） ──

    project?: {
        projectName:    string,      // 必填: 项目名称（对齐旧工程 mcp-project.json）
        assignId:       string,      // 必填: 项目负责人（平台用户ID，先调 describe 查成员）
        type:           int,         // 必填: 项目类型: 2=敏捷 3=IPD独立软件 4=IPD系统集成
        groupId?:       string,      // 所属组织ID
        enProjectName?: string,      // 英文名
    },

    workitems?: [{          // scope=workitem，数组格式：单条=[{...}]，批量=[{...},{...}]
        projectId:      string,      // 必填: 所属项目
        title:          string,      // 必填: 标题
        description:    string,      // 必填: 描述（与旧工程契约一致）
        workItemType:   string,      // 必填: 类型（先调 describe aspect=workItemType）
        assigneeId?:    string,
        priority?:      string,      // 先调 describe aspect=priority 获取可选值
        parentId?:      string,
        iterationId?:   string,
        planStartDate?: string,      // yyyy-MM-dd，Service 层转为 Unix 时间戳
        planEndDate?:   string,      // yyyy-MM-dd，Service 层转为 Unix 时间戳

        // ── IPD 跨类型追溯字段（可选，旧工程 mcp-workitem.json 已定义） ──
        ir2rr?:         string,      // IR 关联的 RR 的 ID
        us2rr?:         string,      // US 关联的 RR 的 ID
        bug2ir?:        string,      // Bug 关联的 IR 的 ID
    }],

    plan?: {
        projectId:      string,      // 必填: 所属项目
        name:           string,      // 必填: 计划名称
        category:       string,      // 必填: "PI" | "Iteration" | "PlanMilestone"
        owner:          string,      // 必填: 责任人用户ID（先调 describe aspect=assignableUsers）
        startDate:      string,      // 必填: yyyy-MM-dd，Service 层转为 Unix 时间戳
        endDate:        string,      // 必填: yyyy-MM-dd，Service 层转为 Unix 时间戳
        description?:   string,
        parentId?:      string,      // Iteration 时必填：父发布计划(PI)的ID
    }
)
```

> **templateId**: 旧工程 `mcp-project.json` 的 createProject 无此字段。设计文档中已移除，改为旧工程事实的 `type`（int 枚举）。

**路由规则（基于旧工程 AdapterApiClient 代码事实）**：

```
scope=project  → custom  POST /addProject
scope=workitem → 单条(codearts POST /project/issue/create) / 批量(codearts POST /project/issue/batchCreate)
scope=plan     → codearts POST /project/plans/create
```

**返回值**（创建成功后直接返回资源摘要）：

```json
{
  "created": true,
  "resource": {
    "id": "wi-12345",
    "title": "登录页面Bug修复",
    "status": "open",
    "assigneeId": "u001",
    "url": "https://ipd.example.com/workitem/wi-12345"
  }
}
```

---

### 6.3 `ipd_update` — 统一更新入口（含内联工时）

> **@Tool description**: `统一更新入口。单条更新传 id + data（只传要改的字段），批量同字段更新传 ids + data。workHours 填了会自动记工时。returnFields 默认只返 status。如果返回 partialFailure，可单独再调用一次只传 workHours + workDate 补记工时。`

**替代原有**：`updateProject` / `updateWorkItems` / `updatePlan` / `createWorkHour`（4 → 1）

```
ipd_update(
    scope:        string,            // 必填: "project" | "workitem" | "plan"
    id?:          string,            // 单条更新: 资源 ID（与 ids 二选一）
    ids?:         string[],          // 批量同字段更新: ID 列表（与 id 二选一，scope=workitem 可用）
                                     // 示例: ids=["wi-1","wi-2"], data={status:"已完成"} → 全部改为已完成
                                     // 异构更新（不同字段）需多次调用 ipd_update 传 id

    // ── 更新字段（全部可选，传了就覆盖） ──
    data: {
        title?:         string,
        description?:   string,
        status?:        string,      // workitem 状态，先调 describe aspect=status
        assigneeId?:    string,
        priority?:      string,
        projectName?:    string,      // project 名称
        name?:          string,      // plan 名称
        assignId?:      string,      // project 负责人
        startDate?:     string,      // plan
        endDate?:       string,      // plan
        planStartDate?: string,      // workitem，Service 层转为 Unix 时间戳
        planEndDate?:   string,      // workitem，Service 层转为 Unix 时间戳
    },

    // ── 内联操作（省回合） ──
    workHours?:   number,            // 工时（小时），填了就自动记工时
    workDate?:    string,            // 工时日期，默认当天
    workDesc?:    string,            // 工时说明

    // ── 响应控制 ──
    returnFields?: string            // 控制返回字段，默认只返 "status"
)
```

**路由规则（基于旧工程 AdapterApiClient 代码事实）**：

```
scope=project  → custom  POST /updateProject
scope=workitem → 单条(id): codearts POST /project/issue/update
                 批量(ids): codearts POST /project/issue/batchUpdate
                 + 如果 workHours 非空 → codearts POST /project/workhour/create
scope=plan     → codearts POST /project/plans/update
```

**事务性说明**（非原子，先 update 后记工时，明确返回逐条结果）：

```json
// update 成功 + 工时成功
{
  "updated": true,
  "workHour": { "logged": true, "id": "wh-001" }
}

// update 成功 + 工时失败
{
  "updated": true,
  "workHour": { "logged": false, "error": "下游工时服务超时" },
  "partialFailure": true,
  "hint": "工作项已更新成功，工时记录失败。调用 ipd_update(scope=workitem, id=\"wi-12345\", workHours=2, workDate=\"2026-11-29\") 补记工时"
}

// update 失败
{
  "error": { "code": "DOWNSTREAM_ERROR", "message": "...", "retryable": true }
  // 不记工时
}
```

**注意**：`comment` 暂不内联，等确认下游有 workitem 评论 API 后追加。

---

### 6.4 `ipd_manageMembers` — 成员管理

> **@Tool description**: `项目成员管理专用工具。add/remove/updateRole 三个数组独立操作，可同时传也可以只传一个。添加成员时 role 默认为 member；更新角色时 role 必填。操作非原子，返回每条结果的成败状态。`

**替代原有**：`addProjectMembers` / `removeProjectMembers` / `updateProjectMembers`（3 → 1）

```
ipd_manageMembers(
    projectId:    string,            // 必填: 项目ID。Service 层内部查 queryAppStageProjectMappings
                                     // 获取 serviceCode 后转发下游

    add?:         [{
        userId:   string,            // 必填
        role?:    string             // 如 owner/member/guest，默认 member
                                     // Service 层转为 roleCode: integer
    }],

    remove?:      string[],          // 用户 ID 列表

    updateRole?:  [{
        userId:   string,            // 必填
        role:     string             // 必填
    }],

    reason?:      string             // 操作说明（审计用）
)
```

> **serviceCode 映射**: 旧工程 member 管理接口下游接收 `serviceCode`（AppStage 服务编码），而非 `projectId`。Service 层在调用下游前通过 `queryAppStageProjectMappings` 查询映射表完成 projectId→serviceCode 转换。该接口在旧工程 `mcp-project.json` 中定义为 `queryAppStageProjectMappings`，返回 `{projectId, projectName, serviceCode, codeartsProjectId}`。

**路由规则（基于旧工程 mcp-project.json 事实）**：

```
add 非空        → custom POST /addMember
updateRole 非空 → custom POST /updateMember
remove 非空     → custom POST /deleteMember
三者可同时存在，顺序：add → updateRole → remove
```

**非原子执行，明确返回每条结果**：

```json
{
  "results": {
    "add": [
      {"userId": "u001", "success": true},
      {"userId": "u002", "success": false, "error": "用户已在项目中"}
    ],
    "updateRole": [
      {"userId": "u003", "success": true}
    ],
    "remove": [
      {"userId": "u004", "success": true}
    ]
  },
  "partialFailure": true,
  "summary": "3 项成功, 1 项失败"
}
```

---

### 6.5 `ipd_delete` — 删除入口（含二次确认状态机）

> **@Tool description**: `删除操作。reason 必填，说明为什么要删。首次调用（不传 confirmToken）会返回预览+confirmToken，不会真正执行。用户确认后再调一次，传 confirmToken 和相同的 scope/ids/permanent 执行删除。如果 confirmToken 丢失或过期，重新发起首次调用即可。`

**替代原有**：`deleteProject` / `deleteWorkItems` / `deletePlans`（3 → 1）

```
ipd_delete(
    scope:              string,      // 必填: "project" | "workitem" | "plan"
    projectId?:         string,      // scope=workitem/plan 时必填（下游 API 强制要求）
    ids:                string[],    // 必填: 要删除的 ID 列表
    reason:             string,      // 必填: 删除理由

    // ── scope=workitem 专属 ──
    permanent:       boolean,     // scope=workitem 时必填: true=永久删除不可恢复，false=软删除可回收站恢复
                                     // （对齐旧工程 is_permanent_delete 必填 boolean）
    confirmToken?:  string       // 二次确认时传入，首次调用不填
)
```

> **permanent**: 旧工程 `mcp-workitem.json` 的 `batchDeleteWorkItems` 中 `is_permanent_delete` 为必填 boolean。设计文档保留此语义，更名为 `permanent`，scope=workitem 时必填，由 LLM 显式指定。

**二次确认状态机**：

```
┌────────────────────────────────────────────────────────────────┐
│  第一步：LLM 发 delete（不传 confirmToken）                     │
│    → 服务端返回预览，不执行删除                                  │
│    → {"confirmRequired": true,                                  │
│       "confirmToken": "abc123",                                 │
│       "expiresIn": 300,                                         │
│       "preview": { "scope":"workitem", "ids":[...],             │
│                    "permanent":true,                            │
│                    "summary": "将永久删除3个工作项" }}           │
│                                                                │
│  第二步：用户在 5 分钟内回复"确认"                               │
│    → LLM 发 delete（带 confirmToken="abc123"，scope/ids 必须    │
│       与第一步完全一致）                                          │
│    → 服务端比对 scope + ids hash → 一致则执行 → 返回结果         │
│    → 不一致 → 返回 CONFIRM_MISMATCH，需重新发起                  │
│                                                                │
│  用户回复"取消"或 5 分钟超时 → confirmToken 失效                │
│    → 再次调用返回 CONFIRM_EXPIRED，需重新发起                    │
└────────────────────────────────────────────────────────────────┘
```

**路由规则（基于旧工程 AdapterApiClient 代码事实）**：

```
scope=project  → custom  POST /deleteProject（逐条）
scope=workitem → codearts POST /project/issue/batchDelete
scope=plan     → codearts POST /project/plans/batchDelete
```

**安全门**：
- `reason` 必填，强制 LLM 说明意图
- `write-confirm: true` 时启用二次确认状态机
- `write-confirm: false` 时跳过确认直接执行（仅 `project-admin` 可用 `scope=project`）
- `read-only: true` 时所有删除返回 403

---

### 6.6 `ipd_describe` — 元数据字典（按需取维度）

> **@Tool description**: `项目元数据字典，用于获取创建/更新工作项时的合法值（状态、类型、优先级等）。aspect 必选一个维度，按需获取，不要每次都选 all（all 会并行调 6 个下游接口，token 量大）。常用：查状态传 status，查可分配人传 assignableUsers，查迭代传 iterations。`

**替代原有**：`listProjectStatus` + `getOrgStructure` + `queryAppStageProjectMappings`（3 → 1）

```
ipd_describe(
    projectId?:   string,            // aspect≠org | mappings 时必填
    aspect:       "status" | "workItemType" | "priority"        // 以上需要 projectId
                | "assignableUsers" | "iterations"             // 以上需要 projectId
                | "org"                                         // 不需要 projectId
                | "mappings"                                     // 不需要 projectId
                | "all",                                        // 需要 projectId，返回全量（仅当确实需要时使用）
    keyword?:     string             // aspect=org | assignableUsers 时用于搜索过滤
)
```

**路由规则（基于旧工程代码事实）**：

```
aspect=status          → codearts GET  /project/field/status?projectId=xxx         ← 旧工程已有
aspect=workItemType    → [需新开发下游 API 或从 /project/issue/list 元数据中提取]  ← 旧工程无独立接口
aspect=priority        → [需新开发下游 API 或从 /project/field/status 扩展]        ← 旧工程无独立接口
aspect=assignableUsers → codearts GET  /projectAPI/queryProjectUsers?projectId=xxx ← 旧工程已有
                                     // 注意: 当前返回全部项目成员（不做"可分配"过滤），语义为宽松映射
aspect=iterations      → codearts GET  /project/plans/list?projectId=xxx           ← 旧工程已有
aspect=org             → custom  POST /getGroup                                   ← 旧工程已有
aspect=mappings        → [旧工程 queryAppStageProjectMappings]                     ← 旧工程已有
aspect=all             → 并行调用以上全部（除 mappings），聚合返回
```

> **workItemType / priority**: 旧工程无独立的类型/优先级查询接口。这两个枚举值在旧工程中直接写在 tool description 或 schema enum 中。如果下游有对应的元数据端点，直接对接；如果没有，Service 层从 `/project/issue/list` 的返回元数据中提取缓存，或在代码中维护枚举映射表。

**返回示例（aspect=all）**：

```json
{
  "statuses": [
    {"id": "open", "name": "待处理"},
    {"id": "in_progress", "name": "进行中"},
    {"id": "done", "name": "已完成"}
  ],
  "workItemTypes": [
    {"name": "Bug"},
    {"name": "Task"}
  ],
  "priorities": ["P0", "P1", "P2", "P3"],
  "assignableUsers": [
    {"id": "u001", "name": "张三"},
    {"id": "u002", "name": "李四"}
  ],
  "iterations": [
    {"id": "sprint-1", "name": "Sprint 1", "state": "active"}
  ],
  "org": { "..." }
}
```

---

## 七、工具全景对照表

| # | 新工具 | 替代 v2 旧工具 | 覆盖功能 |
|---|--------|:---:|------|
| 1 | `ipd_query` | 8 | 所有只读查询（项目/工作项/计划/成员/状态） |
| 2 | `ipd_create` | 3 | 创建项目/工作项/计划 |
| 3 | `ipd_update` | 4 | 更新项目/工作项/计划 + 记工时 |
| 4 | `ipd_manageMembers` | 3 | 成员增删改角色（含 projectId→serviceCode 映射） |
| 5 | `ipd_delete` | 3 | 删除项目/工作项/计划（含软删除 + 二次确认） |
| 6 | `ipd_describe` | 3 | 项目元数据 + 组织架构 + 映射表 |
| **合计** | **6** | **22** | **100% 功能覆盖** |

---

## 八、典型场景调用次数

| 场景 | 旧设计 | 新设计 |
|------|:---:|:---:|
| "查看 XX 项目下所有 Bug" | 3 次 | **1 次** (`ipd_query` scope=workitem + filters) |
| "建一个 Bug 分配给张三" | 2 次 | **2 次** (`ipd_describe` → `ipd_create` scope=workitem) |
| "把 Bug 改成已完成，记 2 小时工时" | 2 次 | **1 次** (`ipd_update` + workHours) |
| "把张三踢出项目，把李四升为 owner" | 2 次 | **1 次** (`ipd_manageMembers`) |
| "删除 3 个已完成的工作项" | 1 次 | **2 次** (`ipd_delete` 预览 → `ipd_delete` 确认) |

---

## 九、与业界对照

| 维度 | 我们的 IPD | mcp-atlassian (Jira) | GitHub Official |
|------|:--:|:--:|:--:|
| 工具总数 | 6 | 98（可 toolset 缩减） | ~50+（按 toolset） |
| 查询合并 | ✅ 1 个 `ipd_query` | ❌ `jira_get_issue` + `jira_search` 分离 | ❌ `issue_read` + `search_issues` 分离 |
| 内联操作 | ✅ update 内联 workHours | ✅ update 内联 transition/comment/worklog | ❌ 无 |
| Token 控制 | ✅ fields 默认摘要 + returnFields | ✅ fields / returnFields / comment_limit | ❌ 无 |
| 安全开关 | ✅ read-only / write-confirm / tool-groups / rate-limit | ✅ READ_ONLY_MODE / TOOLSETS / ENABLED_TOOLS | ✅ --read-only / --toolsets |
| 项目 CRUD | ⚠️ 可选（tool-groups 控制） | ❌ 不暴露 | ⚠️ 仅创建仓库 |
| 元数据工具 | ✅ 1 个 `ipd_describe` 按 aspect 取 | ❌ 6 个分散式 | ❌ 极简 |
| 删除确认 | ✅ confirmToken + scope/ids hash | ❌ 无 | ❌ 无 |
| 错误规范 | ✅ 统一 code + retryable | ⚠️ 部分有 | ❌ 无 |
| 契约转换层 | ✅ MCP层 yyyy-MM-dd / 下游 Unix ts | ❌ 无 | ❌ 无 |

---

## 十、实现注意事项

1. **Service 层路由表**：`ipd_query` / `ipd_create` / `ipd_update` / `ipd_delete` 各需要一份 YAML 配置路由表，不做硬编码 if-else:

```yaml
routes:
  query:
    project:
      list:   { gateway: codebuild, path: /v1/domain/project/getProjectList, method: GET }
      detail: { gateway: codearts,  path: /project/info/detail/get,           method: POST }
    workitem:
      list:   { gateway: codearts,  path: /project/issue/list,                method: POST }
      detail: { gateway: codearts,  path: /project/issue/detail,              method: GET  }
    plan:
      list:   { gateway: codearts,  path: /project/plans/list,                method: GET  }
      detail: { gateway: codearts,  path: /project/plans/details,             method: GET  }
    member:
      list:   { gateway: codearts,  path: /projectAPI/queryProjectUsers,      method: GET  }
```

2. **contract 转换层**：Service 层在转发前负责 MCP 契约 → 下游契约的转换:
   - `yyyy-MM-dd` → Unix 时间戳（毫秒）
   - `projectId` → `serviceCode`（通过 `queryAppStageProjectMappings`）
   - `role: string` → `roleCode: integer`

3. **并行调用与降级**：`ipd_describe(aspect=all)` 并行调 6 个下游接口，单个超时用 `CompletableFuture.handle` 逐个降级（超时的 aspect 返回 null + 错误提示），其余正常返回。

4. **内联工时非事务**：先 update 后记工时。update 失败不记工时。update 成功但工时失败 → 返回 `partialFailure: true` + 明确提示。

5. **delete confirmToken**：存入 Redis（key: `ipd:confirm:{token} → {scope, idsHash, createdAt}` TTL=300s）。第二次调用比对 scope + idsHash 一致性和 token 有效性。

6. **scope 校验**：所有工具入口统一校验 scope 合法值 + 工具适用性。误传（如 `ipd_update(scope=member)`）返回 INVALID_SCOPE + 说明正确工具。

7. **manageMembers 命名**：当前阶段保留。如未来扩展 manage 到其他资源，改为 `manage(scope, ...)` 模式。

8. **向下兼容**：新工具上线后 v2 旧工具标记 `@Deprecated`，保留一个版本周期后下线。