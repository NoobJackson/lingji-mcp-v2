package com.lingji.mcp.ipd.service;

import com.lingji.mcp.common.auth.McpAuthContextFilter;
import com.lingji.mcp.common.context.McpRequestContext;
import com.lingji.mcp.common.exception.McpBusinessException;
import com.lingji.mcp.common.response.UnifiedMcpResponse;
import com.lingji.mcp.ipd.client.IpdAccessClient;
import com.lingji.mcp.ipd.tool.payload.v2.ManageMembersPayload;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * IPD 项目成员服务：统一入口 {@link #manageMembers}，通过 {@link IpdAccessClient}
 * 调用下游 Access Service（路径与老工程 AdapterApiClient 保持一致）。
 */
@Service
public class IpdMemberService {

    private final IpdAccessClient client;

    public IpdMemberService(IpdAccessClient client) {
        this.client = client;
    }

    // ── ipd_manageMembers: 统一成员管理 ──

    public UnifiedMcpResponse<Map<String, Object>> manageMembers(ManageMembersPayload payload) {
        PayloadValidator.validate(payload);
        McpRequestContext ctx = currentContext();

        String serviceCode = resolveServiceCode(payload.projectId(), ctx);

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

    /**
     * projectId（AppStage 项目 ID）→ serviceCode：查 codearts 项目映射表。
     * 映射不存在时抛出可操作的中文错误，指引用户先用 ipd_query 确认项目 ID。
     */
    private String resolveServiceCode(String projectId, McpRequestContext ctx) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("pageNum", 1);
        body.put("pageSize", 100);
        body.put("offset", 0);
        body.put("limit", 100);
        Map<String, Object> raw = client.codeartsPost("/project/info/list/query-with-plans", body, ctx);

        for (Object entry : extractProjects(raw)) {
            if (entry instanceof Map<?, ?> project
                    && String.valueOf(project.get("projectId")).equals(projectId)) {
                Object serviceCode = project.get("serviceCode");
                if (serviceCode != null && !String.valueOf(serviceCode).isBlank()) {
                    return String.valueOf(serviceCode);
                }
            }
        }
        throw new McpBusinessException(400,
                "PROJECT_NOT_MAPPED: 项目 " + projectId + " 未找到 serviceCode 映射，"
                        + "请先通过 ipd_query scope=project 确认项目 ID（AppStage 项目 ID）后重试");
    }

    @SuppressWarnings("unchecked")
    private List<Object> extractProjects(Map<String, Object> raw) {
        if (raw == null) {
            return List.of();
        }
        Object data = raw.get("data");
        if (!(data instanceof Map<?, ?> dataMap)) {
            return List.of();
        }
        Object inner = dataMap.get("data");
        Map<?, ?> source = inner instanceof Map<?, ?> innerMap ? innerMap : dataMap;
        Object projects = source.get("projects");
        return projects instanceof List<?> list ? (List<Object>) list : List.of();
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
}
