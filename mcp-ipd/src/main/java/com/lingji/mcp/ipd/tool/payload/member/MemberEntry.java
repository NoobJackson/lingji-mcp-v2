package com.lingji.mcp.ipd.tool.payload.member;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 项目成员条目：用户 ID 与角色。
 */
public record MemberEntry(
        @JsonPropertyDescription("用户 ID")
        @NotBlank(message = "成员 userId 不能为空，请先调用 getOrgStructure 获取用户 ID")
        String userId,

        @JsonPropertyDescription("成员角色，如 owner、member、guest")
        @Size(max = 64, message = "成员角色不能超过 64 个字符")
        String role
) {
}
