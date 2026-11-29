package com.lingji.mcp.ipd.service;

import com.lingji.mcp.common.auth.McpAuthContextFilter;
import com.lingji.mcp.common.exception.McpBusinessException;
import com.lingji.mcp.ipd.client.IpdAccessClient;
import com.lingji.mcp.ipd.tool.payload.member.MemberAddPayload;
import com.lingji.mcp.ipd.tool.payload.member.MemberEntry;
import com.lingji.mcp.ipd.tool.payload.project.ProjectIdPayload;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * IpdMemberService 单元测试：Mock {@link IpdAccessClient}。
 */
@ExtendWith(MockitoExtension.class)
class IpdMemberServiceTest {

    @Mock
    private IpdAccessClient client;

    @InjectMocks
    private IpdMemberService service;

    private <T> T withRequestContext(Supplier<T> supplier) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer test-token");
        request.addHeader("X-User-Id", "user-1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        try {
            new McpAuthContextFilter().doFilter(request, response, (req, res) ->
                    request.setAttribute("RESULT", supplier.get()));
        } catch (java.io.IOException | jakarta.servlet.ServletException e) {
            throw new IllegalStateException(e);
        }
        @SuppressWarnings("unchecked")
        T result = (T) request.getAttribute("RESULT");
        return result;
    }

    @Test
    void shouldListProjectMembersByProjectId() {
        when(client.codeartsGet(anyString(), any())).thenReturn(Map.of("users", List.of()));

        var result = withRequestContext(() ->
                service.listProjectMembers(new ProjectIdPayload("proj-1")));

        assertThat(result.code()).isEqualTo(0);
        verify(client).codeartsGet(eq("/projectAPI/queryProjectUsers?projectId=proj-1"), any());
    }

    @Test
    void shouldPostCamelCaseBodyWhenAddMembers() {
        when(client.customPost(anyString(), any(), any())).thenReturn(Map.of());

        withRequestContext(() -> service.addProjectMembers(
                new MemberAddPayload("proj-1", List.of(new MemberEntry("u-1", "member")))));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(client).customPost(eq("/addMember"), body.capture(), any());
        assertThat(body.getValue())
                .containsEntry("projectId", "proj-1")
                .containsKey("members");
    }

    @Test
    void shouldRemoveAndUpdateMembersViaDedicatedPaths() {
        when(client.customPost(anyString(), any(), any())).thenReturn(Map.of());

        withRequestContext(() -> service.removeProjectMembers(
                new com.lingji.mcp.ipd.tool.payload.member.MemberRemovePayload("proj-1", List.of("u-1"))));
        verify(client).customPost(eq("/deleteMember"), any(), any());

        withRequestContext(() -> service.updateProjectMembers(
                new com.lingji.mcp.ipd.tool.payload.member.MemberUpdatePayload(
                        "proj-1", List.of(new MemberEntry("u-1", "owner")))));
        verify(client).customPost(eq("/updateMember"), any(), any());
    }

    @Test
    void shouldQueryOrgStructureWithPost() {
        when(client.customPost(anyString(), any(), any())).thenReturn(Map.of("groups", List.of()));

        var result = withRequestContext(service::getOrgStructure);

        assertThat(result.code()).isEqualTo(0);
        verify(client).customPost(eq("/getGroup"), eq(Map.of()), any());
    }

    @Test
    void shouldRejectEmptyMembersBeforeCallingDownstream() {
        assertThatThrownBy(() -> withRequestContext(() ->
                service.addProjectMembers(new MemberAddPayload("proj-1", List.of()))))
                .isInstanceOf(McpBusinessException.class)
                .hasMessageContaining("参数校验失败")
                .hasMessageContaining("members 不能为空");
        verifyNoInteractions(client);
    }

    @Test
    void shouldRejectWhenNoRequestContext() {
        assertThat(McpAuthContextFilter.getCurrentContext()).isNull();
        assertThatThrownBy(service::getOrgStructure)
                .isInstanceOf(McpBusinessException.class)
                .hasMessageContaining("未获取到请求上下文");
        verifyNoInteractions(client);
    }
}
