package com.lingji.mcp.ipd.tool.payload.plan;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 创建项目计划参数。
 */
public record PlanCreatePayload(
        @JsonPropertyDescription("计划名称")
        @NotBlank(message = "计划名称 name 不能为空")
        @Size(max = 255, message = "计划名称不能超过 255 个字符")
        String name,

        @JsonPropertyDescription("所属项目 ID")
        @NotBlank(message = "projectId 不能为空，请先调用 listProjects 获取项目 ID")
        String projectId,

        @JsonPropertyDescription("计划开始日期，格式 yyyy-MM-dd")
        String startDate,

        @JsonPropertyDescription("计划结束日期，格式 yyyy-MM-dd，不得早于 startDate")
        String endDate,

        @JsonPropertyDescription("计划描述")
        @Size(max = 2048, message = "计划描述不能超过 2048 个字符")
        String description
) {
}
