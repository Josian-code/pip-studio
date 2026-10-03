package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformMediaPolicyDTO;

/** 平台场景媒体策略 HTTP 响应。 */
public record PlatformMediaPolicyVO(String id, String sceneKey, String ruleBundleId, String role,
        String mimeTypesJson, String containerTypesJson, String codecsJson, Integer minCount, Integer maxCount,
        Long maxBytes, Integer minWidthPx, Integer maxWidthPx, Integer minHeightPx, Integer maxHeightPx,
        Long minDurationMs, Long maxDurationMs, Integer minBitrateKbps, Integer maxBitrateKbps,
        String acquisitionMode, String processingPolicyJson, String rightsPolicyJson, String status, String version) {
    public static PlatformMediaPolicyVO from(PlatformMediaPolicyDTO value) {
        return new PlatformMediaPolicyVO(String.valueOf(value.id()), value.sceneKey(),
                value.ruleBundleId() == null ? null : String.valueOf(value.ruleBundleId()), value.role(),
                value.mimeTypesJson(), value.containerTypesJson(), value.codecsJson(), value.minCount(),
                value.maxCount(), value.maxBytes(), value.minWidthPx(), value.maxWidthPx(), value.minHeightPx(),
                value.maxHeightPx(), value.minDurationMs(), value.maxDurationMs(), value.minBitrateKbps(),
                value.maxBitrateKbps(), value.acquisitionMode(), value.processingPolicyJson(),
                value.rightsPolicyJson(), value.status(),
                value.version() == null ? null : String.valueOf(value.version()));
    }
}
