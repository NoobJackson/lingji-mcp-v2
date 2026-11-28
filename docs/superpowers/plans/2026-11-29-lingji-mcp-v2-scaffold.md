# lingji-mcp-v2 工程脚手架与 mcp-agent 实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 搭建 lingji-mcp-v2 多模块 Maven 工程骨架，实现 mcp-common 极简共享库和 mcp-agent 样板服务（9 个工具），建立 CI 校验骨架。

**Architecture:** 多模块 Maven 项目（Java 17, Spring Boot 3.5, Spring AI MCP 1.1），按业务域拆分为 6 个独立可部署的 Spring Boot 服务，共享一个极简 mcp-common 库。认证通过入站 Filter 从 HTTP Header 提取，写入 Reactor Context，不出现在工具签名中。

**Tech Stack:** Java 17, Spring Boot 3.5.16, Spring AI MCP Server WebMVC 1.1.3, Spring Cloud Alibaba 2025.0.0.0, Maven 3.9+, Lombok, JUnit 5

**Spec:** `reference/工程重构方案.md`（主）、`reference/工程问题总结.md`（辅）

## Global Constraints

- Java 17，源码和目标均设为 17
- Spring Boot 3.5.16，Spring AI MCP 1.1.3
- 工具名 = `动词+名词` camelCase，每域 ≤ 30 个
- `ctx`（McpRequestContext）不出现在任何 @Tool 方法签名中
- `additionalProperties: false`，所有约束在 inputSchema 中完整声明
- `@Valid` + Bean Validation 覆盖关键字段，失败返回可操作的中文错误消息
- mcp-common 极简：仅依赖 servlet-api + reactor-core + jackson（去掉 web/webflux/actuator）
- Skill 文件放仓库顶层 `skills/` 目录，不进 classpath

## Review Focus

1. **空 Token 请求**: 请求缺少 Authorization header → 应返回 401 而非 NPE 或静默通过
2. **无效枚举值**: 工具收到不在 enum 列表中的状态值 → 应返回 `"状态 code 'xxx' 无效，请先调用 listProjectStatus 获取可用状态"`
3. **额外未知字段**: 请求中包含 inputSchema 未声明的字段（additionalProperties: false）→ 应拒绝并提示未知字段名
4. **并发 ctx 污染**: 两个并发请求共享线程池时 ctx 不应串 — ThreadLocal 正确隔离。Task 2 Step 8a 测试。
5. **Nacos 注册失败** ⚠️ **不在本计划范围**：本计划不引入 Nacos 依赖（mcp-agent 当前阶段直接调用下游 HTTP，不注册服务）。Nacos 优雅降级放入后续 `mcp-ipd` 服务计划。

---

### Task 1: 根 POM 与项目骨架

**Files:**
- Create: `lingji-mcp-v2/pom.xml`
- Create: `lingji-mcp-v2/.gitignore`
- Create: `lingji-mcp-v2/README.md`

**Interfaces:**
- Produces: 根 BOM，统一管理所有子模块的依赖版本。子模块通过 `<parent>` 引用。

- [ ] **Step 1: 创建根 pom.xml**

```xml
<!-- 根 POM，packaging=pom，含 6 个子模块 -->
<!-- groupId=com.lingji.mcp, artifactId=lingji-mcp-v2, version=2.0.0-SNAPSHOT -->
<!-- 属性: java.version=17, spring-boot.version=3.5.16, spring-cloud.version=2025.0.0, spring-cloud-alibaba.version=2025.0.0.0, spring-ai.version=1.1.3 -->
<!-- dependencyManagement 导入 spring-boot-dependencies, spring-cloud-dependencies, spring-cloud-alibaba-dependencies BOM -->
<!-- dependencyManagement 声明 spring-ai-starter-mcp-server-webmvc, mcp-common, lombok -->
<!-- pluginManagement 配置 spring-boot-maven-plugin (exclude lombok), maven-compiler-plugin (source=17, target=17, parameters=true, lombok annotation processor) -->
<!-- repositories: spring-milestones, spring-releases -->
```

根 POM 依赖版本参考老工程 `reference/lingji-mcp/pom.xml`。

- [ ] **Step 2: 创建 .gitignore**

```
target/
*.class
*.jar
*.war
.idea/
*.iml
.vscode/
*.log
.env
```

- [ ] **Step 3: 创建 README.md**

一句话描述 + 六个服务列表 + 快速启动命令。

- [ ] **Step 4: 验证 Maven 编译**

Run: `mvn validate` from `lingji-mcp-v2/`
Expected: BUILD SUCCESS

- [ ] **Step 5: Commit**

```bash
git add pom.xml .gitignore README.md
git commit -m "chore: init lingji-mcp-v2 root pom with dependency management"
```

---

### Task 2: mcp-common 极简共享库

**Files:**
- Create: `lingji-mcp-v2/mcp-common/pom.xml`
- Create: `lingji-mcp-v2/mcp-common/src/main/java/com/lingji/mcp/common/context/McpRequestContext.java`
- Create: `lingji-mcp-v2/mcp-common/src/main/java/com/lingji/mcp/common/auth/McpAuthContextFilter.java`
- Create: `lingji-mcp-v2/mcp-common/src/main/java/com/lingji/mcp/common/response/UnifiedMcpResponse.java`
- Create: `lingji-mcp-v2/mcp-common/src/main/java/com/lingji/mcp/common/exception/GlobalMcpExceptionHandler.java`
- Create: `lingji-mcp-v2/mcp-common/src/main/java/com/lingji/mcp/common/exception/McpBusinessException.java`
- Create: `lingji-mcp-v2/mcp-common/src/test/java/com/lingji/mcp/common/context/McpRequestContextTest.java`
- Create: `lingji-mcp-v2/mcp-common/src/test/java/com/lingji/mcp/common/auth/McpAuthContextFilterTest.java`

**Interfaces:**
- Consumes: 根 POM 的 `<parent>` 引用和 `<dependencyManagement>` 版本
- Produces:
  - `McpRequestContext`: record，字段 `userId: String`, `tenantId: String`, `tenantCode: String`, `token: String`, `traceId: String`。仅服务端内部使用。
  - `McpAuthContextFilter`: `OncePerRequestFilter`，从 Header 提取 `Authorization`, `X-User-Id`, `X-Tenant-Id`, `X-Trace-Id`，构造 McpRequestContext 写入 `request.setAttribute`。不在此阶段验签（验签逻辑在后续 task 从老工程搬迁 JWTUtils/MossTokenValidateUtil 后加入）。
  - `UnifiedMcpResponse<T>`: record，字段 `code: int`, `message: String`, `data: T`。静态工厂方法 `success(T data)` 返回 code=0，`failure(int code, String message)` 返回错误。
  - `McpBusinessException`: extends RuntimeException，字段 `code: int`, `message: String`。
  - `GlobalMcpExceptionHandler`: `@RestControllerAdvice`，捕获 McpBusinessException → 返回 UnifiedMcpResponse.failure，捕获 Exception → 返回 code=500 + 通用错误消息（脱敏，不泄露堆栈）。

- [ ] **Step 1: 创建 mcp-common/pom.xml**

依赖列表（极简，对照 spec 第九节）：
- `spring-boot-starter-web`（提供 servlet-api + jackson + spring-web）
- `spring-boot-starter-validation`（Bean Validation）
- `spring-ai-starter-mcp-server-webmvc`
- `lombok`（provided）
- `spring-boot-starter-test`（test）

**不引入**: webflux, actuator, micrometer, httpclient, hutool, uni-openapi-sdk（这些在后续 task 中按需加入，当前 mcp-common 零冗余）。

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

public record UnifiedMcpResponse<T>(
    int code,
    String message,
    T data
) {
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

    public McpBusinessException(int code, String message) {
        super(message);
        this.code = code;
    }
}
```

- [ ] **Step 5: 创建 GlobalMcpExceptionHandler**

`@RestControllerAdvice`，两个 `@ExceptionHandler`：
- `McpBusinessException` → `UnifiedMcpResponse.failure(e.getCode(), e.getMessage())`
- `Exception` → `UnifiedMcpResponse.failure(500, "服务内部错误")`，WARN 日志记录真实异常

- [ ] **Step 6: 创建 McpAuthContextFilter**

```java
package com.lingji.mcp.common.auth;

import com.lingji.mcp.common.context.McpRequestContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class McpAuthContextFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(McpAuthContextFilter.class);
    public static final String CTX_ATTRIBUTE = "MCP_REQUEST_CONTEXT";

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");
        String userId = request.getHeader("X-User-Id");
        String tenantId = request.getHeader("X-Tenant-Id");
        String traceId = request.getHeader("X-Trace-Id");

        // 如果没有 Authorization header，直接返回 401
        if (authHeader == null || authHeader.isBlank()) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"code\":401,\"message\":\"缺少认证信息，请在 Authorization header 中提供有效的 token\"}");
            return;
        }

        if (traceId == null || traceId.isBlank()) {
            traceId = UUID.randomUUID().toString();
        }

        McpRequestContext ctx = McpRequestContext.builder()
                .userId(userId)
                .tenantId(tenantId)
                .tenantCode(null) // 由 token 验签后回填，当前 task 占位
                .token(authHeader.startsWith("Bearer ") ? authHeader.substring(7) : authHeader)
                .traceId(traceId)
                .build();

        request.setAttribute(CTX_ATTRIBUTE, ctx);

        log.debug("MCP context built: userId={}, tenantId={}, traceId={}", userId, tenantId, traceId);
        filterChain.doFilter(request, response);
    }
}
```

- [ ] **Step 7: 编写 McpRequestContext 单元测试**

```java
// mcp-common/src/test/java/com/lingji/mcp/common/context/McpRequestContextTest.java
@Test
void shouldCreateContextWithAllFields() {
    McpRequestContext ctx = McpRequestContext.builder()
            .userId("user123")
            .tenantId("tenant456")
            .token("bearer-token-xxx")
            .traceId("trace-789")
            .build();
    assertEquals("user123", ctx.userId());
    assertEquals("tenant456", ctx.tenantId());
    assertEquals("bearer-token-xxx", ctx.token());
    assertEquals("trace-789", ctx.traceId());
    assertNull(ctx.tenantCode()); // 非必填，可空
}
```

- [ ] **Step 8: 编写 McpAuthContextFilter 单元测试**

```java
// mcp-common/src/test/java/com/lingji/mcp/common/auth/McpAuthContextFilterTest.java
// 使用 MockHttpServletRequest/Response + MockFilterChain
@Test
void shouldReturn401WhenNoAuthHeader()  // 验证 status=401
@Test
void shouldSetContextAttributeWithValidHeaders()  // 验证 request.getAttribute(CTX_ATTRIBUTE) 非空
@Test
void shouldUseAuthorizationHeaderAsToken()  // 验证 ctx.token() 正确提取
@Test
void shouldGenerateTraceIdWhenMissing()  // 验证 X-Trace-Id 缺失时自动生成 UUID
```

- [ ] **Step 8a: 编写并发 ctx 隔离测试**

```java
// mcp-common/src/test/java/com/lingji/mcp/common/auth/McpAuthContextFilterConcurrencyTest.java
@Test
void shouldIsolateContextBetweenConcurrentRequests() throws Exception {
    // 使用 ExecutorService 提交 10 个并发请求，每个携带不同的 X-User-Id
    // 验证每个请求在其 filter chain 中得到的 ctx.userId 与发送的 X-User-Id 一致
    // ThreadLocal 实现：验证线程间不互相污染
}
```

- [ ] **Step 9: 运行测试验证通过**

Run: `mvn test -pl mcp-common`
Expected: All 6 tests PASS (5 unit + 1 concurrency), BUILD SUCCESS

- [ ] **Step 10: Commit**

```bash
git add mcp-common/
git commit -m "feat(mcp-common): add minimal shared library with ctx, auth filter, response and exception handler"
```

---

### Task 3: mcp-agent 样板服务骨架

**Files:**
- Create: `lingji-mcp-v2/mcp-agent/pom.xml`
- Create: `lingji-mcp-v2/mcp-agent/src/main/java/com/lingji/mcp/agent/AgentApplication.java`
- Create: `lingji-mcp-v2/mcp-agent/src/main/resources/application.yml`
- Create: `lingji-mcp-v2/mcp-agent/src/test/java/com/lingji/mcp/agent/AgentApplicationTest.java`

**Interfaces:**
- Consumes:
  - 根 POM `<parent>`
  - `mcp-common` 依赖（McpAuthContextFilter, UnifiedMcpResponse, GlobalMcpExceptionHandler）
- Produces:
  - `AgentApplication`: Spring Boot 入口类，`@SpringBootApplication`，端口 8086
  - `application.yml`: 服务名 `mcp-agent`，端口 8086，禁用不必要的自动配置

- [ ] **Step 1: 创建 mcp-agent/pom.xml**

依赖：
- `spring-boot-starter-web`
- `spring-ai-starter-mcp-server-webmvc`
- `com.lingji.mcp:mcp-common:${project.version}`
- `lombok` (provided)
- `spring-boot-starter-test` (test)

使用 `spring-boot-maven-plugin` 打包为可执行 jar。

- [ ] **Step 2: 创建 AgentApplication.java**

```java
package com.lingji.mcp.agent;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class AgentApplication {
    public static void main(String[] args) {
        SpringApplication.run(AgentApplication.class, args);
    }
}
```

- [ ] **Step 3: 创建 application.yml**

```yaml
server:
  port: 8086

spring:
  application:
    name: mcp-agent
  ai:
    mcp:
      server:
        name: mcp-agent
        version: 2.0.0

logging:
  level:
    com.lingji.mcp: DEBUG
```

- [ ] **Step 4: 编写启动测试**

```java
// mcp-agent/src/test/java/com/lingji/mcp/agent/AgentApplicationTest.java
@SpringBootTest
class AgentApplicationTest {
    @Test
    void contextLoads() {
        // 验证 Spring 上下文正常启动
    }
}
```

- [ ] **Step 5: 运行测试验证启动**

Run: `mvn test -pl mcp-agent`
Expected: contextLoads PASS, BUILD SUCCESS

- [ ] **Step 6: 在根 POM 中添加 mcp-agent 模块**

Root `pom.xml` 的 `<modules>` 中添加 `<module>mcp-agent</module>`。

- [ ] **Step 7: Commit**

```bash
git add mcp-agent/ pom.xml
git commit -m "feat(mcp-agent): add bootable service skeleton on port 8086"
```

---

### Task 4: mcp-agent 工具接口与 Payload 定义

**Files:**
- Create: `lingji-mcp-v2/mcp-agent/src/main/java/com/lingji/mcp/agent/tool/AgentRegistryTool.java`
- Create: `lingji-mcp-v2/mcp-agent/src/main/java/com/lingji/mcp/agent/tool/AgentDiscoveryTool.java`
- Create: `lingji-mcp-v2/mcp-agent/src/main/java/com/lingji/mcp/agent/tool/payload/RegisterAgentPayload.java`
- Create: `lingji-mcp-v2/mcp-agent/src/main/java/com/lingji/mcp/agent/tool/payload/SearchAgentPayload.java`

**Interfaces:**
- Consumes: mcp-agent 骨架（Task 3）, mcp-common（McpRequestContext, UnifiedMcpResponse）
- Produces:
  - `AgentRegistryTool`: `@Tool` 类，包含 `registerAgent`, `updateAgent`, `deleteAgent`, `getAgent`, `listAgents`
  - `AgentDiscoveryTool`: `@Tool` 类，包含 `searchAgents`, `getAgentCapabilities`, `recommendAgents`, `getAgentStats`
  - 各 Payload 类：`@Valid` + Bean Validation + `enum` + `additionalProperties: false`

**工具清单（对照 spec 第八节，mcp-agent 域 9 个工具）：**

| 工具名 | 说明 |
|--------|------|
| `registerAgent` | 注册新智能体 |
| `updateAgent` | 更新智能体信息 |
| `deleteAgent` | 删除智能体 |
| `getAgent` | 获取单个智能体详情 |
| `listAgents` | 分页列出智能体 |
| `searchAgents` | 按条件搜索智能体 |
| `getAgentCapabilities` | 获取智能体能力清单 |
| `recommendAgents` | 按任务推荐智能体 |
| `getAgentStats` | 获取智能体使用统计 |

- [ ] **Step 1: 创建 RegisterAgentPayload**

```java
// mcp-agent/src/main/java/.../tool/payload/RegisterAgentPayload.java
// 使用 record，字段：
// - @NotBlank String name (智能体名称)
// - @NotBlank String description (描述, ≤ 500 字)
// - @NotNull List<String> capabilities (能力标签)
// - String endpoint (服务端点 URL)
// - @NotBlank String ownerId (负责人 ID)
// 全 camelCase，additionalProperties: false
```

- [ ] **Step 2: 创建 SearchAgentPayload**

```java
// SearchAgentPayload record:
// - String keyword (搜索关键词)
// - List<String> capabilities (能力筛选)
// - @Min(1) @Max(100) int pageSize=20
// - @Min(1) int pageNum=1
```

- [ ] **Step 3: 创建 AgentRegistryTool（工具定义 + 占位实现）**

所有方法返回 `UnifiedMcpResponse`，当前 body 抛出 `UnsupportedOperationException("not implemented")`，等 Task 5 的 Service 层实现后替换。

每个 @Tool 方法的 description ≤ 150 字，不含 SOP 步骤。

示例：
```java
@Component
public class AgentRegistryTool {

    @Tool(description = "注册一个新的智能体到平台。需要提供名称、描述、能力标签和负责人ID。")
    public UnifiedMcpResponse<Map<String, Object>> registerAgent(
            @Valid RegisterAgentPayload payload) {
        throw new McpBusinessException(501, "registerAgent 功能开发中");
    }
    // ... 其余 4 个方法
}
```

- [ ] **Step 4: 创建 AgentDiscoveryTool（工具定义 + 占位实现）**

同上，4 个 @Tool 方法，占位实现。

- [ ] **Step 5: 编写 Payload 校验测试**

```java
// mcp-agent/src/test/java/com/lingji/mcp/agent/tool/payload/PayloadValidationTest.java
@Test
void shouldRejectEmptyAgentName() // name 为空 → ConstraintViolation
@Test
void shouldRejectInvalidPageSize() // pageSize=0 → ConstraintViolation
@Test
void shouldRejectMissingOwnerId() // ownerId=null → ConstraintViolation
```

- [ ] **Step 6: 运行测试**

Run: `mvn test -pl mcp-agent`
Expected: All tests PASS

- [ ] **Step 7: Commit**

```bash
git add mcp-agent/src/main/java/com/lingji/mcp/agent/tool/
git commit -m "feat(mcp-agent): define 9 tool interfaces with validated payloads"
```

---

### Task 5: mcp-agent Service 层 + 老工程逻辑搬迁

**Files:**
- Create: `lingji-mcp-v2/mcp-agent/src/main/java/com/lingji/mcp/agent/service/AgentRegistryService.java`
- Create: `lingji-mcp-v2/mcp-agent/src/main/java/com/lingji/mcp/agent/service/AgentDiscoveryService.java`
- Create: `lingji-mcp-v2/mcp-agent/src/main/java/com/lingji/mcp/agent/config/AgentServiceConfig.java`
- Modify: `lingji-mcp-v2/mcp-agent/src/main/java/com/lingji/mcp/agent/tool/AgentRegistryTool.java`
- Modify: `lingji-mcp-v2/mcp-agent/src/main/java/com/lingji/mcp/agent/tool/AgentDiscoveryTool.java`
- Test: `lingji-mcp-v2/mcp-agent/src/test/java/com/lingji/mcp/agent/service/AgentRegistryServiceTest.java`
- Test: `lingji-mcp-v2/mcp-agent/src/test/java/com/lingji/mcp/agent/service/AgentDiscoveryServiceTest.java`

**Interfaces:**
- Consumes:
  - Task 4 的 Tool 类和 Payload 类
  - 老工程 `reference/lingji-mcp/mcp-server/src/main/java/.../service/AgentRegistryService.java` 和 `AgentDiscoveryService.java`（参考调用逻辑）
  - 老工程 `reference/lingji-mcp/mcp-common/src/main/java/.../client/` 下的 HTTP 调用支持类（RestClientSupport 模式）
- Produces:
  - `AgentRegistryService`: 封装 5 个注册相关操作的 HTTP 调用逻辑
  - `AgentDiscoveryService`: 封装 4 个发现相关操作的 HTTP 调用逻辑
  - `AgentServiceConfig`: 下游 Access Service URL 配置

- [ ] **Step 1: 创建 AgentServiceConfig**

```java
@Configuration
@ConfigurationProperties(prefix = "mcp.agent.service")
public class AgentServiceConfig {
    private String baseUrl;  // 下游 Access Service 的基础 URL
}
```

在 `application.yml` 中添加：
```yaml
mcp:
  agent:
    service:
      base-url: ${AGENT_SERVICE_URL:http://localhost:8080}
```

- [ ] **Step 2: 从老工程搬迁 HTTP 调用工具类到 mcp-common**

从 `reference/lingji-mcp/mcp-common/src/main/java/.../client/` 搬迁：
- `RestClientSupport`（或等效的 WebClient 封装）
- 如果老工程用的是 RestTemplate，在新工程中创建等价的 `RestClientHelper`

这些放 mcp-common 是因为所有子模块都需要。

- [ ] **Step 3: 编写 AgentRegistryService**

```java
@Service
public class AgentRegistryService {
    // registerAgent(RegisterAgentPayload payload, McpRequestContext ctx) -> UnifiedMcpResponse
    // updateAgent(String agentId, UpdateAgentPayload payload, McpRequestContext ctx) -> UnifiedMcpResponse
    // deleteAgent(String agentId, McpRequestContext ctx) -> UnifiedMcpResponse
    // getAgent(String agentId, McpRequestContext ctx) -> UnifiedMcpResponse
    // listAgents(int pageNum, int pageSize, McpRequestContext ctx) -> UnifiedMcpResponse
}
```

调用下游 Access Service 的对应接口。ctx 从方法参数传入（不暴露在 Tool 签名中 — 从 Reactor Context 或 request attribute 获取后传入）。

- [ ] **Step 4: 编写 AgentDiscoveryService**

```java
@Service
public class AgentDiscoveryService {
    // searchAgents(SearchAgentPayload payload, McpRequestContext ctx) -> UnifiedMcpResponse
    // getAgentCapabilities(String agentId, McpRequestContext ctx) -> UnifiedMcpResponse
    // recommendAgents(String task, McpRequestContext ctx) -> UnifiedMcpResponse
    // getAgentStats(String agentId, McpRequestContext ctx) -> UnifiedMcpResponse
}
```

- [ ] **Step 5: 重写 AgentRegistryTool 和 AgentDiscoveryTool**

将占位实现替换为调用对应 Service。ctx 从静态工具方法 `McpAuthContextFilter.getCurrentContext()` 获取。

Tool 方法 signature 中无 ctx 形参：
```java
@Tool(description = "注册一个新的智能体到平台...")
public UnifiedMcpResponse<Map<String, Object>> registerAgent(@Valid RegisterAgentPayload payload) {
    McpRequestContext ctx = McpAuthContextFilter.getCurrentContext();
    return agentRegistryService.registerAgent(payload, ctx);
}
```

需要在 `McpAuthContextFilter` 中添加静态获取方法（用 ThreadLocal 或 RequestContextHolder）。

- [ ] **Step 6: 编写 Service 层单元测试**

Mock 下游 HTTP 调用，验证逻辑正确性：
- `shouldRegisterAgentSuccessfully`
- `shouldReturnErrorWhenDownstreamFails`
- `shouldSearchAgentsWithCorrectFilters`

- [ ] **Step 7: 运行测试**

Run: `mvn test -pl mcp-agent -pl mcp-common`
Expected: All tests PASS

- [ ] **Step 8: Commit**

```bash
git add mcp-agent/src/main/java/com/lingji/mcp/agent/service/ mcp-agent/src/main/java/com/lingji/mcp/agent/config/ mcp-agent/src/main/java/com/lingji/mcp/agent/tool/ mcp-common/src/main/java/com/lingji/mcp/common/
git commit -m "feat(mcp-agent): implement service layer with downstream HTTP calls, ported from legacy"
```

---

### Task 6: CI 校验骨架

**Files:**
- Create: `lingji-mcp-v2/ci/validate-tools.sh`
- Create: `lingji-mcp-v2/ci/check-tool-checklist.sh`
- Create: `lingji-mcp-v2/.github/workflows/ci.yml`

**Interfaces:**
- Consumes: 已定义的 @Tool 方法和 skill 文件
- Produces: CI 流水线，在 PR 时自动校验

- [ ] **Step 1: 创建 GitHub Actions CI 流水线**

```yaml
# .github/workflows/ci.yml
name: CI
on: [push, pull_request]
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with: { java-version: '17', distribution: 'temurin' }
      - run: mvn test --batch-mode
      - run: bash ci/validate-tools.sh
```

- [ ] **Step 2: 创建 validate-tools.sh**

从 `@Tool` 注解提取工具名，与 skill 的 `allowed-tools` 交叉验证：
1. 扫描所有 `@Tool(description=...)` → 提取实际工具名列表
2. 扫描所有 `skills/*/SKILL.md` 的 frontmatter `allowed-tools` → 提取引用
3. 报告悬空引用（allowed-tools 中存在但实际 @Tool 中不存在）
4. 报告未覆盖工具（有 @Tool 但无 skill 引用）→ warning 非 error

脚本在当前阶段输出 warning（因为还没创建 skills）。

- [ ] **Step 3: 创建 check-tool-checklist.sh**

运行 @Tool 方法的基本静态检查：
1. 工具名是否 camelCase
2. description 是否 ≤ 150 字
3. 参数是否有 `@Valid` 注解
4. 方法签名无 `McpRequestContext` 参数

- [ ] **Step 4: 本地验证脚本可运行**

Run: `bash ci/validate-tools.sh` and `bash ci/check-tool-checklist.sh`
Expected: 脚本执行无错误（当前阶段允许 warning）

- [ ] **Step 5: Commit**

```bash
git add ci/ .github/
git commit -m "ci: add tool validation scripts and GitHub Actions workflow"
```

---

### Task 7: Skills 目录与 mcp-agent Skill 文件

**Files:**
- Create: `lingji-mcp-v2/skills/register-agent/SKILL.md`
- Create: `lingji-mcp-v2/skills/search-agents/SKILL.md`
- Create: `lingji-mcp-v2/skills/README.md`

**Interfaces:**
- Consumes: mcp-agent 的 9 个 @Tool 方法
- Produces: skill 文件，纯编排说明书，不重复 schema 已有内容

- [ ] **Step 1: 创建 skills/README.md**

说明 skill 目录规范：
- 每个 skill 一个子目录，内含 SKILL.md
- frontmatter 必含 `name`, `description`, `allowed-tools`
- `allowed-tools` 列出的工具名必须对应真实 @Tool
- skill 只描述「何时用哪个工具、多工具编排流程」，不重复参数说明

- [ ] **Step 2: 创建 register-agent/SKILL.md**

```markdown
---
name: register-agent
description: 注册新智能体到灵畿平台
allowed-tools:
  - registerAgent
  - getAgent
  - listAgents
---

# 注册智能体

## 流程

1. 先调用 `listAgents` 检查是否已存在同名智能体
2. 使用 `registerAgent` 注册新智能体
3. 用 `getAgent` 验证注册结果
```

不写「name 参数怎么填」「capabilities 有哪些可选项」——这些在 tool 的 inputSchema 中。

- [ ] **Step 3: 创建 search-agents/SKILL.md**

类似结构，allowed-tools 包含 `searchAgents`, `getAgentCapabilities`, `recommendAgents`, `getAgentStats`。

- [ ] **Step 4: 验证 validate-tools.sh 对现有 skill 的检查**

Run: `bash ci/validate-tools.sh`
Expected: 无悬空引用 error，工具覆盖率报告正确

- [ ] **Step 5: Commit**

```bash
git add skills/
git commit -m "docs(skills): add skills directory and mcp-agent orchestration skills"
```

---

### Task 8: 整体构建验证 + 集成测试

**Files:**
- Create: `lingji-mcp-v2/mcp-agent/src/test/java/com/lingji/mcp/agent/integration/ToolsListTest.java`

**Interfaces:**
- Consumes: 所有已完成的 Task
- Produces: 端到端验证 — 服务启动后 `/mcp/tools/list` 返回的 schema 满足铁律验收标准

- [ ] **Step 1: 根 POM modules 列表完整**

确认根 pom.xml 的 `<modules>` 包含：`mcp-common`, `mcp-agent`。

- [ ] **Step 2: 全量编译**

Run: `mvn clean compile` from root
Expected: BUILD SUCCESS，无编译错误

- [ ] **Step 3: 全量测试**

Run: `mvn test` from root
Expected: All tests PASS, BUILD SUCCESS

- [ ] **Step 4: 编写集成测试 — 验证 tools/list 响应**

```java
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class ToolsListTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void toolsListShouldReturnNineTools() {
        // GET /mcp/tools/list → 响应 JSON 中包含 9 个 tool 定义
    }

    @Test
    void eachToolShouldHaveValidNameAndDescription() {
        // 每个 tool 的 name 是 camelCase，description 非空且 ≤ 150 字
    }

    @Test
    void eachToolInputSchemaShouldHaveAdditionalPropertiesFalse() {
        // 每个 tool 的 inputSchema.additionalProperties = false
    }

    @Test
    void noToolShouldExposeMcpRequestContextInSchema() {
        // 每个 tool 的 inputSchema.properties 不含 ctx/userToken/token 等字段
    }
}
```

- [ ] **Step 5: 运行集成测试**

Run: `mvn test -pl mcp-agent -Dtest=ToolsListTest`
Expected: 4 个集成测试 PASS（当前 Service 抛 501 不影响 tools/list 返回）

- [ ] **Step 6: Commit**

```bash
git add .
git commit -m "test(mcp-agent): add integration tests for tools/list contract validation"
```

---