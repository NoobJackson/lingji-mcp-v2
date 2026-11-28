package com.lingji.mcp.ipd.config;

import com.lingji.mcp.ipd.tool.IpdDashboardTool;
import com.lingji.mcp.ipd.tool.IpdMemberTool;
import com.lingji.mcp.ipd.tool.IpdPlanTool;
import com.lingji.mcp.ipd.tool.IpdProjectTool;
import com.lingji.mcp.ipd.tool.IpdWorkItemTool;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 将 5 个 @Tool 注解的工具类注册到 MCP Server。
 *
 * <p>Spring AI 1.1.x 的注解扫描器仅识别 spring-ai-community 的 @McpTool 注解，
 * 因此此处通过 {@link MethodToolCallbackProvider} 显式注册标准 @Tool 方法。
 */
@Configuration
public class ToolCallbackProviderConfig {

    @Bean
    public ToolCallbackProvider ipdToolCallbackProvider(
            IpdProjectTool projectTool,
            IpdWorkItemTool workItemTool,
            IpdPlanTool planTool,
            IpdMemberTool memberTool,
            IpdDashboardTool dashboardTool) {
        return MethodToolCallbackProvider.builder()
                .toolObjects(projectTool, workItemTool, planTool, memberTool, dashboardTool)
                .build();
    }
}
