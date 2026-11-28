package com.lingji.mcp.ipd.tool.payload.project;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;

/**
 * 项目 ID 定位参数。
 */
public record ProjectIdPayload(
        @JsonPropertyDescription("项目 ID")
        @NotBlank(message = "projectId 不能为空，请先调用 listProjects 获取项目 ID")
        String projectId
) {
}
