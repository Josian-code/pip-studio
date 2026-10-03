package com.pip.studio.module.external.publish.model.dto;

/** 无秘密部署描述；不返回原地址、路径配置或账号凭据。 */
public record PlatformProtocolEndpointDescriptorDTO(String profileKey, String protocolKey, int contractVersion,
        String endpointProfileHash, boolean enabled) {}
