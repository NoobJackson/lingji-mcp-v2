package com.lingji.mcp.ipd.tool.payload.workitem;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * 批量删除工作项参数。
 */
public record WorkItemDeletePayload(
        @JsonPropertyDescription("待删除的工作项 ID 列表")
        @NotEmpty(message = "workItemIds 不能为空，请至少提供一个工作项 ID")
        List<String> workItemIds
) {
}
