package com.lingji.mcp.ipd.tool.payload.dashboard;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * 记录项目工时参数。
 */
public record WorkHourCreatePayload(
        @JsonPropertyDescription("项目 ID")
        @NotBlank(message = "projectId 不能为空，请先调用 listProjects 获取项目 ID")
        String projectId,

        @JsonPropertyDescription("工作项 ID")
        @NotBlank(message = "workItemId 不能为空，请先调用 listWorkItems 获取工作项 ID")
        String workItemId,

        @JsonPropertyDescription("工时数值（小时）")
        @NotNull(message = "工时 hours 不能为空")
        @DecimalMin(value = "0.5", message = "工时不能少于 0.5 小时")
        @DecimalMax(value = "24", message = "单次记录工时不能超过 24 小时")
        BigDecimal hours,

        @JsonPropertyDescription("工时发生日期，格式 yyyy-MM-dd，默认当天")
        String date,

        @JsonPropertyDescription("工作内容描述")
        @Size(max = 2048, message = "工时描述不能超过 2048 个字符")
        String description
) {
}
