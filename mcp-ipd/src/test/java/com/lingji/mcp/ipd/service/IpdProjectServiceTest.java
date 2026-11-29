package com.lingji.mcp.ipd.service;

import com.lingji.mcp.common.auth.McpAuthContextFilter;
import com.lingji.mcp.common.exception.McpBusinessException;
import com.lingji.mcp.ipd.client.IpdAccessClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IpdProjectServiceTest {

    @Mock
    private IpdAccessClient client;

    @InjectMocks
    private IpdProjectService service;

    private <T> T withRequestContext(java.util.function.Supplier<T> supplier) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer test-token");
        request.addHeader("X-User-Id", "user-1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        McpAuthContextFilter filter = new McpAuthContextFilter();
        try {
            filter.doFilter(request, response, (req, res) ->
                    request.setAttribute("RESULT", supplier.get()));
        } catch (java.io.IOException | jakarta.servlet.ServletException e) {
            throw new IllegalStateException(e);
        }
        @SuppressWarnings("unchecked")
        T result = (T) request.getAttribute("RESULT");
        return result;
    }

    @Test
    void shouldReturnProjectListWithDefaultPagination() {
        when(client.codebuildGet(anyString(), any()))
                .thenReturn(Map.of("items", java.util.List.of()));

        var result = withRequestContext(() ->
                service.listProjects(new com.lingji.mcp.ipd.tool.payload.project.ProjectQueryPayload(null, null, null)));

        assertThat(result.code()).isEqualTo(0);
        assertThat(result.message()).isEqualTo("success");
        assertThat(result.data()).isNotNull();

        ArgumentCaptor<String> path = ArgumentCaptor.forClass(String.class);
        verify(client).codebuildGet(path.capture(), any());
        assertThat(path.getValue())
                .contains("/v1/domain/project/getProjectList")
                .contains("pageSize=20")
                .contains("pageNo=1")
                .doesNotContain("search=");
    }

    @Test
    void shouldAppendKeywordToSearchParam() {
        when(client.codebuildGet(anyString(), any())).thenReturn(Map.of());

        withRequestContext(() ->
                service.listProjects(new com.lingji.mcp.ipd.tool.payload.project.ProjectQueryPayload("灵畿", 10, 2)));

        ArgumentCaptor<String> path = ArgumentCaptor.forClass(String.class);
        verify(client).codebuildGet(path.capture(), any());
        assertThat(path.getValue())
                .contains("pageSize=10")
                .contains("pageNo=2")
                .contains("search=")
                .contains("%E7%81%B5%E7%95%BF");
    }

    @Test
    void shouldPostDualKeyBodyForGetProject() {
        when(client.codeartsPost(anyString(), any(), any())).thenReturn(Map.of("name", "p1"));

        var result = withRequestContext(() ->
                service.getProject(new com.lingji.mcp.ipd.tool.payload.project.ProjectIdPayload("proj-1")));

        assertThat(result.code()).isEqualTo(0);
        verify(client).codeartsPost(eq("/project/info/detail/get"),
                eq(Map.of("project_id", "proj-1", "projectId", "proj-1")), any());
    }

    @Test
    void shouldCreateProjectWithCamelCaseBody() {
        when(client.customPost(anyString(), any(), any())).thenReturn(Map.of("id", "new-1"));

        withRequestContext(() -> service.createProject(
                new com.lingji.mcp.ipd.tool.payload.project.ProjectCreatePayload(
                        "项目A", "描述", "tpl-1", "user-1", null)));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(client).customPost(eq("/addProject"), body.capture(), any());
        assertThat(body.getValue())
                .containsEntry("name", "项目A")
                .containsEntry("templateId", "tpl-1")
                .containsEntry("ownerUserId", "user-1")
                .doesNotContainKey("groupId");
    }

    @Test
    void shouldFillOperatorIdFromContextWhenDeleteProject() {
        when(client.customPost(anyString(), any(), any())).thenReturn(Map.of());

        withRequestContext(() -> service.deleteProject(
                new com.lingji.mcp.ipd.tool.payload.project.ProjectIdPayload("proj-9")));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(client).customPost(eq("/deleteProject"), body.capture(), any());
        assertThat(body.getValue())
                .containsEntry("project_id", "proj-9")
                .containsEntry("projectId", "proj-9")
                .containsEntry("operatorId", "user-1");
    }

    @Test
    void shouldRejectInvalidPayloadBeforeCallingDownstream() {
        assertThatThrownBy(() -> withRequestContext(() -> service.createProject(
                new com.lingji.mcp.ipd.tool.payload.project.ProjectCreatePayload(
                        "", "描述", "tpl-1", "user-1", null))))
                .isInstanceOf(McpBusinessException.class)
                .hasMessageContaining("参数校验失败")
                .extracting(e -> ((McpBusinessException) e).getCode())
                .isEqualTo(400);

        org.mockito.Mockito.verifyNoInteractions(client);
    }

    @Test
    void shouldRejectWhenNoRequestContext() {
        assertThat(McpAuthContextFilter.getCurrentContext()).isNull();
        assertThatThrownBy(() -> service.listProjects(
                new com.lingji.mcp.ipd.tool.payload.project.ProjectQueryPayload(null, null, null)))
                .isInstanceOf(McpBusinessException.class)
                .hasMessageContaining("未获取到请求上下文")
                .extracting(e -> ((McpBusinessException) e).getCode())
                .isEqualTo(401);
        org.mockito.Mockito.verifyNoInteractions(client);
    }

    @Test
    void shouldCallStatusListPathForListProjectStatus() {
        when(client.codeartsGet(anyString(), any())).thenReturn(Map.of());

        withRequestContext(() -> service.listProjectStatus(
                new com.lingji.mcp.ipd.tool.payload.project.ProjectIdPayload("proj-1")));

        ArgumentCaptor<String> path = ArgumentCaptor.forClass(String.class);
        verify(client).codeartsGet(path.capture(), any());
        assertThat(path.getValue())
                .startsWith("/project/field/status?projectId=proj-1&categories=");
    }
}