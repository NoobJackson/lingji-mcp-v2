package com.lingji.mcp.ipd.service;

import com.lingji.mcp.common.auth.McpAuthContextFilter;
import com.lingji.mcp.common.context.McpRequestContext;
import com.lingji.mcp.common.exception.McpBusinessException;
import com.lingji.mcp.common.response.UnifiedMcpResponse;
import com.lingji.mcp.ipd.client.IpdAccessClient;
import com.lingji.mcp.ipd.tool.payload.v2.CreatePayload;
import com.lingji.mcp.ipd.tool.payload.v2.DeletePayload;
import com.lingji.mcp.ipd.tool.payload.v2.UpdatePayload;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ipd_create / ipd_update / ipd_delete 统一写服务。
 */
@Service
public class IpdWriteService {

    // 简易内存存储，仅单实例场景；生产应改为 Redis
    private final Map<String, ConfirmToken> confirmStore = new ConcurrentHashMap<>();

    private final IpdAccessClient client;

    public IpdWriteService(IpdAccessClient client) {
        this.client = client;
    }

    // ═══ ipd_create ═══

    @SuppressWarnings("unchecked")
    public UnifiedMcpResponse<Map<String, Object>> create(CreatePayload payload) {
        PayloadValidator.validate(payload);
        McpRequestContext ctx = currentContext();

        Map<String, Object> result = switch (payload.scope()) {
            case "project" -> {
                Map<String, Object> body = IpdAccessClient.toCamelCaseMap(payload.project());
                yield client.customPost("/addProject", body, ctx);
            }
            case "workitem" -> {
                if (payload.workitems() == null || payload.workitems().isEmpty()) {
                    throw new McpBusinessException(400, "workitems 不能为空");
                }
                if (payload.workitems().size() == 1) {
                    Map<String, Object> body = IpdAccessClient.toCamelCaseMap(payload.workitems().get(0));
                    String path = "/project/issue/create?projectId=" + payload.workitems().get(0).projectId();
                    yield client.codeartsPost(path, body, ctx);
                } else {
                    List<Map<String, Object>> items = payload.workitems().stream()
                            .map(IpdAccessClient::toCamelCaseMap).toList();
                    Map<String, Object> body = Map.of("issues", items);
                    yield client.codeartsPost("/project/issue/batchCreate", body, ctx);
                }
            }
            case "plan" -> {
                Map<String, Object> body = IpdAccessClient.toCamelCaseMap(payload.plan());
                yield client.codeartsPost("/project/plans/create", body, ctx);
            }
            default -> throw new McpBusinessException(400, "INVALID_SCOPE: " + payload.scope());
        };

        // 包装返回，附加资源摘要
        Map<String, Object> wrapped = new LinkedHashMap<>();
        wrapped.put("created", true);
        wrapped.put("resource", extractSummary(payload.scope(), result));
        return UnifiedMcpResponse.success(wrapped);
    }

    // ═══ ipd_update ═══

    @SuppressWarnings("unchecked")
    public UnifiedMcpResponse<Map<String, Object>> update(UpdatePayload payload) {
        PayloadValidator.validate(payload);
        McpRequestContext ctx = currentContext();

        Map<String, Object> result;
        if (payload.ids() != null && !payload.ids().isEmpty()) {
            // 批量更新
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("ids", payload.ids());
            if (payload.data() != null) {
                body.putAll(payload.data());
            }
            result = client.codeartsPost("/project/issue/batchUpdate", body, ctx);
        } else {
            // 单条更新
            Map<String, Object> body = (payload.data() != null)
                    ? new LinkedHashMap<>(payload.data())
                    : new LinkedHashMap<>();
            result = switch (payload.scope()) {
                case "project" -> client.customPost("/updateProject", body, ctx);
                case "workitem" -> client.codeartsPost("/project/issue/update", body, ctx);
                case "plan" -> client.codeartsPost("/project/plans/update", body, ctx);
                default -> throw new McpBusinessException(400, "INVALID_SCOPE: " + payload.scope());
            };
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("updated", true);

        // 内联工时
        if (payload.workHours() != null && payload.scope().equals("workitem")) {
            try {
                Map<String, Object> whBody = new LinkedHashMap<>();
                whBody.put("projectId", payload.data() != null ? payload.data().get("projectId") : null);
                whBody.put("workitemId", payload.id());
                whBody.put("workHours", payload.workHours());
                whBody.put("description", payload.workDesc() != null ? payload.workDesc() : "");
                if (payload.workDate() != null) whBody.put("date", payload.workDate());
                Map<String, Object> whResult = client.codeartsPost("/project/workhour/create", whBody, ctx);
                response.put("workHour", Map.of("logged", true, "id", whResult.getOrDefault("id", "")));
            } catch (Exception e) {
                response.put("workHour", Map.of("logged", false, "error", e.getMessage()));
                response.put("partialFailure", true);
                response.put("hint", "更新成功，工时记录失败。重试: ipd_update(scope=workitem, id=\"" 
                        + payload.id() + "\", workHours=" + payload.workHours() + ")");
            }
        } else {
            response.put("workHour", Map.of("logged", false, "skipped", true));
        }

        return UnifiedMcpResponse.success(response);
    }

    // ═══ ipd_delete ═══

    public UnifiedMcpResponse<Map<String, Object>> delete(DeletePayload payload) {
        PayloadValidator.validate(payload);
        McpRequestContext ctx = currentContext();

        // 二次确认逻辑
        if (payload.confirmToken() != null && !payload.confirmToken().isBlank()) {
            ConfirmToken stored = confirmStore.get(payload.confirmToken());
            if (stored == null) {
                throw new McpBusinessException(400, "CONFIRM_EXPIRED: confirmToken 已过期或无效");
            }
            if (System.currentTimeMillis() - stored.createdAt > 300_000) {
                confirmStore.remove(payload.confirmToken());
                throw new McpBusinessException(400, "CONFIRM_EXPIRED: confirmToken 已过期");
            }
            boolean permanent = payload.permanent() != null && payload.permanent();
            if (!stored.scope().equals(payload.scope())
                    || !stored.ids().equals(new HashSet<>(payload.ids()))
                    || stored.permanent() != permanent) {
                throw new McpBusinessException(400,
                        "CONFIRM_MISMATCH: confirmToken 与本次 scope/ids/permanent 不一致，"
                                + "请勿复用其他删除操作的确认码，请重新发起删除获取新的 confirmToken");
            }
            // 执行删除
            return UnifiedMcpResponse.success(executeDelete(payload, ctx));
        }

        // 首次调用 → 返回预览
        String token = UUID.randomUUID().toString().substring(0, 8);
        confirmStore.put(token, new ConfirmToken(
                payload.scope(), new HashSet<>(payload.ids()),
                payload.permanent() != null && payload.permanent(),
                System.currentTimeMillis()));

        Map<String, Object> preview = new LinkedHashMap<>();
        preview.put("confirmRequired", true);
        preview.put("confirmToken", token);
        preview.put("expiresIn", 300);
        preview.put("preview", Map.of(
                "scope", payload.scope(),
                "ids", payload.ids(),
                "permanent", payload.permanent() != null && payload.permanent(),
                "summary", "将" + (payload.permanent() != null && payload.permanent() ? "永久" : "软")
                        + "删除" + payload.ids().size() + "个" + payload.scope()));
        return UnifiedMcpResponse.success(preview);
    }

    private Map<String, Object> executeDelete(DeletePayload p, McpRequestContext ctx) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ids", p.ids());
        if (p.projectId() != null) body.put("projectId", p.projectId());

        return switch (p.scope()) {
            case "project" -> client.customPost("/deleteProject", body, ctx);
            case "workitem" -> {
                body.put("isPermanentDelete", p.permanent() != null && p.permanent());
                yield client.codeartsPost("/project/issue/batchDelete", body, ctx);
            }
            case "plan" -> client.codeartsPost("/project/plans/batchDelete", body, ctx);
            default -> throw new McpBusinessException(400, "INVALID_SCOPE: " + p.scope());
        };
    }

    // ── helpers ──

    private Map<String, Object> extractSummary(String scope, Map<String, Object> raw) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("id", raw.getOrDefault("id", raw.getOrDefault("projectId", "")));
        summary.put("title", raw.getOrDefault("title", raw.getOrDefault("name", raw.getOrDefault("projectName", ""))));
        summary.put("status", raw.getOrDefault("status", ""));
        summary.put("assigneeId", raw.getOrDefault("assigneeId", raw.getOrDefault("assignId", "")));
        return summary;
    }

    private static McpRequestContext currentContext() {
        McpRequestContext ctx = McpAuthContextFilter.getCurrentContext();
        if (ctx == null) throw new McpBusinessException(401, "未获取到请求上下文");
        return ctx;
    }

    private record ConfirmToken(String scope, Set<String> ids, boolean permanent, long createdAt) {}
}