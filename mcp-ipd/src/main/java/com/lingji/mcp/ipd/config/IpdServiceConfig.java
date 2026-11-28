package com.lingji.mcp.ipd.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * IPD 下游 Access Service 地址配置。
 *
 * <p>可通过环境变量 {@code IPD_SERVICE_URL} 覆盖。</p>
 */
@Configuration
@ConfigurationProperties(prefix = "mcp.ipd.service")
public class IpdServiceConfig {

    /** 下游 Access Service 基础地址 */
    private String baseUrl = "http://localhost:8080";

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }
}
