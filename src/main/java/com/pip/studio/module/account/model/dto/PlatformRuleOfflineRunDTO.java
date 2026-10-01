package com.pip.studio.module.account.model.dto;

import java.time.LocalDateTime;

/** 可按原请求恢复的脱敏离线验证事实；不携带合成样例原文。 */
public record PlatformRuleOfflineRunDTO(
        Long id, String requestId, String sceneKey, String adapterKey,
        PlatformRuleOfflineCheckDTO result, LocalDateTime createTime
) {}
