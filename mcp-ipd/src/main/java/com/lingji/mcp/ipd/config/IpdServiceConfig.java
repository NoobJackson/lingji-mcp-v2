package com.lingji.mcp.ipd.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * IPD 下游 Access Service 地址配置。
 *
 * <p>通过 {@code path-prefix} 适配不同部署环境：
 * - 本地 SDP：走公网 NGINX，前缀如 {@code /custom-service/openapi/customDesk}
 * - 测试/生产集群：走 K8s 内网直连，前缀留空
 */
@Configuration
@ConfigurationProperties(prefix = "access")
public class IpdServiceConfig {

    private ServiceEndpoint custom = new ServiceEndpoint();
    private ServiceEndpoint codearts = new ServiceEndpoint();
    private ServiceEndpoint codebuild = new ServiceEndpoint();

    public ServiceEndpoint getCustom() { return custom; }
    public ServiceEndpoint getCodearts() { return codearts; }
    public ServiceEndpoint getCodebuild() { return codebuild; }
    public void setCustom(ServiceEndpoint custom) { this.custom = custom; }
    public void setCodearts(ServiceEndpoint codearts) { this.codearts = codearts; }
    public void setCodebuild(ServiceEndpoint codebuild) { this.codebuild = codebuild; }

    public static class ServiceEndpoint {
        private String baseUrl = "http://localhost:8080";
        private String pathPrefix = "";

        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public String getPathPrefix() { return pathPrefix; }
        public void setPathPrefix(String pathPrefix) { this.pathPrefix = pathPrefix; }
    }
}