package com.lingji.mcp.ipd.service;

import com.lingji.mcp.common.auth.McpAuthContextFilter;
import com.lingji.mcp.common.context.McpRequestContext;
import com.lingji.mcp.common.exception.McpBusinessException;
import com.lingji.mcp.common.response.UnifiedMcpResponse;
import com.lingji.mcp.ipd.client.IpdAccessClient;
import com.lingji.mcp.ipd.tool.payload.member.MemberAddPayload;
import com.lingji.mcp.ipd.tool.payload.member.MemberRemovePayload;
import com.lingji.mcp.ipd.tool.payload.member.MemberUpdatePayload;
import com.lingji.mcp.ipd.tool.payload.project.ProjectIdPayload;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * IPD 项目成员服务：对应 IpdMemberTool 的 5 个工具，通过 {@link IpdAccessClient}
 * 调用下游 Access Service（路径与老工程 AdapterApiClient 保持一致）。
 */
@Service
public class IpdMemberService {

    private final IpdAccessClient client;

    public IpdMemberService(IpdAccessClient client) {
        this.client = client;
    }

    /**
     * 查询项目成员列表：GET /projectAPI/queryProjectUsers?projectId=
     */
    public UnifiedMcpResponse<Map<String, Object>> listProjectMembers(ProjectIdPayload payload) {
        PayloadValidator.validate(payload);
        McpRequestContext ctx = currentContext();

        String path = "/projectAPI/queryProjectUsers?projectId=" + urlEncode(payload.projectId());
        return UnifiedMcpResponse.success(client.codeartsGet(path, ctx));
    }

    /**
     * 添加项目成员：POST /addMember → custom access service
     */
    public UnifiedMcpResponse<Map<String, Object>> addProjectMembers(MemberAddPayload payload) {
        PayloadValidator.validate(payload);
        McpRequestContext ctx = currentContext();

        Map<String, Object> body = IpdAccessClient.toCamelCaseMap(payload);
        return UnifiedMcpResponse.success(client.customPost("/addMember", body, ctx));
    }

    /**
     * 移除项目成员：POST /deleteMember → custom access service
     */
    public UnifiedMcpResponse<Map<String, Object>> removeProjectMembers(MemberRemovePayload payload) {
        PayloadValidator.validate(payload);
        McpRequestContext ctx = currentContext();

        Map<String, Object> body = IpdAccessClient.toCamelCaseMap(payload);
        return UnifiedMcpResponse.success(client.customPost("/deleteMember", body, ctx));
    }

    /**
     * 更新项目成员角色：POST /updateMember → custom access service
     */
    public UnifiedMcpResponse<Map<String, Object>> updateProjectMembers(MemberUpdatePayload payload) {
        PayloadValidator.validate(payload);
        McpRequestContext ctx = currentContext();

        Map<String, Object> body = IpdAccessClient.toCamelCaseMap(payload);
        return UnifiedMcpResponse.success(client.customPost("/updateMember", body, ctx));
    }

    /**
     * 查询组织架构：POST /getGroup → custom access service
     */
    public UnifiedMcpResponse<Map<String, Object>> getOrgStructure() {
        McpRequestContext ctx = currentContext();

        return UnifiedMcpResponse.success(client.customPost("/getGroup", new HashMap<>(), ctx));
    }

    private static McpRequestContext currentContext() {
        McpRequestContext ctx = McpAuthContextFilter.getCurrentContext();
        if (ctx == null) {
            throw new McpBusinessException(401, "未获取到请求上下文，缺少认证信息");
        }
        return ctx;
    }

    private static String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
