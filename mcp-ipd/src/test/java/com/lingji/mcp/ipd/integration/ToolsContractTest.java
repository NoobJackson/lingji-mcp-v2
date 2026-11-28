package com.lingji.mcp.ipd.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * MCP 工具对外契约测试：通过真实的 MCP JSON-RPC 传输（stateless 协议，{@code POST /mcp}）拉取
 * {@code tools/list}，验证工具数量、命名规范、inputSchema 的 {@code additionalProperties} 约束，
 * 以及 schema 不泄漏内部上下文参数。
 *
 * <p>应用默认使用 SSE 传输（{@code GET /sse} + {@code POST /mcp/message}），本测试覆盖为
 * {@code stateless} 传输，使每个 JSON-RPC 请求自包含，便于用 MockMvc 直接断言响应。</p>
 */
@SpringBootTest(properties = "spring.ai.mcp.server.protocol=stateless")
@AutoConfigureMockMvc
class ToolsContractTest {

    /** stateless 传输的 JSON-RPC 端点。 */
    private static final String MCP_ENDPOINT = "/mcp";

    /** MCP 传输要求 Accept 同时包含 application/json 与 text/event-stream。 */
    private static final String TOOLS_LIST_REQUEST =
            "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\",\"params\":{}}";

    /** 不应出现在任何工具 inputSchema 中的内部上下文参数（精确匹配，业务字段 userId/userIds 不受影响）。 */
    private static final List<String> FORBIDDEN_SCHEMA_KEYS =
            List.of("ctx", "userToken", "token", "userid");

    /** camelCase 命名：小写字母开头，仅含字母与数字。 */
    private static final Pattern CAMEL_CASE = Pattern.compile("^[a-z][a-zA-Z0-9]*$");

    /** 允许的动词前缀。 */
    private static final List<String> VERB_PREFIXES =
            List.of("list", "get", "create", "update", "delete", "add", "remove");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    /** 本次请求返回的工具节点列表，避免每个用例重复发起请求。 */
    private JsonNode tools;

    @BeforeEach
    void fetchToolsList() throws Exception {
        MvcResult result = mockMvc.perform(post(MCP_ENDPOINT)
                        .header("Authorization", "Bearer test-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                        .content(TOOLS_LIST_REQUEST))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jsonrpc").value("2.0"))
                .andExpect(jsonPath("$.result.tools", hasSize(22)))
                .andReturn();

        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsByteArray());
        tools = root.path("result").path("tools");
    }

    @Test
    void shouldReturn22Tools() {
        assertThat(tools).hasSize(22);
    }

    @Test
    void shouldHaveValidCamelCaseNames() {
        List<String> names = toolNames();
        assertThat(names).hasSize(22);
        assertThat(names).allSatisfy(name -> {
            assertThat(name).matches(CAMEL_CASE);
            assertThat(VERB_PREFIXES).anyMatch(name::startsWith);
        });
    }

    @Test
    void shouldHaveAdditionalPropertiesFalse() {
        assertThat(tools).isNotEmpty();
        for (JsonNode tool : tools) {
            String name = tool.path("name").asText();
            JsonNode schema = tool.path("inputSchema");
            assertThat(schema.has("additionalProperties"))
                    .as("tool '%s' inputSchema must declare additionalProperties", name)
                    .isTrue();
            assertThat(schema.path("additionalProperties").asBoolean())
                    .as("tool '%s' inputSchema.additionalProperties must be false", name)
                    .isFalse();
        }
    }

    @Test
    void shouldNotExposeCtxInSchema() {
        assertThat(tools).isNotEmpty();
        for (JsonNode tool : tools) {
            String name = tool.path("name").asText();
            List<String> exposedPropertyNames = new ArrayList<>();
            collectPropertyNames(tool.path("inputSchema"), exposedPropertyNames);

            assertThat(exposedPropertyNames)
                    .as("tool '%s' inputSchema must not expose internal context parameters", name)
                    .noneMatch(FORBIDDEN_SCHEMA_KEYS::contains);
        }
    }

    private List<String> toolNames() {
        List<String> names = new ArrayList<>();
        tools.forEach(tool -> names.add(tool.path("name").asText()));
        return names;
    }

    /**
     * 递归收集 JSON 中所有 {@code properties} 对象的字段名，覆盖顶层与嵌套 schema
     * （如 payload 对象、数组 items 等）。
     */
    private static void collectPropertyNames(JsonNode node, List<String> acc) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return;
        }
        if (node.isObject()) {
            JsonNode properties = node.get("properties");
            if (properties != null && properties.isObject()) {
                properties.fieldNames().forEachRemaining(acc::add);
            }
            Iterator<JsonNode> children = node.elements();
            while (children.hasNext()) {
                collectPropertyNames(children.next(), acc);
            }
        } else if (node.isArray()) {
            node.forEach(child -> collectPropertyNames(child, acc));
        }
    }
}
