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

class IpdAccessClientTest {

    private static final String BASE = "http://downstream.example";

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
        config.getCustom().setBaseUrl(BASE);
        config.getCodearts().setBaseUrl(BASE);
        config.getCodebuild().setBaseUrl(BASE);
        restTemplate = new RestTemplate();
        server = MockRestServiceServer.bindTo(restTemplate).build();
        client = new IpdAccessClient(config, restTemplate);
    }

    @Test
    void shouldSendHeadersAndReturnBodyOnCodeartsGet() {
        server.expect(requestTo(BASE + "/project/field/status?projectId=1"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer token-abc"))
                .andExpect(header("X-User-Id", "user-1"))
                .andRespond(withSuccess("{\"code\":0,\"data\":{}}", APPLICATION_JSON));

        Map<String, Object> result = client.codeartsGet("/project/field/status?projectId=1", CTX);
        assertThat(result).containsEntry("code", 0);
        server.verify();
    }

    @Test
    void shouldPostJsonBodyAndReturnBodyOnCustomPost() {
        server.expect(requestTo(BASE + "/addProject"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"code\":0,\"data\":{\"id\":\"p1\"}}", APPLICATION_JSON));

        Map<String, Object> result = client.customPost("/addProject", Map.of("name", "项目A"), CTX);
        assertThat(result).isNotNull();
        server.verify();
    }

    @Test
    void shouldConvertDownstreamFailureToBusinessException() {
        server.expect(requestTo(BASE + "/getGroup"))
                .andRespond(withServerError());

        assertThatThrownBy(() -> client.customPost("/getGroup", Map.of(), CTX))
                .isInstanceOf(McpBusinessException.class)
                .hasMessageContaining("下游 IPD 服务调用失败");
    }

    @Test
    void shouldTolerateMissingOptionalContextFields() {
        McpRequestContext bare = McpRequestContext.builder().token("t").build();
        server.expect(requestTo(BASE + "/getGroup"))
                .andExpect(header("Authorization", "Bearer t"))
                .andRespond(withSuccess("{}", APPLICATION_JSON));

        Map<String, Object> result = client.customPost("/getGroup", null, bare);
        assertThat(result).isNotNull();
        server.verify();
    }

    @Test
    void shouldUseCodebuildUrlForGetProjectList() {
        IpdServiceConfig cfg = new IpdServiceConfig();
        cfg.getCodebuild().setBaseUrl("http://codebuild.local");
        RestTemplate rt = new RestTemplate();
        MockRestServiceServer srv = MockRestServiceServer.bindTo(rt).build();
        IpdAccessClient cli = new IpdAccessClient(cfg, rt);

        srv.expect(requestTo("http://codebuild.local/v1/domain/project/getProjectList?pageSize=20&pageNo=1"))
                .andRespond(withSuccess("{\"items\":[]}", APPLICATION_JSON));

        Map<String, Object> result = cli.codebuildGet("/v1/domain/project/getProjectList?pageSize=20&pageNo=1", CTX);
        assertThat(result).containsEntry("items", java.util.Collections.emptyList());
        srv.verify();
    }
}