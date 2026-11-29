package com.lingji.mcp.ipd.tool;

import com.lingji.mcp.common.response.UnifiedMcpResponse;
import com.lingji.mcp.ipd.service.IpdProjectService;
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
 * IPD 项目管理工具集（6 个 MCP 工具），委托 {@link IpdProjectService} 完成下游调用。
 *
 * @deprecated 请使用 {@link IpdTool#ipd_query} / {@link IpdTool#ipd_create} / {@link IpdTool#ipd_update} / {@link IpdTool#ipd_delete}
 */
@Deprecated
@Component
public class IpdProjectTool {

    private final IpdProjectService service;

    public IpdProjectTool(IpdProjectService service) {
        this.service = service;
    }

    @Tool(description = "分页查询项目列表，支持关键词搜索和条件筛选")
    public UnifiedMcpResponse<Map<String, Object>> listProjects(
            @ToolParam(required = true, description = "项目查询参数")
            @Valid ProjectQueryPayload payload) {
        return service.listProjects(payload);
    }

    @Tool(description = "获取单个项目的详细信息")
    public UnifiedMcpResponse<Map<String, Object>> getProject(
            @ToolParam(required = true, description = "项目 ID 参数")
            @Valid ProjectIdPayload payload) {
        return service.getProject(payload);
    }

    @Tool(description = "创建新项目")
    public UnifiedMcpResponse<Map<String, Object>> createProject(
            @ToolParam(required = true, description = "项目创建参数")
            @Valid ProjectCreatePayload payload) {
        return service.createProject(payload);
    }

    @Tool(description = "更新项目信息")
    public UnifiedMcpResponse<Map<String, Object>> updateProject(
            @ToolParam(required = true, description = "项目更新参数")
            @Valid ProjectUpdatePayload payload) {
        return service.updateProject(payload);
    }

    @Tool(description = "删除项目（不可逆操作）")
    public UnifiedMcpResponse<Map<String, Object>> deleteProject(
            @ToolParam(required = true, description = "项目 ID 参数")
            @Valid ProjectIdPayload payload) {
        return service.deleteProject(payload);
    }

    @Tool(description = "获取项目的可用状态列表，在创建或更新工作项前调用以获取合法状态值")
    public UnifiedMcpResponse<Map<String, Object>> listProjectStatus(
            @ToolParam(required = true, description = "项目 ID 参数")
            @Valid ProjectIdPayload payload) {
        return service.listProjectStatus(payload);
    }
}
