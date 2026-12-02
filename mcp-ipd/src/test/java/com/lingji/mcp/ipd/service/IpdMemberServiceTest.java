package com.lingji.mcp.ipd.service;

import com.lingji.mcp.common.auth.McpAuthContextFilter;
import com.lingji.mcp.common.exception.McpBusinessException;
import com.lingji.mcp.ipd.client.IpdAccessClient;
import com.lingji.mcp.ipd.tool.payload.v2.ManageMembersPayload;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

/**
 * IpdMemberService 单元测试：Mock {@link IpdAccessClient}，覆盖 manageMembers 的
 * serviceCode 解析与逐条成员操作。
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

    private static Map<String, Object> mappingsResponse(Object... projects) {
        return Map.of("data", Map.of("projects", List.of(projects)));
    }

    @Test
    void shouldResolveServiceCodeFromMappingsAndAddMember() {
        when(client.codeartsPost(eq("/project/info/list/query-with-plans"), any(), any()))
                .thenReturn(mappingsResponse(
                        Map.of("projectId", 478, "serviceCode", "sg-478"),
                        Map.of("projectId", 479, "serviceCode", "sg-479")));
        when(client.customPost(anyString(), any(), any())).thenReturn(Map.of());

        var result = withRequestContext(() -> service.manageMembers(new ManageMembersPayload(
                "478", List.of(new ManageMembersPayload.MemberEntry("u-1", "owner")), null, null, "测试")));

        assertThat(result.code()).isEqualTo(0);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(client).customPost(eq("/addMember"), body.capture(), any());
        assertThat(body.getValue())
                .containsEntry("serviceCode", "sg-478")
                .containsEntry("userId", "u-1");
    }

    @Test
    void shouldRemoveAndUpdateMembersWithResolvedServiceCode() {
        when(client.codeartsPost(eq("/project/info/list/query-with-plans"), any(), any()))
                .thenReturn(mappingsResponse(Map.of("projectId", 478, "serviceCode", "sg-478")));
        when(client.customPost(anyString(), any(), any())).thenReturn(Map.of());

        withRequestContext(() -> service.manageMembers(new ManageMembersPayload(
                "478", null, List.of("u-2"), List.of(new ManageMembersPayload.MemberRoleEntry("u-3", "member")), "测试")));

        verify(client).customPost(eq("/deleteMember"), any(), any());
        verify(client).customPost(eq("/updateMember"), any(), any());
    }

    @Test
    void shouldRejectWhenProjectNotMapped() {
        when(client.codeartsPost(eq("/project/info/list/query-with-plans"), any(), any()))
                .thenReturn(mappingsResponse(Map.of("projectId", 479, "serviceCode", "sg-479")));

        assertThatThrownBy(() -> withRequestContext(() -> service.manageMembers(new ManageMembersPayload(
                "999", List.of(new ManageMembersPayload.MemberEntry("u-1", "member")), null, null, "测试"))))
                .isInstanceOf(McpBusinessException.class)
                .hasMessageContaining("PROJECT_NOT_MAPPED");
        verify(client).codeartsPost(eq("/project/info/list/query-with-plans"), any(), any());
        verify(client, never()).customPost(anyString(), any(), any());
    }

    @Test
    void shouldRejectWhenNoRequestContext() {
        assertThat(McpAuthContextFilter.getCurrentContext()).isNull();
        assertThatThrownBy(() -> service.manageMembers(new ManageMembersPayload(
                "478", List.of(new ManageMembersPayload.MemberEntry("u-1", "member")), null, null, "测试")))
                .isInstanceOf(McpBusinessException.class)
                .hasMessageContaining("未获取到请求上下文");
        verifyNoInteractions(client);
    }
}
