package com.lingji.mcp.ipd.service;

import com.lingji.mcp.common.auth.McpAuthContextFilter;
import com.lingji.mcp.common.context.McpRequestContext;
import com.lingji.mcp.common.exception.McpBusinessException;
import com.lingji.mcp.common.response.UnifiedMcpResponse;
import com.lingji.mcp.ipd.client.IpdAccessClient;
import com.lingji.mcp.ipd.tool.payload.v2.DescribePayload;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * ipd_describe 服务：按 aspect 路由到不同下游网关。
 */
@Service
public class IpdDescribeService {

    private final IpdAccessClient client;

    public IpdDescribeService(IpdAccessClient client) {
        this.client = client;
    }

    public UnifiedMcpResponse<Map<String, Object>> describe(DescribePayload payload) {
        PayloadValidator.validate(payload);
        McpRequestContext ctx = currentContext();

        Map<String, Object> result = switch (payload.aspect()) {
            case "status" -> describeStatus(payload, ctx);
            case "workItemType" -> describeWorkItemType(payload, ctx);
            case "priority" -> describePriority(payload, ctx);
            case "assignableUsers" -> describeAssignableUsers(payload, ctx);
            case "iterations" -> describeIterations(payload, ctx);
            case "org" -> describeOrg(payload, ctx);
            case "mappings" -> describeMappings(ctx);
            case "all" -> describeAll(payload, ctx);
            default -> throw new McpBusinessException(400, "INVALID_ASPECT: " + payload.aspect());
        };

        return UnifiedMcpResponse.success(result);
    }

    // ── aspect=status ──
    private Map<String, Object> describeStatus(DescribePayload p, McpRequestContext ctx) {
        String categories = (p.categories() == null || p.categories().isBlank())
                ? "Bug" : p.categories();
        String path = "/project/field/status?projectId=" + urlEncode(p.projectId())
                + "&categories=" + urlEncode(categories);
        return client.codeartsGet(path, ctx);
    }

    // ── aspect=workItemType ──
    private Map<String, Object> describeWorkItemType(DescribePayload p, McpRequestContext ctx) {
        // 下游无独立接口，从 list 元数据提取或返回默认枚举
        try {
            String path = "/project/issue/list?projectId=" + urlEncode(p.projectId()) + "&issueType=";
            Map<String, Object> listResult = client.codeartsGet(path, ctx);
            // 尝试从响应中提取 workItemTypes
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("workItemTypes", listResult.getOrDefault("issueTypes", 
                    java.util.List.of("Bug", "Task", "Story", "Epic")));
            return result;
        } catch (Exception e) {
            return Map.of("workItemTypes", java.util.List.of("Bug", "Task", "Story", "Epic"));
        }
    }

    // ── aspect=priority ──
    private Map<String, Object> describePriority(DescribePayload p, McpRequestContext ctx) {
        // 下游无独立接口，返回默认枚举
        return Map.of("priorities", java.util.List.of(
                Map.of("value", "P0", "label", "P0-紧急"),
                Map.of("value", "P1", "label", "P1-高"),
                Map.of("value", "P2", "label", "P2-中"),
                Map.of("value", "P3", "label", "P3-低")));
    }

    // ── aspect=assignableUsers ──
    private Map<String, Object> describeAssignableUsers(DescribePayload p, McpRequestContext ctx) {
        String path = "/projectAPI/queryProjectUsers?projectId=" + urlEncode(p.projectId());
        return Map.of("assignableUsers", client.codeartsGet(path, ctx));
    }

    // ── aspect=iterations ──
    private Map<String, Object> describeIterations(DescribePayload p, McpRequestContext ctx) {
        String path = "/project/plans/list?projectId=" + urlEncode(p.projectId())
                + "&keyWord=&updatedTimeInterval=";
        return Map.of("iterations", client.codeartsGet(path, ctx));
    }

    // ── aspect=org ──
    private Map<String, Object> describeOrg(DescribePayload p, McpRequestContext ctx) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("page", 1);
        body.put("pageSize", 100);
        if (p.keyword() != null && !p.keyword().isBlank()) {
            body.put("keyword", p.keyword());
        }
        return Map.of("org", client.customPost("/getGroup", body, ctx));
    }

    // ── aspect=mappings ──
    private Map<String, Object> describeMappings(McpRequestContext ctx) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("pageNum", 1);
        body.put("pageSize", 100);
        body.put("offset", 0);
        body.put("limit", 100);
        return client.codeartsPost("/project/info/list/query-with-plans", body, ctx);
    }

    // ── aspect=all ──
    private Map<String, Object> describeAll(DescribePayload p, McpRequestContext ctx) {
        Map<String, Object> result = new LinkedHashMap<>();
        
        // 并行调用各接口，逐个降级
        CompletableFuture<Map<String, Object>> statusFuture = CompletableFuture.supplyAsync(() -> {
            try { return describeStatus(p, ctx); } catch (Exception e) { return null; }
        });
        CompletableFuture<Map<String, Object>> typeFuture = CompletableFuture.supplyAsync(() -> {
            try { return describeWorkItemType(p, ctx); } catch (Exception e) { return null; }
        });
        CompletableFuture<Map<String, Object>> priorityFuture = CompletableFuture.supplyAsync(() -> {
            try { return describePriority(p, ctx); } catch (Exception e) { return null; }
        });
        CompletableFuture<Map<String, Object>> usersFuture = CompletableFuture.supplyAsync(() -> {
            try { return describeAssignableUsers(p, ctx); } catch (Exception e) { return null; }
        });
        CompletableFuture<Map<String, Object>> iterationsFuture = CompletableFuture.supplyAsync(() -> {
            try { return describeIterations(p, ctx); } catch (Exception e) { return null; }
        });

        CompletableFuture.allOf(statusFuture, typeFuture, priorityFuture, usersFuture, iterationsFuture).join();

        safelyPut(result, "statuses", statusFuture);
        safelyPut(result, "workItemTypes", typeFuture);
        safelyPut(result, "priorities", priorityFuture);
        safelyPut(result, "assignableUsers", usersFuture);
        safelyPut(result, "iterations", iterationsFuture);

        return result;
    }

    @SuppressWarnings("unchecked")
    private void safelyPut(Map<String, Object> target, String key, CompletableFuture<Map<String, Object>> future) {
        try {
            Map<String, Object> value = future.get();
            if (value != null) target.putAll(value);
            else target.put(key, null);
        } catch (Exception e) {
            target.put(key, null);
        }
    }

    private static McpRequestContext currentContext() {
        McpRequestContext ctx = McpAuthContextFilter.getCurrentContext();
        if (ctx == null) throw new McpBusinessException(401, "未获取到请求上下文");
        return ctx;
    }

    private static String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}