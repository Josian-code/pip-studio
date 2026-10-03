package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformDictionarySnapshotDTO;

/** 平台动态字典快照 HTTP 响应。 */
public record PlatformDictionarySnapshotVO(String id, String platformKey, String sceneKey, String dictionaryKey,
        String externalVersion, String source, String valuesJson, String status, String fetchedAt,
        String expiresAt, String version) {
    public static PlatformDictionarySnapshotVO from(PlatformDictionarySnapshotDTO value) {
        return new PlatformDictionarySnapshotVO(String.valueOf(value.id()), value.platformKey(), value.sceneKey(),
                value.dictionaryKey(), value.externalVersion(), value.source(), value.valuesJson(), value.status(),
                value.fetchedAt() == null ? null : value.fetchedAt().toString(),
                value.expiresAt() == null ? null : value.expiresAt().toString(),
                value.version() == null ? null : String.valueOf(value.version()));
    }
}
