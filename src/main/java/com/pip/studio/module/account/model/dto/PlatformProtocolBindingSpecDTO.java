package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 规则内的无秘密协议引用；部署端点由 external 解析，不能配置任意 URL 或脚本。 */
public record PlatformProtocolBindingSpecDTO(
        @Schema(description = "绑定规格版本，当前为 1") int schemaVersion,
        @Schema(description = "已经部署的可复用协议稳定键") String protocolKey,
        @Schema(description = "精确协议契约版本，必须被连接与发布实现同时支持") int protocolContractVersion,
        @Schema(description = "受控部署端点配置键，不是地址或密钥") String endpointProfileKey
) {}
