package com.pip.studio.module.account.model.dto;

import java.time.LocalDateTime;

/** 平台动态字典快照跨层引用。 */
public record PlatformDictionarySnapshotDTO(Long id, String platformKey, String sceneKey, String dictionaryKey,
        String externalVersion, String source, String valuesJson, String status,
        LocalDateTime fetchedAt, LocalDateTime expiresAt, Long version) {
}
