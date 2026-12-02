package com.lingji.mcp.ipd.tool.payload.v2;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * ipd_describe 入参。
 */
public record DescribePayload(
        @JsonPropertyDescription("aspect≠org|mappings 时必填: 项目 ID")
        String projectId,

        @JsonPropertyDescription("元数据维度。常用: status/assignableUsers/iterations。all 会并行调 6 个下游接口，仅当确实需要全量时使用")
        @NotBlank(message = "aspect 不能为空")
        @Pattern(regexp = "status|workItemType|priority|assignableUsers|iterations|org|mappings|all",
                message = "aspect 必须是 status/workItemType/priority/assignableUsers/iterations/org/mappings/all")
        String aspect,

        @JsonPropertyDescription("aspect=org|assignableUsers 时用于搜索过滤")
        String keyword,

        @JsonPropertyDescription("aspect=status 时可选: 状态类别，默认 Bug")
        String categories
) {}