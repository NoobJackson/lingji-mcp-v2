package com.lingji.mcp.ipd.tool.payload.v2;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;

import java.util.List;

/**
 * ipd_delete 入参。
 */
public record DeletePayload(
        @JsonPropertyDescription("删除目标: project | workitem | plan")
        @NotBlank(message = "scope 不能为空")
        @Pattern(regexp = "project|workitem|plan", message = "scope 必须是 project/workitem/plan")
        String scope,

        @JsonPropertyDescription("scope=workitem/plan 时必填: 项目 ID")
        String projectId,

        @JsonPropertyDescription("待删除的 ID 列表")
        @NotEmpty(message = "ids 不能为空")
        List<String> ids,

        @JsonPropertyDescription("删除理由")
        @NotBlank(message = "reason 不能为空")
        String reason,

        @JsonPropertyDescription("scope=workitem 时必填: true=永久删除不可恢复，false=软删除可回收")
        Boolean permanent,

        @JsonPropertyDescription("二次确认时传入 confirmToken，首次调用不填")
        String confirmToken
) {}