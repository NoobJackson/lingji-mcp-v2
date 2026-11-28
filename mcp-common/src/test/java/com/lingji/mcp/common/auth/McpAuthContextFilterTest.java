package com.lingji.mcp.common.auth;

import com.lingji.mcp.common.context.McpRequestContext;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpAuthContextFilterTest {

    private static final String PATH = "/mcp";

    private final McpAuthContextFilter filter = new McpAuthContextFilter();

    @Test
    void shouldReturn401WhenNoAuthHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", PATH);
        MockHttpServletResponse response = new MockHttpServletResponse();

        AtomicReference<Boolean> chainInvoked = new AtomicReference<>(false);
        filter.doFilter(request, response, (req, res) -> chainInvoked.set(true));

        assertEquals(401, response.getStatus());
        assertTrue(response.getContentType().startsWith("application/json"));
        assertTrue(response.getContentAsString().contains("401"));
        assertFalse(chainInvoked.get(), "认证失败时不应继续执行过滤器链");
        assertNull(filter.getCurrentContext());
    }

    @Test
    void shouldSetContextAttributeWithValidHeaders() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", PATH);
        request.addHeader("Authorization", "Bearer token-abc");
        request.addHeader("X-User-Id", "user-1");
        request.addHeader("X-Tenant-Id", "tenant-1");
        request.addHeader("X-Trace-Id", "trace-1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        AtomicReference<Object> attribute = new AtomicReference<>();
        AtomicReference<McpRequestContext> threadLocalCtx = new AtomicReference<>();

        FilterChain chain = (req, res) -> {
            attribute.set(req.getAttribute(McpAuthContextFilter.CTX_ATTRIBUTE));
            threadLocalCtx.set(McpAuthContextFilter.getCurrentContext());
        };
        filter.doFilter(request, response, chain);

        Object raw = attribute.get();
        assertTrue(raw instanceof McpRequestContext, "request attribute 应为 McpRequestContext");
        McpRequestContext attributeCtx = (McpRequestContext) raw;
        assertEquals("user-1", attributeCtx.userId());
        assertEquals("tenant-1", attributeCtx.tenantId());
        assertEquals("trace-1", attributeCtx.traceId());
        assertEquals("token-abc", attributeCtx.token());
        assertNotNull(threadLocalCtx.get());
        assertEquals(attributeCtx, threadLocalCtx.get());
        assertNull(filter.getCurrentContext(), "请求结束后 ThreadLocal 应被清理");
    }

    @Test
    void shouldUseAuthorizationHeaderAsToken() throws Exception {
        MockHttpServletRequest bare = new MockHttpServletRequest("POST", PATH);
        bare.addHeader("Authorization", "raw-token");
        AtomicReference<String> bareToken = new AtomicReference<>();
        filter.doFilter(bare, new MockHttpServletResponse(),
                (req, res) -> bareToken.set(McpAuthContextFilter.getCurrentContext().token()));
        assertEquals("raw-token", bareToken.get());

        MockHttpServletRequest bearer = new MockHttpServletRequest("POST", PATH);
        bearer.addHeader("Authorization", "Bearer stripped-token");
        AtomicReference<String> bearerToken = new AtomicReference<>();
        filter.doFilter(bearer, new MockHttpServletResponse(),
                (req, res) -> bearerToken.set(McpAuthContextFilter.getCurrentContext().token()));
        assertEquals("stripped-token", bearerToken.get(), "Bearer 前缀应被剥离");
    }

    @Test
    void shouldGenerateTraceIdWhenMissing() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", PATH);
        request.addHeader("Authorization", "Bearer token-abc");
        AtomicReference<String> traceId = new AtomicReference<>();

        filter.doFilter(request, new MockHttpServletResponse(),
                (req, res) -> traceId.set(McpAuthContextFilter.getCurrentContext().traceId()));

        assertNotNull(traceId.get());
        assertFalse(traceId.get().isBlank(), "缺失 X-Trace-Id 时应生成非空 traceId");
        assertTrue(traceId.get().matches("[0-9a-fA-F-]{36}"), "生成的 traceId 应为 UUID: " + traceId.get());
    }
}
