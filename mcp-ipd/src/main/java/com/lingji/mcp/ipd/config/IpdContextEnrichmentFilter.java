package com.lingji.mcp.ipd.config;

import com.lingji.mcp.common.auth.McpAuthContextFilter;
import com.lingji.mcp.common.context.McpRequestContext;
import com.lingji.mcp.ipd.service.IpdContextEnricher;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 在认证过滤器之后补全用户/租户上下文。
 *
 * <p>{@link McpAuthContextFilter} 只负责从 Header/JWT 拿到 userId 和 token；
 * 本过滤器再按旧工程逻辑查 t_user / t_tenant / eff_tenant_info，补全
 * tenantId、tenantCode、appStageTenantId、codeartsUserId、iamTokenUser。</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class IpdContextEnrichmentFilter extends OncePerRequestFilter {

    private final IpdContextEnricher enricher;

    public IpdContextEnrichmentFilter(IpdContextEnricher enricher) {
        this.enricher = enricher;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {

        Object attribute = request.getAttribute(McpAuthContextFilter.CTX_ATTRIBUTE);
        if (attribute instanceof McpRequestContext ctx) {
            McpRequestContext enriched = enricher.enrich(ctx);
            request.setAttribute(McpAuthContextFilter.CTX_ATTRIBUTE, enriched);
            McpAuthContextFilter.setCurrentContext(enriched);
        }

        try {
            filterChain.doFilter(request, response);
        } finally {
            McpAuthContextFilter.clearCurrentContext();
        }
    }
}
