package com.lingji.mcp.ipd.client;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lingji.mcp.common.context.McpRequestContext;
import com.lingji.mcp.common.exception.McpBusinessException;
import com.lingji.mcp.ipd.config.IpdServiceConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

import java.util.Map;

/**
 * 下游 Access Service 统一 HTTP 客户端。
 *
 * <p>参考老工程 {@code AdapterApiClient} 的调用模式：每次请求从
 * {@link McpRequestContext} 注入用户凭证头（Bearer Token / UserId / TenantId / TraceId），
 * 返回 {@code Map<String, Object>}（Jackson 反序列化）。</p>
 *
 * <p>下游 API 路径与老工程保持一致，例如 {@code /addProject}、{@code /deleteProject}、
 * {@code /project/info/detail/get}、{@code /projectAPI/queryProjectUsers} 等。</p>
 */
@Component
public class IpdAccessClient {

    private static final Logger log = LoggerFactory.getLogger(IpdAccessClient.class);

    /**
     * 忽略 Jackson 注解的 ObjectMapper，序列化时使用 Java 字段名（camelCase），
     * 与老工程的 CAMEL_CASE_MAPPER 一致，用于转发 payload 到下游服务。
     */
    private static final ObjectMapper CAMEL_CASE_MAPPER = new ObjectMapper()
            .configure(MapperFeature.USE_ANNOTATIONS, false)
            .setSerializationInclusion(JsonInclude.Include.NON_NULL);

    private final RestTemplate restTemplate;
    private final IpdServiceConfig config;

    @Autowired
    public IpdAccessClient(IpdServiceConfig config) {
        this.restTemplate = new RestTemplate();
        // 设置超时防止下游不可用时无限等待
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(30000);
        this.restTemplate.setRequestFactory(factory);
        this.config = config;
    }

    IpdAccessClient(IpdServiceConfig config, RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
        this.config = config;
    }

    // ── custom access service ──
    public Map<String, Object> customGet(String path, McpRequestContext ctx) {
        return exchange(config.getCustom().getBaseUrl(), config.getCustom().getPathPrefix() + path, HttpMethod.GET, null, ctx);
    }
    public Map<String, Object> customPost(String path, Object body, McpRequestContext ctx) {
        return exchange(config.getCustom().getBaseUrl(), config.getCustom().getPathPrefix() + path, HttpMethod.POST, body, ctx);
    }

    // ── codearts access service ──
    public Map<String, Object> codeartsGet(String path, McpRequestContext ctx) {
        return exchange(config.getCodearts().getBaseUrl(), config.getCodearts().getPathPrefix() + path, HttpMethod.GET, null, ctx);
    }
    public Map<String, Object> codeartsPost(String path, Object body, McpRequestContext ctx) {
        return exchange(config.getCodearts().getBaseUrl(), config.getCodearts().getPathPrefix() + path, HttpMethod.POST, body, ctx);
    }

    // ── codebuild access service ──
    public Map<String, Object> codebuildGet(String path, McpRequestContext ctx) {
        return exchange(config.getCodebuild().getBaseUrl(), config.getCodebuild().getPathPrefix() + path, HttpMethod.GET, null, ctx);
    }
    public Map<String, Object> codebuildPost(String path, Object body, McpRequestContext ctx) {
        return exchange(config.getCodebuild().getBaseUrl(), config.getCodebuild().getPathPrefix() + path, HttpMethod.POST, body, ctx);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Map<String, Object> exchange(String baseUrl, String path, HttpMethod method, Object body, McpRequestContext ctx) {
        String url = baseUrl + path;
        try {
            HttpHeaders headers = buildHeaders(ctx);
            ResponseEntity<Map> resp = restTemplate.exchange(
                    url, method, new HttpEntity<>(body, headers), Map.class);
            return resp.getBody();
        } catch (RestClientException ex) {
            log.error("下游 IPD 服务调用失败: {} {}", method, url, ex);
            throw new McpBusinessException(502, "下游 IPD 服务调用失败，请稍后重试或联系管理员");
        }
    }

    /**
     * 将 payload 转为 camelCase 的 Map（忽略 null 字段），用于 POST 请求体。
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> toCamelCaseMap(Object payload) {
        return CAMEL_CASE_MAPPER.convertValue(payload, Map.class);
    }

    private HttpHeaders buildHeaders(McpRequestContext ctx) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (ctx != null) {
            if (ctx.token() != null) {
                headers.set("token", ctx.token());
                headers.set(HttpHeaders.AUTHORIZATION, "Bearer " + ctx.token());
            }
            if (ctx.userId() != null) {
                headers.set("X-User-Id", ctx.userId());
                headers.set("userid", ctx.userId());
                headers.set("X-Operator", ctx.userId());
            }
            if (ctx.tenantId() != null) {
                headers.set("X-Tenant-Id", ctx.tenantId());
            }
            if (ctx.tenantCode() != null) {
                headers.set("tenantcode", ctx.tenantCode());
            }
            if (ctx.appStageTenantId() != null) {
                headers.set("appstagetenantid", ctx.appStageTenantId());
                headers.set("appStageTenantId", ctx.appStageTenantId());
            }
            if (ctx.traceId() != null) {
                headers.set("X-Trace-Id", ctx.traceId());
            }
        }
        return headers;
    }
}
