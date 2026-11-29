package com.lingji.mcp.ipd.service;

import com.lingji.mcp.common.auth.McpAuthContextFilter;
import com.lingji.mcp.common.context.McpRequestContext;
import com.lingji.mcp.common.exception.McpBusinessException;
import com.lingji.mcp.common.response.UnifiedMcpResponse;
import com.lingji.mcp.ipd.client.IpdAccessClient;
import com.lingji.mcp.ipd.tool.payload.project.ProjectCreatePayload;
import com.lingji.mcp.ipd.tool.payload.project.ProjectIdPayload;
import com.lingji.mcp.ipd.tool.payload.project.ProjectQueryPayload;
import com.lingji.mcp.ipd.tool.payload.project.ProjectUpdatePayload;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * IPD 项目服务：对应 IpdProjectTool 的 6 个工具，通过 {@link IpdAccessClient}
 * 调用下游 Access Service（路径与老工程 AdapterApiClient 保持一致）。
 */
@Service
public class IpdProjectService {

    private final IpdAccessClient client;

    public IpdProjectService(IpdAccessClient client) {
        this.client = client;
    }

    /**
     * 分页查询项目列表：GET /v1/domain/project/getProjectList
     */
    public UnifiedMcpResponse<Map<String, Object>> listProjects(ProjectQueryPayload payload) {
        PayloadValidator.validate(payload);
        McpRequestContext ctx = currentContext();

        int pageSize = payload.pageSize() == null ? 20 : payload.pageSize();
        int pageNum = payload.pageNum() == null ? 1 : payload.pageNum();
        String search = payload.keyword() == null ? "" : payload.keyword();

        String path = "/v1/domain/project/getProjectList"
                + "?pageSize=" + pageSize
                + "&pageNo=" + pageNum;
        if (!search.isEmpty()) {
            path += "&search=" + urlEncode(search);
        }
        return UnifiedMcpResponse.success(client.codebuildGet(path, ctx));
    }

    /**
     * 项目详情：POST /project/info/detail/get → codearts access service
     */
    public UnifiedMcpResponse<Map<String, Object>> getProject(ProjectIdPayload payload) {
        PayloadValidator.validate(payload);
        McpRequestContext ctx = currentContext();

        Map<String, Object> body = idBody(payload);
        return UnifiedMcpResponse.success(client.codeartsPost("/project/info/detail/get", body, ctx));
    }

    /**
     * 创建项目：POST /addProject → custom access service
     */
    public UnifiedMcpResponse<Map<String, Object>> createProject(ProjectCreatePayload payload) {
        PayloadValidator.validate(payload);
        McpRequestContext ctx = currentContext();

        Map<String, Object> body = IpdAccessClient.toCamelCaseMap(payload);
        return UnifiedMcpResponse.success(client.customPost("/addProject", body, ctx));
    }

    /**
     * 更新项目：POST /updateProject → custom access service
     */
    public UnifiedMcpResponse<Map<String, Object>> updateProject(ProjectUpdatePayload payload) {
        PayloadValidator.validate(payload);
        McpRequestContext ctx = currentContext();

        Map<String, Object> body = IpdAccessClient.toCamelCaseMap(payload);
        return UnifiedMcpResponse.success(client.customPost("/updateProject", body, ctx));
    }

    /**
     * 删除项目：POST /deleteProject → custom access service
     */
    public UnifiedMcpResponse<Map<String, Object>> deleteProject(ProjectIdPayload payload) {
        PayloadValidator.validate(payload);
        McpRequestContext ctx = currentContext();

        Map<String, Object> body = idBody(payload);
        body.put("operatorId", ctx.userId());
        return UnifiedMcpResponse.success(client.customPost("/deleteProject", body, ctx));
    }

    /**
     * 项目可用状态列表：GET /project/field/status → codearts access service
     */
    public UnifiedMcpResponse<Map<String, Object>> listProjectStatus(ProjectIdPayload payload) {
        PayloadValidator.validate(payload);
        McpRequestContext ctx = currentContext();

        String path = "/project/field/status?projectId=" + urlEncode(payload.projectId())
                + "&categories=";
        return UnifiedMcpResponse.success(client.codeartsGet(path, ctx));
    }

    private static Map<String, Object> idBody(ProjectIdPayload payload) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("project_id", payload.projectId());
        body.put("projectId", payload.projectId());
        return body;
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
