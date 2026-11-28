package com.lingji.mcp.ipd.tool.payload;

import com.lingji.mcp.ipd.tool.IpdWorkItemTool;
import com.lingji.mcp.ipd.tool.payload.dashboard.WorkHourCreatePayload;
import com.lingji.mcp.ipd.tool.payload.member.MemberAddPayload;
import com.lingji.mcp.ipd.tool.payload.member.MemberEntry;
import com.lingji.mcp.ipd.tool.payload.plan.PlanDeletePayload;
import com.lingji.mcp.ipd.tool.payload.project.ProjectCreatePayload;
import com.lingji.mcp.ipd.tool.payload.project.ProjectIdPayload;
import com.lingji.mcp.ipd.tool.payload.project.ProjectQueryPayload;
import com.lingji.mcp.ipd.tool.payload.workitem.WorkItemCreatePayload;
import com.lingji.mcp.ipd.tool.payload.workitem.WorkItemDeletePayload;
import com.lingji.mcp.ipd.tool.payload.workitem.WorkItemQueryPayload;
import com.lingji.mcp.ipd.tool.payload.workitem.WorkItemType;
import com.lingji.mcp.common.exception.McpBusinessException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Payload Bean Validation 校验测试。
 */
class PayloadValidationTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        if (validatorFactory != null) {
            validatorFactory.close();
        }
    }

    private static List<String> violationMessages(Object payload) {
        return validator.validate(payload).stream()
                .map(ConstraintViolation::getMessage)
                .toList();
    }

    @Test
    void shouldRejectEmptyProjectName() {
        var payload = new ProjectCreatePayload("", "描述", "tpl-1", "user-1", null);
        assertThat(violationMessages(payload))
                .anyMatch(msg -> msg.contains("name 不能为空"));
    }

    @Test
    void shouldRejectMissingProjectIdForWorkItems() {
        var payload = new WorkItemCreatePayload("标题", null, WorkItemType.TASK, null, null, null, null, null, null, null, null);
        assertThat(violationMessages(payload))
                .anyMatch(msg -> msg.contains("projectId 不能为空"));
    }

    @Test
    void shouldRejectInvalidPagination() {
        assertThat(violationMessages(new ProjectQueryPayload("kw", 0, 1)))
                .anyMatch(msg -> msg.contains("pageSize"));
        assertThat(violationMessages(new ProjectQueryPayload("kw", 20, 0)))
                .anyMatch(msg -> msg.contains("pageNum"));
    }

    @Test
    void shouldRejectEmptyWorkItemIdsForDelete() {
        var payload = new WorkItemDeletePayload(List.of());
        assertThat(violationMessages(payload))
                .anyMatch(msg -> msg.contains("workItemIds 不能为空"));
    }

    @Test
    void shouldCascadeValidateMemberEntries() {
        var payload = new MemberAddPayload("proj-1", List.of(new MemberEntry("", "member")));
        assertThat(violationMessages(payload))
                .anyMatch(msg -> msg.contains("userId 不能为空"));
    }

    @Test
    void shouldRejectInvalidWorkHours() {
        var payload = new WorkHourCreatePayload("proj-1", "wi-1", new BigDecimal("48"), null, null);
        assertThat(violationMessages(payload))
                .anyMatch(msg -> msg.contains("24 小时"));
    }

    @Test
    void shouldAcceptValidPayloadsWithoutViolations() {
        assertThat(validator.validate(
                new ProjectCreatePayload("灵畿项目", "描述", "tpl-1", "user-1", null))).isEmpty();
        assertThat(validator.validate(
                new WorkItemCreatePayload("标题", "proj-1", WorkItemType.BUG, "new", null,
                        "user-1", "high", "描述", null, null, null))).isEmpty();
        assertThat(validator.validate(
                new PlanDeletePayload(List.of("plan-1", "plan-2")))).isEmpty();
        assertThat(validator.validate(
                new ProjectIdPayload("proj-1"))).isEmpty();
    }

    @Test
    void shouldApplyPaginationDefaults() {
        var payload = new ProjectQueryPayload(null, null, null);
        assertThat(payload.pageSize()).isEqualTo(20);
        assertThat(payload.pageNum()).isEqualTo(1);
    }

    @Test
    void shouldThrowPlaceholderBusinessException() {
        // WorkItem 工具仍是 501 占位实现
        var tool = new IpdWorkItemTool();
        assertThatThrownBy(() -> tool.listWorkItems(new WorkItemQueryPayload(
                "proj-1", null, null, null, null, null, null)))
                .isInstanceOf(McpBusinessException.class)
                .hasMessageContaining("listWorkItems 功能开发中");
    }
}
