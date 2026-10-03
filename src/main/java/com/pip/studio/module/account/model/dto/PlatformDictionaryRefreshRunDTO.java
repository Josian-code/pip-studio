package com.pip.studio.module.account.model.dto;

import java.time.LocalDateTime;

/** 平台动态字典刷新结果；不返回第三方原始响应或秘密。 */
public record PlatformDictionaryRefreshRunDTO(
        Long id,
        String requestId,
        String platformKey,
        String sceneKey,
        String dictionaryKey,
        String source,
        Long previousSnapshotId,
        Long newSnapshotId,
        String status,
        String errorCode,
        String errorMessage,
        LocalDateTime startedAt,
        LocalDateTime finishedAt,
        Long version
) {
}
