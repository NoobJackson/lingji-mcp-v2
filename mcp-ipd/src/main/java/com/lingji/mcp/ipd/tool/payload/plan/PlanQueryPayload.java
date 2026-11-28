package com.lingji.mcp.ipd.tool.payload.plan;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/**
 * 项目计划列表查询参数。
 */
public record PlanQueryPayload(
        @JsonPropertyDescription("项目 ID")
        @NotBlank(message = "projectId 不能为空，请先调用 listProjects 获取项目 ID")
        String projectId,

        @JsonPropertyDescription("关键词，模糊匹配计划名称")
        String keyword,

        @JsonPropertyDescription("每页数量，默认 20，最大 100")
        @Min(value = 1, message = "pageSize 必须大于 0")
        @Max(value = 100, message = "pageSize 不能超过 100，请缩小查询范围")
        Integer pageSize,

        @JsonPropertyDescription("页码，从 1 开始，默认 1")
        @Min(value = 1, message = "pageNum 必须大于等于 1")
        Integer pageNum
) {
    public PlanQueryPayload {
        if (pageSize == null) {
            pageSize = 20;
        }
        if (pageNum == null) {
            pageNum = 1;
        }
    }
}
