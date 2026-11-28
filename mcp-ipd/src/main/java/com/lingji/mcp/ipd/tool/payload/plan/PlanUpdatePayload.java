package com.lingji.mcp.ipd.tool.payload.plan;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 更新项目计划参数。可选字段为空时表示不修改。
 */
public record PlanUpdatePayload(
        @JsonPropertyDescription("计划 ID")
        @NotBlank(message = "planId 不能为空，请先调用 listPlans 获取计划 ID")
        String planId,

        @JsonPropertyDescription("新计划名称，可选")
        @Size(max = 255, message = "计划名称不能超过 255 个字符")
        String name,

        @JsonPropertyDescription("新计划开始日期，格式 yyyy-MM-dd，可选")
        String startDate,

        @JsonPropertyDescription("新计划结束日期，格式 yyyy-MM-dd，可选")
        String endDate,

        @JsonPropertyDescription("新计划描述，可选")
        @Size(max = 2048, message = "计划描述不能超过 2048 个字符")
        String description
) {
}
