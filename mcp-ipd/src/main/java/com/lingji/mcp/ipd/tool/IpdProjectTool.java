package com.lingji.mcp.ipd.tool;

import com.lingji.mcp.common.exception.McpBusinessException;
import com.lingji.mcp.common.response.UnifiedMcpResponse;
import com.lingji.mcp.ipd.tool.payload.project.ProjectCreatePayload;
import com.lingji.mcp.ipd.tool.payload.project.ProjectIdPayload;
import com.lingji.mcp.ipd.tool.payload.project.ProjectQueryPayload;
import com.lingji.mcp.ipd.tool.payload.project.ProjectUpdatePayload;
import jakarta.validation.Valid;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * IPD 项目管理工具集（6 个 MCP 工具）。当前为接口占位实现，业务逻辑由后续任务接入。
 */
@Component
public class IpdProjectTool {

    @Tool(description = "分页查询项目列表，支持关键词搜索和条件筛选")
    public UnifiedMcpResponse<Map<String, Object>> listProjects(
            @ToolParam(required = true, description = "项目查询参数")
            @Valid ProjectQueryPayload payload) {
        throw new McpBusinessException(501, "listProjects 功能开发中");
    }

    @Tool(description = "获取单个项目的详细信息")
    public UnifiedMcpResponse<Map<String, Object>> getProject(
            @ToolParam(required = true, description = "项目 ID 参数")
            @Valid ProjectIdPayload payload) {
        throw new McpBusinessException(501, "getProject 功能开发中");
    }

    @Tool(description = "创建新项目")
    public UnifiedMcpResponse<Map<String, Object>> createProject(
            @ToolParam(required = true, description = "项目创建参数")
            @Valid ProjectCreatePayload payload) {
        throw new McpBusinessException(501, "createProject 功能开发中");
    }

    @Tool(description = "更新项目信息")
    public UnifiedMcpResponse<Map<String, Object>> updateProject(
            @ToolParam(required = true, description = "项目更新参数")
            @Valid ProjectUpdatePayload payload) {
        throw new McpBusinessException(501, "updateProject 功能开发中");
    }

    @Tool(description = "删除项目（不可逆操作）")
    public UnifiedMcpResponse<Map<String, Object>> deleteProject(
            @ToolParam(required = true, description = "项目 ID 参数")
            @Valid ProjectIdPayload payload) {
        throw new McpBusinessException(501, "deleteProject 功能开发中");
    }

    @Tool(description = "获取项目的可用状态列表，在创建或更新工作项前调用以获取合法状态值")
    public UnifiedMcpResponse<Map<String, Object>> listProjectStatus(
            @ToolParam(required = true, description = "项目 ID 参数")
            @Valid ProjectIdPayload payload) {
        throw new McpBusinessException(501, "listProjectStatus 功能开发中");
    }
}
