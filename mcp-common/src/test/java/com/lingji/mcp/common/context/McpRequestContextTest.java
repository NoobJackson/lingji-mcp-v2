package com.lingji.mcp.common.context;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class McpRequestContextTest {

    @Test
    void shouldCreateContextWithAllFields() {
        McpRequestContext ctx = McpRequestContext.builder()
                .userId("user123").tenantId("tenant456")
                .token("bearer-token-xxx").traceId("trace-789").build();

        assertEquals("user123", ctx.userId());
        assertEquals("tenant456", ctx.tenantId());
        assertEquals("bearer-token-xxx", ctx.token());
        assertEquals("trace-789", ctx.traceId());
        assertNull(ctx.tenantCode());
    }
}
