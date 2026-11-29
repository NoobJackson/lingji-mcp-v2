package com.lingji.mcp.ipd.tool;

import com.lingji.mcp.common.response.UnifiedMcpResponse;
import com.lingji.mcp.ipd.service.IpdMemberService;
import com.lingji.mcp.ipd.tool.payload.member.MemberAddPayload;
import com.lingji.mcp.ipd.tool.payload.member.MemberRemovePayload;
import com.lingji.mcp.ipd.tool.payload.member.MemberUpdatePayload;
import com.lingji.mcp.ipd.tool.payload.project.ProjectIdPayload;
import jakarta.validation.Valid;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * IPD 项目成员管理工具集（5 个 MCP 工具），委托 {@link IpdMemberService} 完成下游调用。
 *
 * @deprecated 请使用 {@link IpdTool#ipd_manageMembers}
 */
@Deprecated
@Component
public class IpdMemberTool {

    private final IpdMemberService service;

    public IpdMemberTool(IpdMemberService service) {
        this.service = service;
    }

    @Tool(description = "查询项目成员列表")
    public UnifiedMcpResponse<Map<String, Object>> listProjectMembers(
            @ToolParam(required = true, description = "项目 ID 参数")
            @Valid ProjectIdPayload payload) {
        return service.listProjectMembers(payload);
    }

    @Tool(description = "向项目添加新成员")
    public UnifiedMcpResponse<Map<String, Object>> addProjectMembers(
            @ToolParam(required = true, description = "成员添加参数")
            @Valid MemberAddPayload payload) {
        return service.addProjectMembers(payload);
    }

    @Tool(description = "从项目移除成员")
    public UnifiedMcpResponse<Map<String, Object>> removeProjectMembers(
            @ToolParam(required = true, description = "成员移除参数")
            @Valid MemberRemovePayload payload) {
        return service.removeProjectMembers(payload);
    }

    @Tool(description = "更新项目成员角色")
    public UnifiedMcpResponse<Map<String, Object>> updateProjectMembers(
            @ToolParam(required = true, description = "成员角色更新参数")
            @Valid MemberUpdatePayload payload) {
        return service.updateProjectMembers(payload);
    }

    @Tool(description = "获取组织架构树，用于选择成员时的组织结构浏览")
    public UnifiedMcpResponse<Map<String, Object>> getOrgStructure() {
        return service.getOrgStructure();
    }
}
