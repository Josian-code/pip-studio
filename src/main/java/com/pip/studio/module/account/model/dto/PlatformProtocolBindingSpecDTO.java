package com.pip.studio.module.account.model.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

/** 规则内的无秘密协议引用；部署端点由 external 解析，不能配置任意 URL 或脚本。 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PlatformProtocolBindingSpecDTO(
        @Schema(description = "绑定规格版本，当前为 1") int schemaVersion,
        @Schema(description = "已经部署的可复用协议稳定键") String protocolKey,
        @Schema(description = "精确协议契约版本，必须被连接与发布实现同时支持") int protocolContractVersion,
        @Schema(description = "受控部署端点配置键，不是地址或密钥") String endpointProfileKey,
        @Schema(description = "可选的平台接入应用稳定键；为空时沿用固定/历史协议兼容路径") String applicationKey
) {
    /** 保留历史配置包四字段构造，不向旧规则摘要注入 null 字段。 */
    public PlatformProtocolBindingSpecDTO(int schemaVersion, String protocolKey,
            int protocolContractVersion, String endpointProfileKey) {
        this(schemaVersion, protocolKey, protocolContractVersion, endpointProfileKey, null);
    }
}
