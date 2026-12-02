package com.lingji.mcp.ipd.service;

import com.lingji.mcp.common.auth.McpAuthContextFilter;
import com.lingji.mcp.common.context.McpRequestContext;
import com.lingji.mcp.common.exception.McpBusinessException;
import com.lingji.mcp.common.response.UnifiedMcpResponse;
import com.lingji.mcp.ipd.client.IpdAccessClient;
import com.lingji.mcp.ipd.tool.payload.v2.QueryPayload;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * ipd_query 服务：根据 scope 路由到不同下游网关。
 */
@Service
public class IpdQueryService {

    private final IpdAccessClient client;

    public IpdQueryService(IpdAccessClient client) {
        this.client = client;
    }

    public UnifiedMcpResponse<Map<String, Object>> query(QueryPayload payload) {
        PayloadValidator.validate(payload);
        McpRequestContext ctx = currentContext();

        Map<String, Object> result = switch (payload.scope()) {
            case "project" -> queryProject(payload, ctx);
            case "workitem" -> queryWorkItem(payload, ctx);
            case "plan" -> queryPlan(payload, ctx);
            case "member" -> queryMember(payload, ctx);
            case "workbench" -> queryWorkbench(payload, ctx);
            default -> throw new McpBusinessException(400, "INVALID_SCOPE: " + payload.scope());
        };

        return UnifiedMcpResponse.success(result);
    }

    // ── scope=project ──
    private Map<String, Object> queryProject(QueryPayload p, McpRequestContext ctx) {
        if (p.projectId() == null || p.projectId().isBlank()) {
            // 项目列表：走 codearts query-with-plans（codebuild getProjectList 需要额外 IAM 凭证，本地链路不通）
            int ps = p.pageSize() != null ? p.pageSize() : 20;
            int pn = p.pageNum() != null ? p.pageNum() : 1;
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("pageNum", pn);
            body.put("pageSize", ps);
            body.put("offset", (pn - 1) * ps);
            body.put("limit", ps);
            if (p.keyword() != null && !p.keyword().isBlank()) {
                body.put("search", p.keyword());
            }
            return client.codeartsPost("/project/info/list/query-with-plans", body, ctx);
        } else {
            // 项目详情
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("project_id", p.projectId());
            body.put("projectId", p.projectId());
            return client.codeartsPost("/project/info/detail/get", body, ctx);
        }
    }

    // ── scope=workitem ──
    private Map<String, Object> queryWorkItem(QueryPayload p, McpRequestContext ctx) {
        if (p.workItemId() != null && !p.workItemId().isBlank()) {
            // 单条详情：旧工程 workItem 详情走 /project/issue/details，需要 issueType
            String issueType = (p.filters() != null && p.filters().containsKey("workItemType"))
                    ? p.filters().get("workItemType") : "";
            String detailPath = "/project/issue/details"
                    + "?projectId=" + urlEncode(p.projectId())
                    + "&issueId=" + urlEncode(p.workItemId())
                    + "&issueType=" + urlEncode(issueType);
            return client.codeartsGet(detailPath, ctx);
        } else {
            // 分页列表：旧工程使用 POST，body 里带 page 对象
            String issueType = (p.filters() != null && p.filters().containsKey("workItemType"))
                    ? p.filters().get("workItemType") : "";
            String path = "/project/issue/list?projectId=" + urlEncode(p.projectId())
                    + "&issueType=" + urlEncode(issueType);
            if (p.view() != null && !p.view().isBlank()) {
                path += "&view=" + urlEncode(p.view());
            }
            Map<String, Object> page = new LinkedHashMap<>();
            page.put("pageNo", p.pageNum());
            page.put("pageSize", p.pageSize());
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("page", page);
            return client.codeartsPost(path, body, ctx);
        }
    }

    // ── scope=plan ──
    private Map<String, Object> queryPlan(QueryPayload p, McpRequestContext ctx) {
        if (p.planId() != null && !p.planId().isBlank()) {
            String path = "/project/plans/details?projectId=" + urlEncode(p.projectId())
                    + "&planId=" + urlEncode(p.planId());
            return client.codeartsGet(path, ctx);
        } else {
            String path = "/project/plans/list?projectId=" + urlEncode(p.projectId());
            return client.codeartsGet(path, ctx);
        }
    }

    // ── scope=member ──
    private Map<String, Object> queryMember(QueryPayload p, McpRequestContext ctx) {
        String path = "/projectAPI/queryProjectUsers?projectId=" + urlEncode(p.projectId());
        return client.codeartsGet(path, ctx);
    }

    // ── scope=workbench ──
    private Map<String, Object> queryWorkbench(QueryPayload p, McpRequestContext ctx) {
        String issueType = (p.filters() != null && p.filters().containsKey("workItemType"))
                ? p.filters().get("workItemType") : "";
        String path = "/project/issue/myWorkbench/issues?issueType=" + urlEncode(issueType);
        return client.codeartsPost(path, Map.of(), ctx);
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