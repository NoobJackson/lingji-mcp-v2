package com.lingji.mcp.ipd.tool.payload.member;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * 从项目移除成员参数。
 */
public record MemberRemovePayload(
        @JsonPropertyDescription("项目 ID")
        @NotBlank(message = "projectId 不能为空，请先调用 listProjects 获取项目 ID")
        String projectId,

        @JsonPropertyDescription("待移除的用户 ID 列表")
        @NotEmpty(message = "userIds 不能为空，请至少提供一个用户 ID")
        List<String> userIds
) {
}
