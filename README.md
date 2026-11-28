# lingji-mcp-v2

灵畿平台 MCP Server v2 — 按业务域拆分的多模块 MCP 服务集合。

## 服务列表

| 服务 | 端口 | 说明 |
|------|------|------|
| mcp-common | — | 共享库（context/auth/response/exception） |
| mcp-agent | 8086 | 智能体注册与发现 |
| mcp-ipd | 8082 | IPD 项目/工作项/计划（待开发） |
| mcp-code | 8083 | 代码托管与检查（待开发） |
| mcp-build | 8084 | 构建/测试/流水线（待开发） |
| mcp-wiki | 8085 | Wiki 文件（待开发） |

## 快速启动

```bash
# 编译全部模块
mvn clean compile

# 启动 mcp-agent
mvn spring-boot:run -pl mcp-agent
```

## 技术栈

Java 17, Spring Boot 3.5, Spring AI MCP 1.1, Spring Cloud Alibaba 2025.0
