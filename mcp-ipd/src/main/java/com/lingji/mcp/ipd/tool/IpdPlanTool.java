package com.lingji.mcp.ipd.tool;

import com.lingji.mcp.common.exception.McpBusinessException;
import com.lingji.mcp.common.response.UnifiedMcpResponse;
import com.lingji.mcp.ipd.tool.payload.plan.PlanCreatePayload;
import com.lingji.mcp.ipd.tool.payload.plan.PlanDeletePayload;
import com.lingji.mcp.ipd.tool.payload.plan.PlanQueryPayload;
import com.lingji.mcp.ipd.tool.payload.plan.PlanUpdatePayload;
import jakarta.validation.Valid;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * IPD 项目计划管理工具集（4 个 MCP 工具）。当前为接口占位实现，业务逻辑由后续任务接入。
 *
 * @deprecated 请使用 {@link IpdTool#ipd_query} / {@link IpdTool#ipd_create} / {@link IpdTool#ipd_update} / {@link IpdTool#ipd_delete}
 */
@Deprecated
@Component
public class IpdPlanTool {

    @Tool(description = "分页查询项目计划列表")
    public UnifiedMcpResponse<Map<String, Object>> listPlans(
            @ToolParam(required = true, description = "计划查询参数")
            @Valid PlanQueryPayload payload) {
        throw new McpBusinessException(501, "listPlans 功能开发中");
    }

    @Tool(description = "创建新计划")
    public UnifiedMcpResponse<Map<String, Object>> createPlan(
            @ToolParam(required = true, description = "计划创建参数")
            @Valid PlanCreatePayload payload) {
        throw new McpBusinessException(501, "createPlan 功能开发中");
    }

    @Tool(description = "更新计划信息")
    public UnifiedMcpResponse<Map<String, Object>> updatePlan(
            @ToolParam(required = true, description = "计划更新参数")
            @Valid PlanUpdatePayload payload) {
        throw new McpBusinessException(501, "updatePlan 功能开发中");
    }

    @Tool(description = "批量删除计划（不可逆操作）")
    public UnifiedMcpResponse<Map<String, Object>> deletePlans(
            @ToolParam(required = true, description = "计划批量删除参数")
            @Valid PlanDeletePayload payload) {
        throw new McpBusinessException(501, "deletePlans 功能开发中");
    }
}
