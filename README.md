# lingji-mcp-v2

灵畿平台 MCP Server v2 — 按业务域拆分的 MCP 服务。

## 核心原则

MCP 工具自解释：任何 LLM 只看 `tools/list` 返回的 `name + description + inputSchema` 即可正确调用所有工具，不依赖外部 skill。

## 服务

| 服务 | 端口 | 状态 |
|------|------|------|
| mcp-common | — | 共享库（context/auth/response） |
| mcp-ipd | 8082 | 6 工具（ipd_query/create/update/manageMembers/delete/describe） |

后续按需拆分：mcp-code / mcp-build / mcp-wiki。

## 快速启动

```bash
mvn clean compile
mvn spring-boot:run -pl mcp-ipd
# 本地 SDP 开发：
mvn spring-boot:run -pl mcp-ipd -Dspring-boot.run.profiles=local
```

## LLM 级测试

参见 [`llm-eval/README.md`](llm-eval/README.md)。

## 技术栈

Java 17, Spring Boot 3.5.16, Spring AI MCP 1.1.3