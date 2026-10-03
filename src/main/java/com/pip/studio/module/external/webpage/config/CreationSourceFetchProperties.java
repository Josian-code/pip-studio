package com.pip.studio.module.external.webpage.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/** 创作公开网页读取的网络预算；不接受用户提供代理、Cookie 或请求头。 */
@Getter
@Setter
@Validated
@Component
@ConfigurationProperties(prefix = "pip-studio.creation-source-fetch")
public class CreationSourceFetchProperties {
    /** 一条 URL 含全部重定向的网络截止时间，单位秒。 */
    @Min(1) @Max(30)
    private int timeoutSeconds = 20;
    /** 单跳 DNS 查询最大等待，单位毫秒；不使用可能无限等待的系统 DNS 兜底。 */
    @Min(100) @Max(5000)
    private int dnsTimeoutMillis = 2000;
}
