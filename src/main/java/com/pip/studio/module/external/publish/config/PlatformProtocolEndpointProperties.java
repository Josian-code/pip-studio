package com.pip.studio.module.external.publish.config;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 平台协议的受控部署目标；没有秘密、请求模板或平台开放开关。 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "pip.platform-protocol")
public class PlatformProtocolEndpointProperties {
    /** profileKey 到显式部署配置；没有默认地址，不由用户配置包写入。 */
    @JsonIgnore
    private Map<String, Endpoint> endpoints = new LinkedHashMap<>();

    @Getter
    @Setter
    public static class Endpoint {
        /** 必须与配置 Map 键一致的稳定 profile 标识。 */
        private String profileKey;
        /** 已部署协议族，不允许配置鉴权或执行代码。 */
        private String protocolKey;
        /** 本目标支持的精确协议契约版本。 */
        private int contractVersion;
        /** 受控 HTTPS 基础地址，只在 external 内部解析和使用。 */
        @JsonIgnore private String baseUri;
        /** 固定协议允许使用的规范路径前缀，不是请求模板。 */
        private List<String> allowedPathPrefixes = List.of();
        /** 当前部署控制；停用立即阻断调用，不参与不可变身份摘要。 */
        private boolean enabled;

        @Override
        public String toString() { return "PlatformProtocolEndpoint[redacted]"; }
    }
}
