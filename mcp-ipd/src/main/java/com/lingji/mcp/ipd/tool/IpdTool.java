package com.lingji.mcp.ipd.tool;

import com.lingji.mcp.common.response.UnifiedMcpResponse;
import com.lingji.mcp.ipd.service.*;
import com.lingji.mcp.ipd.tool.payload.v2.*;
import jakarta.validation.Valid;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * IPD 域统一 MCP 工具集（6 个工具）。
 * <p>
 * 按任务场景聚合，替代原有 22 个按资源 CRUD 拆分的工具。
 */
@Component
public class IpdTool {

    private final IpdQueryService queryService;
    private final IpdWriteService writeService;
    private final IpdMemberService memberService;
    private final IpdDescribeService describeService;

    public IpdTool(IpdQueryService queryService,
                   IpdWriteService writeService,
                   IpdMemberService memberService,
                   IpdDescribeService describeService) {
        this.queryService = queryService;
        this.writeService = writeService;
        this.memberService = memberService;
        this.describeService = describeService;
    }

    @Tool(description = """
            统一查询入口。先选 scope 确定查什么类型（project/workitem/plan/member/workbench），\
            再填对应参数。查详情传 {resource}Id，查列表不传。\
            fields 控制返回字段，默认返回摘要（不含描述全文）。\
            include=["children"] 内联子项但子项始终返回摘要。""")
    public UnifiedMcpResponse<Map<String, Object>> ipd_query(
            @ToolParam(required = true, description = "查询参数")
            @Valid QueryPayload payload) {
        return queryService.query(payload);
    }

    @Tool(description = """
            统一创建入口。根据 scope 选填对应的子对象（project/workitems/plan）。\
            scope=workitem 时 workitems 为数组：一个元素=单条，多个元素=批量创建。\
            创建前先调 ipd_describe 获取可用状态/类型/优先级等枚举值。\
            成功后返回资源摘要。""")
    public UnifiedMcpResponse<Map<String, Object>> ipd_create(
            @ToolParam(required = true, description = "创建参数")
            @Valid CreatePayload payload) {
        return writeService.create(payload);
    }

    @Tool(description = """
            统一更新入口。单条更新传 id + data（只传要改的字段），\
            批量同字段更新传 ids + data。\
            workHours 填了会自动记工时，不用单独调工时工具。\
            returnFields 控制返回字段，默认只返 status。\
            如果返回 partialFailure，可单独再调用一次只传 workHours + workDate 补记工时。""")
    public UnifiedMcpResponse<Map<String, Object>> ipd_update(
            @ToolParam(required = true, description = "更新参数")
            @Valid UpdatePayload payload) {
        return writeService.update(payload);
    }

    @Tool(description = """
            项目成员管理专用工具。add/remove/updateRole 三个数组独立操作，可同时传也可以只传一个。\
            添加成员时 role 默认为 member；更新角色时 role 必填。\
            操作非原子，返回每条结果的成败状态。""")
    public UnifiedMcpResponse<Map<String, Object>> ipd_manageMembers(
            @ToolParam(required = true, description = "成员管理参数")
            @Valid ManageMembersPayload payload) {
        return memberService.manageMembers(payload);
    }

    @Tool(description = """
            删除操作。reason 必填，说明为什么要删。\
            首次调用（不传 confirmToken）返回预览+confirmToken，不会真正执行。\
            用户确认后再调一次，传 confirmToken 和相同的 scope/ids/permanent 执行删除。\
            如果 confirmToken 丢失或过期，重新发起首次调用即可。""")
    public UnifiedMcpResponse<Map<String, Object>> ipd_delete(
            @ToolParam(required = true, description = "删除参数")
            @Valid DeletePayload payload) {
        return writeService.delete(payload);
    }

    @Tool(description = """
            项目元数据字典，用于获取创建/更新工作项时的合法值（状态、类型、优先级等）。\
            aspect 必选一个维度，按需获取，不要每次都选 all（all 并行调 6 个下游接口，token 量大）。\
            常用：查状态传 status，查可分配人传 assignableUsers，查迭代传 iterations。""")
    public UnifiedMcpResponse<Map<String, Object>> ipd_describe(
            @ToolParam(required = true, description = "元数据查询参数")
            @Valid DescribePayload payload) {
        return describeService.describe(payload);
    }
}