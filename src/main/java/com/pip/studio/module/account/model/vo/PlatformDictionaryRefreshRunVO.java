package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformDictionaryRefreshRunDTO;

/** 平台动态字典刷新 HTTP 响应。 */
public record PlatformDictionaryRefreshRunVO(
        String id,
        String requestId,
        String platformKey,
        String sceneKey,
        String dictionaryKey,
        String source,
        String previousSnapshotId,
        String newSnapshotId,
        String status,
        String errorCode,
        String errorMessage,
        String startedAt,
        String finishedAt,
        String version
) {
    public static PlatformDictionaryRefreshRunVO from(PlatformDictionaryRefreshRunDTO value) {
        return new PlatformDictionaryRefreshRunVO(
                id(value.id()), value.requestId(), value.platformKey(), value.sceneKey(), value.dictionaryKey(),
                value.source(), id(value.previousSnapshotId()), id(value.newSnapshotId()), value.status(),
                value.errorCode(), value.errorMessage(), time(value.startedAt()), time(value.finishedAt()),
                id(value.version()));
    }

    private static String id(Long value) {
        return value == null ? null : String.valueOf(value);
    }

    private static String time(java.time.LocalDateTime value) {
        return value == null ? null : value.toString();
    }
}
