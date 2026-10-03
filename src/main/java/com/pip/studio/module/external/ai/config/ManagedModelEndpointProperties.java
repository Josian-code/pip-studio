package com.pip.studio.module.external.ai.config;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.pip.studio.common.enums.ModelConnectionProtocolEnum;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 托管模型端点与秘密的部署绑定；路由选择、模型、规格和业务开关不放在此处。
 * 无默认端点或密钥，不复制到 Workspace Profile，不在接口/日志输出此对象。
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "pip-studio.managed-model")
public class ManagedModelEndpointProperties {
    /** 稳定端点引用到部署绑定；由环境外置配置提供，不接受普通用户输入。 */
    @JsonIgnore
    private Map<String, Endpoint> endpoints = new LinkedHashMap<>();

    /** 秘密与固定目标绑定，避免数据库策略把系统密钥发送到任意地址。 */
    @Getter
    @Setter
    public static class Endpoint {
        /** 当前已实现的外部调用协议。 */
        private ModelConnectionProtocolEnum protocol;
        /** HTTPS Base URL，不含用户信息、查询参数或 fragment。 */
        private String baseUrl = "";
        /** API Key 仅部署注入，不参与摘要或序列化。 */
        @JsonIgnore private String apiKey = "";
        /** 需要双密钥的协议使用；不支持以数据库策略覆盖。 */
        @JsonIgnore private String apiSecret = "";
    }
}
