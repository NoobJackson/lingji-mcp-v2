package com.lingji.mcp.ipd.tool.payload.plan;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * 批量删除项目计划参数。
 */
public record PlanDeletePayload(
        @JsonPropertyDescription("待删除的计划 ID 列表")
        @NotEmpty(message = "planIds 不能为空，请至少提供一个计划 ID")
        List<String> planIds
) {
}
