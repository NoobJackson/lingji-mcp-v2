package com.lingji.mcp.ipd.tool.payload.project;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 更新项目参数。可选字段为空时表示不修改。
 */
public record ProjectUpdatePayload(
        @JsonPropertyDescription("项目 ID")
        @NotBlank(message = "projectId 不能为空，请先调用 listProjects 获取项目 ID")
        String projectId,

        @JsonPropertyDescription("新项目名称，可选")
        @Size(max = 64, message = "项目名称不能超过 64 个字符")
        String name,

        @JsonPropertyDescription("新项目描述，可选")
        @Size(max = 1024, message = "项目描述不能超过 1024 个字符")
        String description
) {
}
