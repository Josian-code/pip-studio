package com.pip.studio.module.account.model.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 原参数保存确认的无秘密摘要，用于刷新恢复与重新审阅。 */
public record AccountParametersConfirmationDTO(Long commandId, Long workspaceId, Long accountId, String status,
        LocalDateTime confirmationExpiresAt, String methodKey, String methodName, Map<String, String> values,
        List<PlatformConnectionConfigSpecDTO.FieldDTO> fields) {}
