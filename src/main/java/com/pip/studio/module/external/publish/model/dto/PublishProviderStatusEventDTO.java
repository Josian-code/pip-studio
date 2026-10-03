package com.pip.studio.module.external.publish.model.dto;

import com.pip.studio.common.enums.PublishProviderStatusEnum;
import java.time.LocalDateTime;

/** 协议客户端已验签/核实的审核事件；业务 Owner 还需核对原受理与租户目标。 */
public record PublishProviderStatusEventDTO(
        Long workspaceId, Long attemptId, Long platformAccountId, String platformKey,
        String adapterKey, String externalRefId, String providerEventId, Long providerSequence,
        PublishProviderStatusEnum status, LocalDateTime occurredAtUtc, String source
) {}
