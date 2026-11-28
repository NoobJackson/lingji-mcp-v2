package com.lingji.mcp.ipd.tool;

import com.lingji.mcp.ipd.config.ToolCallbackProviderConfig;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.execution.ToolExecutionException;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 验证 22 个 @Tool 方法全部注册且可生成 JSON Schema。
 */
class ToolRegistrationTest {

    private static ToolCallbackProvider provider() {
        return new ToolCallbackProviderConfig().ipdToolCallbackProvider(
                new IpdProjectTool(),
                new IpdWorkItemTool(),
                new IpdPlanTool(),
                new IpdMemberTool(),
                new IpdDashboardTool());
    }

    @Test
    void shouldRegisterAll22ToolsWithSchemas() {
        ToolCallback[] callbacks = provider().getToolCallbacks();
        assertThat(callbacks).hasSize(22);

        for (ToolCallback callback : callbacks) {
            // 读取名称与 inputSchema，若 schema 生成失败会在此抛出
            assertThat(callback.getToolDefinition().name()).isNotBlank();
            assertThat(callback.getToolDefinition().inputSchema()).isNotBlank();
        }

        List<String> names = Arrays.stream(callbacks)
                .map(c -> c.getToolDefinition().name())
                .toList();
        assertThat(names).containsExactlyInAnyOrder(
                "listProjects", "getProject", "createProject", "updateProject", "deleteProject", "listProjectStatus",
                "createWorkItems", "listWorkItems", "getWorkItem", "updateWorkItems", "deleteWorkItems",
                "listPlans", "createPlan", "updatePlan", "deletePlans",
                "listProjectMembers", "addProjectMembers", "removeProjectMembers", "updateProjectMembers", "getOrgStructure",
                "getDashboard", "createWorkHour");
    }

    @Test
    void shouldInvokePlaceholderAndThrowBusinessError() {
        ToolCallback callback = Arrays.stream(provider().getToolCallbacks())
                .filter(c -> c.getToolDefinition().name().equals("listProjects"))
                .findFirst()
                .orElseThrow();
        assertThatThrownBy(() -> callback.call("{}"))
                .isInstanceOf(ToolExecutionException.class)
                .hasMessageContaining("功能开发中");
    }
}
