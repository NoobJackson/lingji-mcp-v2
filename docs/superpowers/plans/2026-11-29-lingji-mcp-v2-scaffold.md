# lingji-mcp-v2 工程脚手架与 mcp-ipd 实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 搭建 lingji-mcp-v2 多模块 Maven 工程骨架，实现 mcp-common 极简共享库和 mcp-ipd 样板服务（22 个工具），建立 CI 校验骨架。

**Architecture:** 多模块 Maven 项目（Java 17, Spring Boot 3.5, Spring AI MCP 1.1），按业务域拆分独立 Spring Boot 服务。mcp-ipd 为第一个实现的服务（端口 8082），从老工程 40+ 个工具合并精简到 22 个。认证通过入站 Filter 从 HTTP Header 提取，不出现在工具签名中。

**Tech Stack:** Java 17, Spring Boot 3.5.16, Spring AI MCP Server WebMVC 1.1.3, Spring Cloud Alibaba 2025.0.0.0, Maven 3.9+, Lombok, JUnit 5

**Spec:** `reference/工程重构方案.md`（主）、`reference/工程问题总结.md`（辅）

## Global Constraints

- Java 17，源码和目标均设为 17
- Spring Boot 3.5.16，Spring AI MCP 1.1.3
- 工具名 = `动词+名词` camelCase，每域 ≤ 30 个
- `ctx`（McpRequestContext）不出现在任何 @Tool 方法签名中
- `additionalProperties: false`，所有约束在 inputSchema 中完整声明
- `@Valid` + Bean Validation 覆盖关键字段，失败返回可操作的中文错误消息
- mcp-common 极简：仅依赖 servlet-api + reactor-core + jackson（去掉 webflux/actuator）
- Skill 文件放仓库顶层 `skills/` 目录，不进 classpath

## Review Focus

1. **空 Token 请求**: 请求缺少 Authorization header → 应返回 401 而非 NPE
2. **无效枚举值**: 工具收到不在 enum 列表中的状态值 → 应返回中文可操作提示
3. **额外未知字段**: 请求中包含 inputSchema 未声明的字段 → 应拒绝
4. **并发 ctx 污染**: 并发请求 ThreadLocal 正确隔离
5. **Nacos 注册失败** ⚠️ 不在本计划范围，后续处理

---

### Task 1: 根 POM 与项目骨架 ✅ DONE

已完成。产出：
- `pom.xml` — 根 BOM（groupId=com.lingji.mcp, artifactId=lingji-mcp-v2, version=2.0.0-SNAPSHOT）
- `.gitignore`
- `README.md`
- `mcp-common/pom.xml`（占位，Task 2 重写）

Commit: `51ef551`

---

### Task 2: mcp-common 极简共享库

**Files:**
- Create: `lingji-mcp-v2/mcp-common/pom.xml`（重写占位文件）
- Create: `lingji-mcp-v2/mcp-common/src/main/java/com/lingji/mcp/common/context/McpRequestContext.java`
- Create: `lingji-mcp-v2/mcp-common/src/main/java/com/lingji/mcp/common/auth/McpAuthContextFilter.java`
- Create: `lingji-mcp-v2/mcp-common/src/main/java/com/lingji/mcp/common/response/UnifiedMcpResponse.java`
- Create: `lingji-mcp-v2/mcp-common/src/main/java/com/lingji/mcp/common/exception/GlobalMcpExceptionHandler.java`
- Create: `lingji-mcp-v2/mcp-common/src/main/java/com/lingji/mcp/common/exception/McpBusinessException.java`
- Create: `lingji-mcp-v2/mcp-common/src/test/java/com/lingji/mcp/common/context/McpRequestContextTest.java`
- Create: `lingji-mcp-v2/mcp-common/src/test/java/com/lingji/mcp/common/auth/McpAuthContextFilterTest.java`
- Create: `lingji-mcp-v2/mcp-common/src/test/java/com/lingji/mcp/common/auth/McpAuthContextFilterConcurrencyTest.java`

**Interfaces:**
- Consumes: 根 POM 的 `<parent>` 引用（Task 1）
- Produces:
  - `McpRequestContext`: record，字段 `userId`, `tenantId`, `tenantCode`, `token`, `traceId`
  - `McpAuthContextFilter`: `OncePerRequestFilter`，从 Header 提取认证信息，写入 request attribute + ThreadLocal，缺少 Authorization 时返回 401
  - `UnifiedMcpResponse<T>`: record(code, message, data)，静态工厂 `success()`/`failure()`
  - `McpBusinessException`: extends RuntimeException(code, message)
  - `GlobalMcpExceptionHandler`: `@RestControllerAdvice`，捕获业务异常返回结构化错误

- [ ] **Step 1: 重写 mcp-common/pom.xml**

依赖：
- `spring-boot-starter-web`（servlet-api + jackson）
- `spring-boot-starter-validation`
- `spring-ai-starter-mcp-server-webmvc`
- `lombok`（provided）
- `spring-boot-starter-test`（test）

**不引入**: webflux, actuator, micrometer, httpclient, hutool, uni-openapi-sdk。

- [ ] **Step 2: 创建 McpRequestContext**

```java
package com.lingji.mcp.common.context;
import lombok.Builder;

@Builder
public record McpRequestContext(
    String userId,
    String tenantId,
    String tenantCode,
    String token,
    String traceId
) {}
```

- [ ] **Step 3: 创建 UnifiedMcpResponse**

```java
package com.lingji.mcp.common.response;

public record UnifiedMcpResponse<T>(int code, String message, T data) {
    public static <T> UnifiedMcpResponse<T> success(T data) {
        return new UnifiedMcpResponse<>(0, "success", data);
    }
    public static <T> UnifiedMcpResponse<T> failure(int code, String message) {
        return new UnifiedMcpResponse<>(code, message, null);
    }
}
```

- [ ] **Step 4: 创建 McpBusinessException**

```java
package com.lingji.mcp.common.exception;
import lombok.Getter;

@Getter
public class McpBusinessException extends RuntimeException {
    private final int code;
    public McpBusinessException(int code, String message) { super(message); this.code = code; }
}
```

- [ ] **Step 5: 创建 GlobalMcpExceptionHandler**

`@RestControllerAdvice`:
- `@ExceptionHandler(McpBusinessException.class)` → `UnifiedMcpResponse.failure(e.getCode(), e.getMessage())`
- `@ExceptionHandler(Exception.class)` → code=500，"服务内部错误"，WARN 日志记录真实异常（不泄露堆栈）

- [ ] **Step 6: 创建 McpAuthContextFilter**

```java
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class McpAuthContextFilter extends OncePerRequestFilter {
    public static final String CTX_ATTRIBUTE = "MCP_REQUEST_CONTEXT";
    private static final ThreadLocal<McpRequestContext> CTX_HOLDER = new ThreadLocal<>();

    public static McpRequestContext getCurrentContext() {
        return CTX_HOLDER.get();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) {
        String authHeader = request.getHeader("Authorization");
        if (authHeader == null || authHeader.isBlank()) {
            response.setStatus(401);
            response.getWriter().write("{\"code\":401,\"message\":\"缺少认证信息\"}");
            return;
        }
        String token = authHeader.startsWith("Bearer ") ? authHeader.substring(7) : authHeader;
        String traceId = Optional.ofNullable(request.getHeader("X-Trace-Id")).orElse(UUID.randomUUID().toString());
        McpRequestContext ctx = McpRequestContext.builder()
            .userId(request.getHeader("X-User-Id"))
            .tenantId(request.getHeader("X-Tenant-Id"))
            .token(token)
            .traceId(traceId)
            .build();
        request.setAttribute(CTX_ATTRIBUTE, ctx);
        CTX_HOLDER.set(ctx);
        try { chain.doFilter(request, response); } finally { CTX_HOLDER.remove(); }
    }
}
```

- [ ] **Step 7: 编写 6 个单元测试**

Test cases:
1. `shouldCreateContextWithAllFields` — record builder 正常
2. `shouldReturn401WhenNoAuthHeader` — filter 返回 401
3. `shouldSetContextAttributeWithValidHeaders` — request attribute 正确
4. `shouldUseAuthorizationHeaderAsToken` — token 提取正确
5. `shouldGenerateTraceIdWhenMissing` — 缺失时生成 UUID
6. `shouldIsolateContextBetweenConcurrentRequests` — ThreadLocal 隔离

- [ ] **Step 8: 运行测试**

Run: `mvn test -pl mcp-common`
Expected: All 6 tests PASS, BUILD SUCCESS

- [ ] **Step 9: Commit**

```bash
git add mcp-common/
git commit -m "feat(mcp-common): add minimal shared library with ctx, auth filter, response and exception handler"
```

---

### Task 3: mcp-ipd 服务骨架

**Files:**
- Create: `lingji-mcp-v2/mcp-ipd/pom.xml`
- Create: `lingji-mcp-v2/mcp-ipd/src/main/java/com/lingji/mcp/ipd/IpdApplication.java`
- Create: `lingji-mcp-v2/mcp-ipd/src/main/resources/application.yml`
- Create: `lingji-mcp-v2/mcp-ipd/src/test/java/com/lingji/mcp/ipd/IpdApplicationTest.java`

**Interfaces:**
- Consumes: 根 POM + mcp-common（Task 2）
- Produces: Spring Boot 应用，端口 8082，服务名 mcp-ipd

- [ ] **Step 1: 创建 mcp-ipd/pom.xml**

依赖：spring-boot-starter-web, spring-ai-starter-mcp-server-webmvc, mcp-common, lombok(provided), spring-boot-starter-test(test)。使用 spring-boot-maven-plugin。

- [ ] **Step 2: 创建 IpdApplication.java**

`@SpringBootApplication`，main 方法。

- [ ] **Step 3: 创建 application.yml**

```yaml
server:
  port: 8082
spring:
  application:
    name: mcp-ipd
  ai:
    mcp:
      server:
        name: mcp-ipd
        version: 2.0.0
logging:
  level:
    com.lingji.mcp: DEBUG
```

- [ ] **Step 4: 编写 contextLoads 测试并验证**

Run: `mvn test -pl mcp-ipd`
Expected: 1 test PASS

- [ ] **Step 5: 根 POM 添加 mcp-ipd 模块**

Root `pom.xml` 的 `<modules>` 添加 `<module>mcp-ipd</module>`。

- [ ] **Step 6: Commit**

---

### Task 4: mcp-ipd 22 个工具接口与 Payload

**Files:**
- Create: `lingji-mcp-v2/mcp-ipd/src/main/java/com/lingji/mcp/ipd/tool/IpdProjectTool.java`
- Create: `lingji-mcp-v2/mcp-ipd/src/main/java/com/lingji/mcp/ipd/tool/IpdWorkItemTool.java`
- Create: `lingji-mcp-v2/mcp-ipd/src/main/java/com/lingji/mcp/ipd/tool/IpdPlanTool.java`
- Create: `lingji-mcp-v2/mcp-ipd/src/main/java/com/lingji/mcp/ipd/tool/IpdMemberTool.java`
- Create: `lingji-mcp-v2/mcp-ipd/src/main/java/com/lingji/mcp/ipd/tool/IpdDashboardTool.java`
- Create: `lingji-mcp-v2/mcp-ipd/src/main/java/com/lingji/mcp/ipd/tool/payload/*.java`（约 15 个 Payload 类）

**Interfaces:**
- Consumes: mcp-ipd 骨架（Task 3），mcp-common
- Produces: 22 个 @Tool 方法，camelCase，description ≤ 150 字，所有 Payload 含 @Valid + Bean Validation + enum

**工具清单（对照 spec 第八节）：**

| 工具名 | Tool 类 | 对应老功能 |
|--------|---------|-----------|
| `listProjects` | IpdProjectTool | getProjectList/listUserProjects/queryProjectList |
| `getProject` | IpdProjectTool | getProjectDetail/getProjectSummary |
| `createProject` | IpdProjectTool | createProject |
| `updateProject` | IpdProjectTool | updateProject |
| `deleteProject` | IpdProjectTool | deleteProject |
| `listProjectMembers` | IpdMemberTool | listProjectMembers |
| `addProjectMembers` | IpdMemberTool | addMembers |
| `removeProjectMembers` | IpdMemberTool | removeMembers |
| `updateProjectMembers` | IpdMemberTool | updateMembers |
| `getOrgStructure` | IpdMemberTool | queryOrgStructure |
| `listPlans` | IpdPlanTool | listPlans/queryPlans/getPlanDetail |
| `createPlan` | IpdPlanTool | createPlan |
| `updatePlan` | IpdPlanTool | updatePlan |
| `deletePlans` | IpdPlanTool | deletePlans |
| `createWorkItems` | IpdWorkItemTool | createWorkItem + batchCreateWorkItems（合并，内部路由单/批量/迭代） |
| `listWorkItems` | IpdWorkItemTool | listWorkItems + queryWorkItemTree（加 view: tree 选项） |
| `getWorkItem` | IpdWorkItemTool | getWorkItemDetail/getIssueDetail |
| `updateWorkItems` | IpdWorkItemTool | batchUpdateWorkItems + updateIssue |
| `deleteWorkItems` | IpdWorkItemTool | batchDeleteWorkItems |
| `listProjectStatus` | IpdProjectTool | listProjectStatus |
| `getDashboard` | IpdDashboardTool | getIpdDashboardPanel |
| `createWorkHour` | IpdDashboardTool | createProjectWorkHour |

- [ ] **Step 1: 创建 IpdProjectTool（6 个 @Tool 方法）**

关键 payload: `ProjectQueryPayload`(keyword, pageSize, pageNum), `ProjectPayload`(name, description, templateId 等)。所有方法返回 `UnifiedMcpResponse<...>`，占位实现抛 `McpBusinessException(501, "xxx 功能开发中")`。

- [ ] **Step 2: 创建 IpdWorkItemTool（5 个 @Tool 方法）**

关键 payload: `WorkItemCreatePayload`（@NotBlank title, @NotNull projectId, workItemType, status 等，enum 字段声明 enum），`WorkItemQueryPayload`（projectId, status, view: list|tree, pageSize, pageNum）。

`createWorkItems` 接受 `List<WorkItemCreatePayload>`，内部路由单条/批量/迭代。

- [ ] **Step 3: 创建 IpdPlanTool（4 个 @Tool 方法）**

- [ ] **Step 4: 创建 IpdMemberTool（5 个 @Tool 方法）**

- [ ] **Step 5: 创建 IpdDashboardTool（2 个 @Tool 方法）**

- [ ] **Step 6: 编写 Payload 校验测试**

验证：空 name → ConstraintViolation；无效 enum → ConstraintViolation；缺 projectId → ConstraintViolation。

- [ ] **Step 7: 运行测试并 Commit**

---

### Task 5: mcp-ipd Service 层 + 老工程逻辑搬迁

**Files:**
- Create: `lingji-mcp-v2/mcp-ipd/src/main/java/com/lingji/mcp/ipd/config/IpdServiceConfig.java`
- Create: `lingji-mcp-v2/mcp-ipd/src/main/java/com/lingji/mcp/ipd/service/IpdProjectService.java`
- Create: `lingji-mcp-v2/mcp-ipd/src/main/java/com/lingji/mcp/ipd/service/IpdWorkItemService.java`
- Create: `lingji-mcp-v2/mcp-ipd/src/main/java/com/lingji/mcp/ipd/service/IpdPlanService.java`
- Create: `lingji-mcp-v2/mcp-ipd/src/main/java/com/lingji/mcp/ipd/service/IpdMemberService.java`
- Create: `lingji-mcp-v2/mcp-ipd/src/main/java/com/lingji/mcp/ipd/service/IpdDashboardService.java`
- Create: `lingji-mcp-v2/mcp-ipd/src/main/java/com/lingji/mcp/ipd/client/IpdAccessClient.java`
- Modify: `lingji-mcp-v2/mcp-ipd/src/main/java/com/lingji/mcp/ipd/tool/*.java`（替换占位实现）
- Test: `lingji-mcp-v2/mcp-ipd/src/test/java/com/lingji/mcp/ipd/service/*Test.java`

**Interfaces:**
- Consumes: Task 4 的 Tool/Payload，老工程 reference/lingji-mcp/mcp-server 中对应的 Service 类（参考调用逻辑）
- Produces: 实际可调用的下游 HTTP 逻辑

- [ ] **Step 1: 创建 IpdServiceConfig**

```java
@Configuration
@ConfigurationProperties(prefix = "mcp.ipd.service")
public class IpdServiceConfig {
    private String baseUrl;
}
```

application.yml 添加 mcp.ipd.service.base-url 配置。

- [ ] **Step 2: 创建 IpdAccessClient**

封装下游 HTTP 调用（使用 RestTemplate 或 WebClient），处理 ctx 注入请求头（从 McpAuthContextFilter.getCurrentContext() 获取）。

- [ ] **Step 3-7: 逐个实现 5 个 Service 类**

每个 Service 注入 IpdAccessClient，方法签名: `public UnifiedMcpResponse<Xxx> methodName(XxxPayload payload)`，内部 `McpRequestContext ctx = McpAuthContextFilter.getCurrentContext()`。

实现策略：从老工程 `reference/lingji-mcp/mcp-server/src/main/java/.../service/IpdXxxService.java` 搬迁核心调用逻辑，但不搬老 Payload（376 个 → 用新的 15 个精简 Payload）。

- [ ] **Step 8: 替换 Tool 类的占位实现**

各 Tool 注入对应 Service，方法体调用 service 方法。

- [ ] **Step 9: 编写 Service 测试（Mock 下游）**

每个 Service 至少 2 个测试：正常返回 + 下游错误处理。

- [ ] **Step 10: 运行全量测试并 Commit**

---

### Task 6: CI 校验骨架

**Files:**
- Create: `lingji-mcp-v2/ci/validate-tools.sh`
- Create: `lingji-mcp-v2/.github/workflows/ci.yml`

- [ ] **Step 1: 创建 ci.yml** — Maven test + validate-tools.sh
- [ ] **Step 2: 创建 validate-tools.sh** — 扫描 @Tool → 交叉验证 skill allowed-tools
- [ ] **Step 3: 本地验证脚本可运行**
- [ ] **Step 4: Commit**

---

### Task 7: IPD Skill 文件

**Files:**
- Create: `lingji-mcp-v2/skills/create-work-items/SKILL.md`
- Create: `lingji-mcp-v2/skills/list-work-items/SKILL.md`
- Create: `lingji-mcp-v2/skills/README.md`

**内容约束:**
- Skill 只写多工具编排流程，不重复 schema 中的参数说明
- frontmatter 必含 name/description/allowed-tools
- allowed-tools 必须命中真实 @Tool 方法名

- [ ] **Step 1-3: 创建 3 个 skill 文件**
- [ ] **Step 4: 验证 validate-tools.sh 检查通过**
- [ ] **Step 5: Commit**

---

### Task 8: 整体构建验证 + 集成测试

- [ ] **Step 1: 根 POM modules 列表完整** — mcp-common, mcp-ipd
- [ ] **Step 2: `mvn clean compile`** — BUILD SUCCESS
- [ ] **Step 3: `mvn test`** — All tests PASS
- [ ] **Step 4: 集成测试** — `@SpringBootTest` 验证 tools/list 返回 22 个工具，每个 schema 满足铁律（name camelCase, description ≤ 150, additionalProperties: false, 无 ctx 字段）
- [ ] **Step 5: Commit**