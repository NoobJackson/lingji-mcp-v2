package com.lingji.mcp.ipd.tool.payload.v2;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;

import java.util.List;

/**
 * ipd_manageMembers 入参。
 */
public record ManageMembersPayload(
        @JsonPropertyDescription("项目 ID。Service 层内部查 mappings 获取 serviceCode")
        @NotBlank(message = "projectId 不能为空")
        String projectId,

        @JsonPropertyDescription("待添加的成员列表")
        List<MemberEntry> add,

        @JsonPropertyDescription("待移除的用户 ID 列表")
        List<String> remove,

        @JsonPropertyDescription("待更新角色的成员列表")
        List<MemberRoleEntry> updateRole,

        @JsonPropertyDescription("操作说明（审计用）")
        String reason
) {
    public record MemberEntry(
            @JsonPropertyDescription("用户 ID")
            @NotBlank(message = "userId 不能为空")
            String userId,
            @JsonPropertyDescription("角色: owner/member/guest，默认 member")
            String role
    ) {}

    public record MemberRoleEntry(
            @JsonPropertyDescription("用户 ID")
            @NotBlank(message = "userId 不能为空")
            String userId,
            @JsonPropertyDescription("角色: owner/member/guest")
            @NotBlank(message = "role 不能为空")
            String role
    ) {}
}