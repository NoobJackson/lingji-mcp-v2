package com.lingji.mcp.ipd.service;

import com.lingji.mcp.common.context.McpRequestContext;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 用户/租户上下文补全。
 *
 * <p>旧工程在调用下游前会按 token 里的 userId 查 t_user / t_tenant，补全：
 * 账号型 userId、tenantId、tenantCode、appStageTenantId、codeartsUserId、iamTokenUser。
 * 本类把这段逻辑收敛到 mcp-ipd，工具层仍然只从 {@link McpRequestContext} 取上下文。</p>
 *
 * <p>未配置 {@code mcp.context.db.url} 时自动关闭，不影响单元测试和本地无库启动。</p>
 */
@Component
public class IpdContextEnricher {

    private static final Logger log = LoggerFactory.getLogger(IpdContextEnricher.class);

    private static final String SQL_MOBILE = """
            SELECT mobile FROM t_user
            WHERE user_id = ? AND is_delete = 0
            LIMIT 1
            """;

    private static final String SQL_ACCOUNT_USER_ID = """
            SELECT user_id FROM t_user
            WHERE status = '1' AND is_delete = 0 AND is_valid = 1 AND mobile = ?
            ORDER BY id DESC
            LIMIT 1
            """;

    private static final String SQL_TENANT = """
            SELECT u.user_id             AS userId,
                   u.tenant_code         AS tenantCode,
                   t.tenant_id           AS tenantId,
                   t.app_stage_tenant_id AS appStageTenantId,
                   u.codearts_user_id    AS codeartsUserId
            FROM t_user u
            JOIN t_tenant t ON t.tenant_code = u.tenant_code
            WHERE u.user_id = ? AND u.is_delete = 0
            LIMIT 1
            """;

    private static final String SQL_IAM_TOKEN_USER = """
            SELECT iam_token_user FROM eff_tenant_info
            WHERE tenant_code = ? AND delete_flag = 0
            LIMIT 1
            """;

    @Value("${mcp.context.db.url:}")
    private String dbUrl;

    @Value("${mcp.context.db.username:}")
    private String dbUsername;

    @Value("${mcp.context.db.password:}")
    private String dbPassword;

    @Value("${mcp.context.db.pool-size:5}")
    private int poolSize;

    @Value("${mcp.context.cache-ttl-seconds:300}")
    private long cacheTtlSeconds;

    private HikariDataSource dataSource;
    private JdbcTemplate jdbcTemplate;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    @PostConstruct
    void init() {
        if (dbUrl == null || dbUrl.isBlank()) {
            log.info("[MCP-CTX] mcp.context.db.url 未配置，用户上下文补全已关闭");
            return;
        }
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(dbUrl);
        config.setUsername(dbUsername);
        config.setPassword(dbPassword);
        config.setMaximumPoolSize(Math.max(1, poolSize));
        config.setConnectionTimeout(5_000);
        config.setValidationTimeout(3_000);
        config.setMaxLifetime(180_000);
        config.setIdleTimeout(60_000);
        config.setKeepaliveTime(60_000);
        config.setPoolName("mcp-ipd-context");
        dataSource = new HikariDataSource(config);
        jdbcTemplate = new JdbcTemplate(dataSource);
        log.info("[MCP-CTX] 用户上下文补全已启用, poolSize={}", poolSize);
    }

    @PreDestroy
    void close() {
        if (dataSource != null) {
            dataSource.close();
        }
    }

    /**
     * 补全上下文；查不到或未启用时返回原上下文，不阻断主流程。
     */
    public McpRequestContext enrich(McpRequestContext ctx) {
        if (jdbcTemplate == null || ctx == null || isBlank(ctx.userId())) {
            return ctx;
        }

        String cacheKey = !isBlank(ctx.token()) ? ctx.token() : ctx.userId();
        CacheEntry cached = cache.get(cacheKey);
        if (cached != null && cached.expiresAt() > System.currentTimeMillis()) {
            return cached.context();
        }

        try {
            String mobile = queryString(SQL_MOBILE, ctx.userId());
            if (isBlank(mobile)) {
                log.warn("[MCP-CTX] 未找到用户 mobile, userId={}", ctx.userId());
                return ctx;
            }

            String accountUserId = queryString(SQL_ACCOUNT_USER_ID, mobile);
            if (isBlank(accountUserId)) {
                accountUserId = ctx.userId();
            }

            TenantRow row = queryTenant(accountUserId);
            if (row == null) {
                log.warn("[MCP-CTX] 未找到用户租户信息, userId={}", accountUserId);
                return ctx;
            }

            String iamTokenUser = queryString(SQL_IAM_TOKEN_USER, row.tenantCode());
            McpRequestContext enriched = McpRequestContext.builder()
                    .userId(row.userId())
                    .tenantId(row.tenantId())
                    .tenantCode(row.tenantCode())
                    .appStageTenantId(row.appStageTenantId())
                    .codeartsUserId(row.codeartsUserId())
                    .iamTokenUser(iamTokenUser)
                    .token(ctx.token())
                    .traceId(ctx.traceId())
                    .build();

            cache.put(cacheKey, new CacheEntry(enriched, System.currentTimeMillis() + cacheTtlSeconds * 1000));
            log.debug("[MCP-CTX] 上下文补全成功: userId={}, tenantCode={}, tenantId={}, appStageTenantId={}, codeartsUserId={}, iamTokenUser={}",
                    enriched.userId(), enriched.tenantCode(), enriched.tenantId(),
                    enriched.appStageTenantId(), enriched.codeartsUserId(), enriched.iamTokenUser());
            return enriched;
        } catch (Exception e) {
            log.warn("[MCP-CTX] 用户上下文补全失败, userId={}: {}", ctx.userId(), e.getMessage());
            return ctx;
        }
    }

    private String queryString(String sql, Object... args) {
        if (isBlank((String) (args.length > 0 ? args[0] : null))) {
            return null;
        }
        try {
            return jdbcTemplate.queryForObject(sql, String.class, args);
        } catch (EmptyResultDataAccessException e) {
            return null;
        }
    }

    private TenantRow queryTenant(String userId) {
        try {
            return jdbcTemplate.queryForObject(SQL_TENANT, (rs, rowNum) -> new TenantRow(
                    rs.getString("userId"),
                    rs.getString("tenantCode"),
                    rs.getString("tenantId"),
                    rs.getString("appStageTenantId"),
                    rs.getString("codeartsUserId")
            ), userId);
        } catch (EmptyResultDataAccessException e) {
            return null;
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private record TenantRow(String userId,
                             String tenantCode,
                             String tenantId,
                             String appStageTenantId,
                             String codeartsUserId) {
    }

    private record CacheEntry(McpRequestContext context, long expiresAt) {
    }
}
