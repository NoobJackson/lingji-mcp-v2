package com.lingji.mcp.ipd.client;

import com.lingji.mcp.common.context.McpRequestContext;
import com.lingji.mcp.common.exception.McpBusinessException;
import com.lingji.mcp.ipd.config.IpdServiceConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.http.MediaType.APPLICATION_JSON;

/**
 * IpdAccessClient 单元测试：使用 MockRestServiceServer 校验
 * URL 拼接、凭证头注入与下游异常转换。
 */
class IpdAccessClientTest {

    private static final McpRequestContext CTX = McpRequestContext.builder()
            .userId("user-1")
            .tenantId("tenant-1")
            .token("token-abc")
            .traceId("trace-1")
            .build();

    private RestTemplate restTemplate;
    private MockRestServiceServer server;
    private IpdAccessClient client;

    @BeforeEach
    void setUp() {
        IpdServiceConfig config = new IpdServiceConfig();
        config.setBaseUrl("http://downstream.example");
        restTemplate = new RestTemplate();
        server = MockRestServiceServer.bindTo(restTemplate).build();
        client = new IpdAccessClient(config, restTemplate);
    }

    @Test
    void shouldSendHeadersAndReturnBodyOnGet() {
        server.expect(requestTo("http://downstream.example/project/field/status?projectId=1"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer token-abc"))
                .andExpect(header("X-User-Id", "user-1"))
                .andExpect(header("X-Tenant-Id", "tenant-1"))
                .andExpect(header("X-Trace-Id", "trace-1"))
                .andRespond(withSuccess("{\"code\":0,\"data\":{}}", APPLICATION_JSON));

        Map<String, Object> result = client.get("/project/field/status?projectId=1", CTX);

        assertThat(result).containsEntry("code", 0);
        server.verify();
    }

    @Test
    void shouldPostJsonBodyAndReturnBody() {
        server.expect(requestTo("http://downstream.example/addProject"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer token-abc"))
                .andRespond(withSuccess("{\"code\":0,\"data\":{\"id\":\"p1\"}}", APPLICATION_JSON));

        Map<String, Object> result = client.post("/addProject", Map.of("name", "项目A"), CTX);

        assertThat(result).isNotNull();
        server.verify();
    }

    @Test
    void shouldConvertDownstreamFailureToBusinessException() {
        server.expect(requestTo("http://downstream.example/getGroup"))
                .andRespond(withServerError());

        assertThatThrownBy(() -> client.post("/getGroup", Map.of(), CTX))
                .isInstanceOf(McpBusinessException.class)
                .hasMessageContaining("下游 IPD 服务调用失败");
    }

    @Test
    void shouldTolerateMissingOptionalContextFields() {
        McpRequestContext bare = McpRequestContext.builder().token("t").build();
        server.expect(requestTo("http://downstream.example/getGroup"))
                .andExpect(header("Authorization", "Bearer t"))
                .andRespond(withSuccess("{}", APPLICATION_JSON));

        Map<String, Object> result = client.post("/getGroup", null, bare);

        assertThat(result).isNotNull();
        server.verify();
    }

    @Test
    void shouldConvertPayloadToNonNullCamelCaseMap() {
        Map<String, Object> map = IpdAccessClient.toCamelCaseMap(
                new com.lingji.mcp.ipd.tool.payload.project.ProjectCreatePayload(
                        "n", "d", "tpl", "owner", null));
        assertThat(map)
                .containsEntry("name", "n")
                .containsEntry("templateId", "tpl")
                .doesNotContainKey("groupId");
    }
}
