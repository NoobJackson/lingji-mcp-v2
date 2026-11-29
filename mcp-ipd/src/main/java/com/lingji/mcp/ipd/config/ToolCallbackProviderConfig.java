package com.lingji.mcp.ipd.config;

import com.lingji.mcp.ipd.tool.IpdTool;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 注册 IPD 域统一 MCP 工具（v3: 6 个工具替代原 22 个）。
 */
@Configuration
public class ToolCallbackProviderConfig {

    @Bean
    public ToolCallbackProvider ipdToolCallbackProvider(IpdTool ipdTool) {
        return MethodToolCallbackProvider.builder()
                .toolObjects(ipdTool)
                .build();
    }
}