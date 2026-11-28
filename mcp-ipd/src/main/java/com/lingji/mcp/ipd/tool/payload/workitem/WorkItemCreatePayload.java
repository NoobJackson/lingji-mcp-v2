package com.lingji.mcp.ipd.tool.payload.workitem;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 创建工作项参数。支持单条、批量（列表多元素）与迭代批量（指定 iterationId），
 * 由服务层根据列表规模与 iterationId 自动路由。
 */
public record WorkItemCreatePayload(
        @JsonPropertyDescription("工作项标题")
        @NotBlank(message = "工作项标题 title 不能为空")
        @Size(max = 255, message = "工作项标题不能超过 255 个字符")
        String title,

        @JsonPropertyDescription("所属项目 ID")
        @NotBlank(message = "projectId 不能为空，请先调用 listProjects 获取项目 ID")
        String projectId,

        @JsonPropertyDescription("工作项类型")
        @NotNull(message = "工作项类型 workItemType 不能为空，可选值：RR、SF、IR、SR、AR、US、EPIC、FE、TASK、BUG")
        WorkItemType workItemType,

        @JsonPropertyDescription("目标状态，创建或更新前请先调用 listProjectStatus 获取合法状态值")
        String status,

        @JsonPropertyDescription("迭代 ID，指定后按迭代批量创建")
        String iterationId,

        @JsonPropertyDescription("指派人（责任人）用户 ID")
        String assigneeId,

        @JsonPropertyDescription("优先级，取值以 listProjectStatus 返回的可用选项为准")
        String priority,

        @JsonPropertyDescription("工作项描述")
        @Size(max = 8192, message = "工作项描述不能超过 8192 个字符")
        String description,

        @JsonPropertyDescription("父工作项 ID，可选")
        String parentId,

        @JsonPropertyDescription("计划开始日期，格式 yyyy-MM-dd，可选")
        String planStartDate,

        @JsonPropertyDescription("计划结束日期，格式 yyyy-MM-dd，可选")
        String planEndDate
) {
}
