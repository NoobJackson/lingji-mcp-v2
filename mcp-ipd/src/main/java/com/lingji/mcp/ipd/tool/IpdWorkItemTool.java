package com.lingji.mcp.ipd.tool;

import com.lingji.mcp.common.exception.McpBusinessException;
import com.lingji.mcp.common.response.UnifiedMcpResponse;
import com.lingji.mcp.ipd.tool.payload.workitem.WorkItemCreatePayload;
import com.lingji.mcp.ipd.tool.payload.workitem.WorkItemDeletePayload;
import com.lingji.mcp.ipd.tool.payload.workitem.WorkItemIdPayload;
import com.lingji.mcp.ipd.tool.payload.workitem.WorkItemQueryPayload;
import com.lingji.mcp.ipd.tool.payload.workitem.WorkItemUpdatePayload;
import jakarta.validation.Valid;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * IPD 工作项管理工具集（5 个 MCP 工具）。当前为接口占位实现，业务逻辑由后续任务接入。
 *
 * @deprecated 请使用 {@link IpdTool#ipd_query} / {@link IpdTool#ipd_create} / {@link IpdTool#ipd_update} / {@link IpdTool#ipd_delete}
 */
@Deprecated
@Component
public class IpdWorkItemTool {

    @Tool(description = "创建工作项，支持单条、批量或迭代批量创建，内部自动路由")
    public UnifiedMcpResponse<Map<String, Object>> createWorkItems(
            @ToolParam(required = true, description = "工作项创建参数列表，单个元素为单条创建，多个元素为批量创建")
            List<@Valid WorkItemCreatePayload> items) {
        throw new McpBusinessException(501, "createWorkItems 功能开发中");
    }

    @Tool(description = "分页查询工作项，支持按状态、类型、指派人筛选，支持列表或树形视图")
    public UnifiedMcpResponse<Map<String, Object>> listWorkItems(
            @ToolParam(required = true, description = "工作项查询参数")
            @Valid WorkItemQueryPayload payload) {
        throw new McpBusinessException(501, "listWorkItems 功能开发中");
    }

    @Tool(description = "获取单个工作项的完整详情")
    public UnifiedMcpResponse<Map<String, Object>> getWorkItem(
            @ToolParam(required = true, description = "工作项 ID 参数")
            @Valid WorkItemIdPayload payload) {
        throw new McpBusinessException(501, "getWorkItem 功能开发中");
    }

    @Tool(description = "更新工作项，支持批量更新状态、指派人等字段")
    public UnifiedMcpResponse<Map<String, Object>> updateWorkItems(
            @ToolParam(required = true, description = "工作项更新参数列表，单个元素为单条更新，多个元素为批量更新")
            List<@Valid WorkItemUpdatePayload> items) {
        throw new McpBusinessException(501, "updateWorkItems 功能开发中");
    }

    @Tool(description = "删除工作项（不可逆操作），支持批量")
    public UnifiedMcpResponse<Map<String, Object>> deleteWorkItems(
            @ToolParam(required = true, description = "工作项批量删除参数")
            @Valid WorkItemDeletePayload payload) {
        throw new McpBusinessException(501, "deleteWorkItems 功能开发中");
    }
}
