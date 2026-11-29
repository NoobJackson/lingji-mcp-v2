package com.lingji.mcp.ipd.tool.payload.v2;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * ipd_create 入参。
 */
public record CreatePayload(
        @JsonPropertyDescription("创建目标: project | workitem | plan")
        @NotBlank(message = "scope 不能为空")
        @Pattern(regexp = "project|workitem|plan", message = "scope 必须是 project/workitem/plan")
        String scope,

        @JsonPropertyDescription("scope=project 时填写")
        @Valid ProjectCreate project,

        @JsonPropertyDescription("scope=workitem 时填写，数组格式：单条=[{...}]，批量=[{...},{...}]")
        @Valid List<@Valid WorkitemCreate> workitems,

        @JsonPropertyDescription("scope=plan 时填写")
        @Valid PlanCreate plan
) {
    /** 项目创建子对象。 */
    public record ProjectCreate(
            @JsonPropertyDescription("项目名称")
            @NotBlank(message = "项目名称 projectName 不能为空")
            String projectName,
            @JsonPropertyDescription("项目负责人（平台用户ID，先调 ipd_describe 查成员）")
            @NotBlank(message = "项目负责人 assignId 不能为空")
            String assignId,
            @JsonPropertyDescription("项目类型: 2=敏捷 3=IPD独立软件 4=IPD系统集成")
            @NotNull(message = "项目类型 type 不能为空")
            Integer type,
            @JsonPropertyDescription("所属组织ID")
            String groupId,
            @JsonPropertyDescription("英文名")
            String enProjectName
    ) {}

    /** 工作项创建子对象。 */
    public record WorkitemCreate(
            @JsonPropertyDescription("所属项目 ID")
            @NotBlank(message = "projectId 不能为空")
            String projectId,
            @JsonPropertyDescription("工作项标题")
            @NotBlank(message = "标题 title 不能为空")
            @Size(max = 255) String title,
            @JsonPropertyDescription("工作项描述")
            @NotBlank(message = "描述 description 不能为空")
            @Size(max = 8192) String description,
            @JsonPropertyDescription("工作项类型，先调 ipd_describe aspect=workItemType")
            @NotBlank(message = "类型 workItemType 不能为空")
            String workItemType,
            @JsonPropertyDescription("指派人用户ID")
            String assigneeId,
            @JsonPropertyDescription("优先级，先调 ipd_describe aspect=priority")
            String priority,
            @JsonPropertyDescription("父工作项 ID")
            String parentId,
            @JsonPropertyDescription("迭代 ID")
            String iterationId,
            @JsonPropertyDescription("计划开始日期 yyyy-MM-dd")
            String planStartDate,
            @JsonPropertyDescription("计划结束日期 yyyy-MM-dd")
            String planEndDate,
            @JsonPropertyDescription("IR关联的RR的ID")
            String ir2rr,
            @JsonPropertyDescription("US关联的RR的ID")
            String us2rr,
            @JsonPropertyDescription("Bug关联的IR的ID")
            String bug2ir
    ) {}

    /** 计划创建子对象。 */
    public record PlanCreate(
            @JsonPropertyDescription("所属项目 ID")
            @NotBlank(message = "projectId 不能为空")
            String projectId,
            @JsonPropertyDescription("计划名称")
            @NotBlank(message = "计划名称 name 不能为空")
            @Size(max = 255) String name,
            @JsonPropertyDescription("计划类别: PI | Iteration | PlanMilestone")
            @NotBlank(message = "category 不能为空")
            @Pattern(regexp = "PI|Iteration|PlanMilestone", message = "category 必须是 PI/Iteration/PlanMilestone")
            String category,
            @JsonPropertyDescription("责任人用户ID，先调 ipd_describe aspect=assignableUsers")
            @NotBlank(message = "责任人 owner 不能为空")
            String owner,
            @JsonPropertyDescription("计划开始日期 yyyy-MM-dd")
            @NotBlank(message = "开始日期 startDate 不能为空")
            String startDate,
            @JsonPropertyDescription("计划结束日期 yyyy-MM-dd")
            @NotBlank(message = "结束日期 endDate 不能为空")
            String endDate,
            @JsonPropertyDescription("计划描述")
            @Size(max = 2048) String description,
            @JsonPropertyDescription("Iteration时必填: 父发布计划(PI)的ID")
            String parentId
    ) {}
}