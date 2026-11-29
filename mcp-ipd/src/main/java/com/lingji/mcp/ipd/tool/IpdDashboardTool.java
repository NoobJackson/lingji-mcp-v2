package com.lingji.mcp.ipd.tool;

import com.lingji.mcp.common.exception.McpBusinessException;
import com.lingji.mcp.common.response.UnifiedMcpResponse;
import com.lingji.mcp.ipd.tool.payload.dashboard.WorkHourCreatePayload;
import com.lingji.mcp.ipd.tool.payload.project.ProjectIdPayload;
import jakarta.validation.Valid;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * IPD 仪表盘与工时工具集（2 个 MCP 工具）。当前为接口占位实现，业务逻辑由后续任务接入。
 *
 * @deprecated 请使用 {@link IpdTool#ipd_query} / {@link IpdTool#ipd_update}（内联工时）
 */
@Deprecated
@Component
public class IpdDashboardTool {

    @Tool(description = "获取 IPD 项目仪表盘面板数据")
    public UnifiedMcpResponse<Map<String, Object>> getDashboard(
            @ToolParam(required = true, description = "项目 ID 参数")
            @Valid ProjectIdPayload payload) {
        throw new McpBusinessException(501, "getDashboard 功能开发中");
    }

    @Tool(description = "记录项目工时")
    public UnifiedMcpResponse<Map<String, Object>> createWorkHour(
            @ToolParam(required = true, description = "工时记录参数")
            @Valid WorkHourCreatePayload payload) {
        throw new McpBusinessException(501, "createWorkHour 功能开发中");
    }
}
