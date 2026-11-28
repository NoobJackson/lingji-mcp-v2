package com.lingji.mcp.common.auth;

import com.lingji.mcp.common.context.McpRequestContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;
import java.util.UUID;

/**
 * 从 HTTP Header 提取认证与租户信息，构建 {@link McpRequestContext}。
 *
 * <p>缺少 {@code Authorization} 时直接返回 401。上下文同时写入 request attribute
 * （{@link #CTX_ATTRIBUTE}）与 ThreadLocal，后者供不持有 request 的传统工具类通过
 * {@link #getCurrentContext()} 读取，并在请求结束时清理。</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class McpAuthContextFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(McpAuthContextFilter.class);

    public static final String CTX_ATTRIBUTE = "MCP_REQUEST_CONTEXT";

    private static final String AUTHORIZATION_HEADER = "Authorization";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String USER_ID_HEADER = "X-User-Id";
    private static final String TENANT_ID_HEADER = "X-Tenant-Id";
    private static final String TRACE_ID_HEADER = "X-Trace-Id";

    private static final ThreadLocal<McpRequestContext> CTX_HOLDER = new ThreadLocal<>();

    /**
     * 返回当前线程绑定的请求上下文；不在请求处理链中时返回 {@code null}。
     */
    public static McpRequestContext getCurrentContext() {
        return CTX_HOLDER.get();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {

        String authHeader = request.getHeader(AUTHORIZATION_HEADER);

        if (authHeader == null || authHeader.isBlank()) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"code\":401,\"message\":\"缺少认证信息，请在 Authorization header 中提供有效的 token\"}");
            return;
        }

        String token = authHeader.startsWith(BEARER_PREFIX) ? authHeader.substring(BEARER_PREFIX.length()) : authHeader;
        String traceId = Optional.ofNullable(request.getHeader(TRACE_ID_HEADER))
                .filter(s -> !s.isBlank())
                .orElse(UUID.randomUUID().toString());

        McpRequestContext ctx = McpRequestContext.builder()
                .userId(request.getHeader(USER_ID_HEADER))
                .tenantId(request.getHeader(TENANT_ID_HEADER))
                .token(token)
                .traceId(traceId)
                .build();

        request.setAttribute(CTX_ATTRIBUTE, ctx);
        CTX_HOLDER.set(ctx);

        log.debug("MCP context built: userId={}, tenantId={}, traceId={}",
                ctx.userId(), ctx.tenantId(), ctx.traceId());

        try {
            filterChain.doFilter(request, response);
        } finally {
            CTX_HOLDER.remove();
        }
    }
}
