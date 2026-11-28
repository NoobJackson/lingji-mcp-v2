package com.lingji.mcp.ipd.tool.payload.member;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * 更新项目成员角色参数。
 */
public record MemberUpdatePayload(
        @JsonPropertyDescription("项目 ID")
        @NotBlank(message = "projectId 不能为空，请先调用 listProjects 获取项目 ID")
        String projectId,

        @JsonPropertyDescription("待更新角色的成员列表")
        @NotEmpty(message = "members 不能为空，请至少提供一个成员")
        List<@Valid MemberEntry> members
) {
}
