package com.lingji.mcp.ipd.tool.payload.v2;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * ipd_update 入参。
 */
public record UpdatePayload(
        @JsonPropertyDescription("更新目标: project | workitem | plan")
        @NotBlank(message = "scope 不能为空")
        @Pattern(regexp = "project|workitem|plan", message = "scope 必须是 project/workitem/plan")
        String scope,

        @JsonPropertyDescription("单条更新: 资源 ID（与 ids 二选一）")
        String id,

        @JsonPropertyDescription("批量同字段更新: ID 列表（与 id 二选一，scope=workitem 可用）")
        List<String> ids,

        @JsonPropertyDescription("要更新的字段，只传需要改的")
        Map<String, Object> data,

        @JsonPropertyDescription("工时（小时），填了自动记工时")
        BigDecimal workHours,

        @JsonPropertyDescription("工时日期，默认当天")
        String workDate,

        @JsonPropertyDescription("工时说明")
        String workDesc,

        @JsonPropertyDescription("控制返回字段，默认 status")
        String returnFields
) {}