package com.pip.studio.module.publish.model.dto;

import com.pip.studio.common.enums.PublishCapabilityReasonEnum;

import java.util.List;

/**
 * 后台场景依赖诊断；只读汇总代码、资源和应用依赖，不读取租户正文或凭据。
 */
public record PublishSceneDependencyDTO(
        String sceneKey,
        String platformKey,
        Long ruleBundleId,
        Integer ruleVersionNo,
        String ruleHash,
        String adapterKey,
        Integer adapterVersion,
        boolean platformIdentitySupported,
        boolean workerReady,
        boolean preparationIntegrated,
        boolean submissionIntegrated,
        boolean applicationRequired,
        boolean applicationAvailable,
        boolean resourcesAvailable,
        List<PublishCapabilityReasonEnum> blockers) {

    public PublishSceneDependencyDTO {
        blockers = blockers == null ? List.of() : blockers.stream().distinct().toList();
    }
}
