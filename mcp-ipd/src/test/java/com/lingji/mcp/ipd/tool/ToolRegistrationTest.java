package com.lingji.mcp.ipd.tool;

import com.lingji.mcp.ipd.config.ToolCallbackProviderConfig;
import com.lingji.mcp.ipd.service.IpdDescribeService;
import com.lingji.mcp.ipd.service.IpdMemberService;
import com.lingji.mcp.ipd.service.IpdQueryService;
import com.lingji.mcp.ipd.service.IpdWriteService;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * 验证 6 个统一 @Tool 方法全部注册且可生成 JSON Schema。
 */
class ToolRegistrationTest {

    private static ToolCallbackProvider provider() {
        return new ToolCallbackProviderConfig().ipdToolCallbackProvider(new IpdTool(
                mock(IpdQueryService.class),
                mock(IpdWriteService.class),
                mock(IpdMemberService.class),
                mock(IpdDescribeService.class)));
    }

    @Test
    void shouldRegisterAll6ToolsWithSchemas() {
        ToolCallback[] callbacks = provider().getToolCallbacks();
        assertThat(callbacks).hasSize(6);

        for (ToolCallback callback : callbacks) {
            // 读取名称与 inputSchema，若 schema 生成失败会在此抛出
            assertThat(callback.getToolDefinition().name()).isNotBlank();
            assertThat(callback.getToolDefinition().inputSchema()).isNotBlank();
        }

        List<String> names = Arrays.stream(callbacks)
                .map(c -> c.getToolDefinition().name())
                .toList();
        assertThat(names).containsExactlyInAnyOrder(
                "ipd_query", "ipd_create", "ipd_update", "ipd_manageMembers", "ipd_delete", "ipd_describe");
    }
}
