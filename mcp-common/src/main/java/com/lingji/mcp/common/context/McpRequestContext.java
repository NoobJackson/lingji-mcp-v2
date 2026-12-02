package com.lingji.mcp.common.context;

import lombok.Builder;

/**
 * 单次 MCP 请求的上下文，由 {@code McpAuthContextFilter} 从 HTTP Header 构建。
 *
 * <p>不会出现在 {@code @Tool} 方法签名中；工具类通过
 * {@code McpAuthContextFilter.getCurrentContext()} 获取。</p>
 */
@Builder
public record McpRequestContext(
        String userId,
        String tenantId,
        String tenantCode,
        String appStageTenantId,
        String codeartsUserId,
        String iamTokenUser,
        String token,
        String traceId
) {
}
