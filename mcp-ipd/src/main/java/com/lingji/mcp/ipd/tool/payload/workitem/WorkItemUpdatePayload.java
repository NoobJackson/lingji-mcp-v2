package com.lingji.mcp.ipd.tool.payload.workitem;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 更新工作项参数。传入列表即可批量更新，字段为空表示不修改。
 */
public record WorkItemUpdatePayload(
        @JsonPropertyDescription("工作项 ID")
        @NotBlank(message = "workItemId 不能为空，请先调用 listWorkItems 获取工作项 ID")
        String workItemId,

        @JsonPropertyDescription("新状态，取值请先调用 listProjectStatus 获取")
        String status,

        @JsonPropertyDescription("新指派人用户 ID")
        String assigneeId,

        @JsonPropertyDescription("新标题")
        @Size(max = 255, message = "工作项标题不能超过 255 个字符")
        String title,

        @JsonPropertyDescription("新优先级，取值以 listProjectStatus 返回的可用选项为准")
        String priority,

        @JsonPropertyDescription("新描述")
        @Size(max = 8192, message = "工作项描述不能超过 8192 个字符")
        String description
) {
}
