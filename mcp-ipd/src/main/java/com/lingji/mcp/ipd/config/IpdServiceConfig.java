package com.lingji.mcp.ipd.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * IPD 下游 Access Service 地址配置。
 *
 * <p>老工程 IPD 操作分散在 custom / codearts / codebuild 三个 Access Service，
 * 新工程保持同样的拆分。测试环境通过 K8s Service 名访问。</p>
 */
@Configuration
@ConfigurationProperties(prefix = "access")
public class IpdServiceConfig {

    /** custom-access-service（项目 CRUD、成员 CRUD、组织架构） */
    private ServiceEndpoint custom = new ServiceEndpoint();
    /** codearts-access-service（项目详情、状态列表、成员查询） */
    private ServiceEndpoint codearts = new ServiceEndpoint();
    /** codebuild-access-service（项目列表） */
    private ServiceEndpoint codebuild = new ServiceEndpoint();

    public String getCustomBaseUrl() { return custom.getBaseUrl(); }
    public String getCodeartsBaseUrl() { return codearts.getBaseUrl(); }
    public String getCodebuildBaseUrl() { return codebuild.getBaseUrl(); }

    public ServiceEndpoint getCustom() { return custom; }
    public ServiceEndpoint getCodearts() { return codearts; }
    public ServiceEndpoint getCodebuild() { return codebuild; }
    public void setCustom(ServiceEndpoint custom) { this.custom = custom; }
    public void setCodearts(ServiceEndpoint codearts) { this.codearts = codearts; }
    public void setCodebuild(ServiceEndpoint codebuild) { this.codebuild = codebuild; }

    public static class ServiceEndpoint {
        private String baseUrl = "http://localhost:8080";
        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
    }
}