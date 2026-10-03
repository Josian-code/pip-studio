package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 平台场景媒体策略维护参数；所有尺寸和时长均带明确单位。 */
public record PlatformMediaPolicySaveForm(
        @NotBlank @Size(max = 128) String sceneKey,
        Long ruleBundleId,
        @NotBlank @Size(max = 64) String role,
        @NotBlank @Size(max = 4096) String mimeTypesJson,
        @Size(max = 4096) String containerTypesJson,
        @Size(max = 4096) String codecsJson,
        @PositiveOrZero Integer minCount,
        @PositiveOrZero Integer maxCount,
        @PositiveOrZero Long maxBytes,
        @PositiveOrZero Integer minWidthPx,
        @PositiveOrZero Integer maxWidthPx,
        @PositiveOrZero Integer minHeightPx,
        @PositiveOrZero Integer maxHeightPx,
        @PositiveOrZero Long minDurationMs,
        @PositiveOrZero Long maxDurationMs,
        @PositiveOrZero Integer minBitrateKbps,
        @PositiveOrZero Integer maxBitrateKbps,
        @NotBlank @Size(max = 64) String acquisitionMode,
        @Size(max = 8192) String processingPolicyJson,
        @Size(max = 8192) String rightsPolicyJson,
        @NotBlank @Size(max = 32) String status,
        Long policyId,
        Long expectedVersion,
        @NotBlank @Size(max = 500) String reason
) {
}
