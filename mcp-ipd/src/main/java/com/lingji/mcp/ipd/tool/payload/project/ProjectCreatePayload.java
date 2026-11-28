package com.lingji.mcp.ipd.tool.payload.project;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 创建项目参数。
 */
public record ProjectCreatePayload(
        @JsonPropertyDescription("项目名称")
        @NotBlank(message = "项目名称 name 不能为空")
        @Size(max = 64, message = "项目名称不能超过 64 个字符")
        String name,

        @JsonPropertyDescription("项目描述")
        @Size(max = 1024, message = "项目描述不能超过 1024 个字符")
        String description,

        @JsonPropertyDescription("项目模板 ID")
        @NotBlank(message = "模板 ID templateId 不能为空，请先向管理员确认可用模板")
        String templateId,

        @JsonPropertyDescription("项目负责人用户 ID")
        @NotBlank(message = "负责人 ownerUserId 不能为空，请先调用 getOrgStructure 选择成员")
        String ownerUserId,

        @JsonPropertyDescription("项目所属组织 ID，可选")
        String groupId
) {
}
