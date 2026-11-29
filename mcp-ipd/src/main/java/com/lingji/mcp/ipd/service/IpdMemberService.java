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
import com.lingji.mcp.ipd.tool.payload.v2.ManageMembersPayload;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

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

    // ── ipd_manageMembers: 统一成员管理 ──

    public UnifiedMcpResponse<Map<String, Object>> manageMembers(ManageMembersPayload payload) {
        PayloadValidator.validate(payload);
        McpRequestContext ctx = currentContext();

        // TODO: projectId → serviceCode 映射（调用 queryAppStageProjectMappings）
        String serviceCode = payload.projectId();

        Map<String, Object> results = new LinkedHashMap<>();
        List<Map<String, Object>> addResults = new ArrayList<>();
        List<Map<String, Object>> updateResults = new ArrayList<>();
        List<Map<String, Object>> removeResults = new ArrayList<>();
        boolean partialFailure = false;

        // 1. add
        if (payload.add() != null && !payload.add().isEmpty()) {
            for (var entry : payload.add()) {
                try {
                    Map<String, Object> body = Map.of(
                            "serviceCode", serviceCode,
                            "userId", entry.userId(),
                            "roleCode", roleToCode(entry.role()));
                    client.customPost("/addMember", body, ctx);
                    addResults.add(Map.of("userId", entry.userId(), "success", true));
                } catch (Exception e) {
                    addResults.add(Map.of("userId", entry.userId(), "success", false, "error", e.getMessage()));
                    partialFailure = true;
                }
            }
        }

        // 2. updateRole
        if (payload.updateRole() != null && !payload.updateRole().isEmpty()) {
            for (var entry : payload.updateRole()) {
                try {
                    Map<String, Object> body = Map.of(
                            "serviceCode", serviceCode,
                            "userId", entry.userId(),
                            "roleCode", roleToCode(entry.role()));
                    client.customPost("/updateMember", body, ctx);
                    updateResults.add(Map.of("userId", entry.userId(), "success", true));
                } catch (Exception e) {
                    updateResults.add(Map.of("userId", entry.userId(), "success", false, "error", e.getMessage()));
                    partialFailure = true;
                }
            }
        }

        // 3. remove
        if (payload.remove() != null && !payload.remove().isEmpty()) {
            for (String userId : payload.remove()) {
                try {
                    Map<String, Object> body = Map.of(
                            "serviceCode", serviceCode,
                            "userIds", List.of(userId));
                    client.customPost("/deleteMember", body, ctx);
                    removeResults.add(Map.of("userId", userId, "success", true));
                } catch (Exception e) {
                    removeResults.add(Map.of("userId", userId, "success", false, "error", e.getMessage()));
                    partialFailure = true;
                }
            }
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("results", Map.of("add", addResults, "updateRole", updateResults, "remove", removeResults));
        if (partialFailure) {
            response.put("partialFailure", true);
            long successCount = addResults.stream().filter(r -> (boolean) r.get("success")).count()
                    + updateResults.stream().filter(r -> (boolean) r.get("success")).count()
                    + removeResults.stream().filter(r -> (boolean) r.get("success")).count();
            response.put("summary", successCount + " 项成功, 部分失败");
        }
        return UnifiedMcpResponse.success(response);
    }

    private int roleToCode(String role) {
        if (role == null) return 0; // 默认 member
        return switch (role.toLowerCase()) {
            case "owner" -> 1;
            case "member" -> 0;
            case "guest" -> 2;
            default -> 0;
        };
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
