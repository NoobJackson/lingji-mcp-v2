package com.lingji.mcp.ipd.tool.payload.v2;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import java.util.List;
import java.util.Map;

/**
 * ipd_query 入参。
 *
 * <p>根据 scope 确定查询目标资源类型，通过 {resource}Id 区分列表/详情模式。
 */
public record QueryPayload(
        @JsonPropertyDescription("查询目标: project | workitem | plan | member | workbench")
        @NotBlank(message = "scope 不能为空")
        @Pattern(regexp = "project|workitem|plan|member|workbench", message = "scope 必须是 project/workitem/plan/member/workbench")
        String scope,

        @JsonPropertyDescription("项目 ID。scope=workitem/plan/member 时必填；scope=project 时不填=查列表，填=查详情；scope=workbench 时不填")
        String projectId,

        @JsonPropertyDescription("工作项 ID。scope=workitem 时填=查单条详情，不填=查列表")
        String workItemId,

        @JsonPropertyDescription("计划 ID。scope=plan 时填=查单条详情，不填=查列表")
        String planId,

        @JsonPropertyDescription("关键词，模糊匹配名称/标题")
        String keyword,

        @JsonPropertyDescription("按 scope 不同的筛选条件: status, workItemType, assigneeId, iterationId, parentId")
        Map<String, String> filters,

        @JsonPropertyDescription("排序字段。scope=workitem 默认 updatedTime，其余默认 createdTime")
        String sortBy,

        @JsonPropertyDescription("排序方向: ASC | DESC，默认 DESC")
        @Pattern(regexp = "ASC|DESC", message = "sortOrder 必须是 ASC 或 DESC")
        String sortOrder,

        @JsonPropertyDescription("scope=workitem 可用: LIST 平铺列表，TREE 树形，默认 LIST")
        @Pattern(regexp = "LIST|TREE", message = "view 必须是 LIST 或 TREE")
        String view,

        @JsonPropertyDescription("每页数量，默认 20，最大 100")
        Integer pageSize,

        @JsonPropertyDescription("页码，从 1 开始，默认 1")
        Integer pageNum,

        @JsonPropertyDescription("逗号分隔返回字段。不填=摘要，full=全部。仅控制主资源字段")
        String fields,

        @JsonPropertyDescription("内联关联数据: scope=workitem 支持 children；关联资源始终返回摘要")
        List<String> include
) {
    public QueryPayload {
        if (pageSize == null) pageSize = 20;
        if (pageNum == null) pageNum = 1;
        if (view == null || view.isBlank()) view = "LIST";
        if (sortOrder == null || sortOrder.isBlank()) sortOrder = "DESC";
    }
}