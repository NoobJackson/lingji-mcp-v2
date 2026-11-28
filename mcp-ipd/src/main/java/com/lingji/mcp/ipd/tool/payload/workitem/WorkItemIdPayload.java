package com.lingji.mcp.ipd.tool.payload.workitem;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;

/**
 * 工作项 ID 定位参数。
 */
public record WorkItemIdPayload(
        @JsonPropertyDescription("工作项 ID")
        @NotBlank(message = "workItemId 不能为空，请先调用 listWorkItems 获取工作项 ID")
        String workItemId
) {
}
