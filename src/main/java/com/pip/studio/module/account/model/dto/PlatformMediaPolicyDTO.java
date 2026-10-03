package com.pip.studio.module.account.model.dto;

/** 平台场景媒体策略跨层引用。 */
public record PlatformMediaPolicyDTO(Long id, String sceneKey, Long ruleBundleId, String role, String mimeTypesJson,
        String containerTypesJson, String codecsJson, Integer minCount, Integer maxCount, Long maxBytes,
        Integer minWidthPx, Integer maxWidthPx, Integer minHeightPx, Integer maxHeightPx,
        Long minDurationMs, Long maxDurationMs, Integer minBitrateKbps, Integer maxBitrateKbps,
        String acquisitionMode, String processingPolicyJson, String rightsPolicyJson, String status, Long version) {
}
