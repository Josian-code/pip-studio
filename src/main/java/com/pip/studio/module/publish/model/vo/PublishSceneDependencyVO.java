package com.pip.studio.module.publish.model.vo;

import com.pip.studio.common.enums.PublishCapabilityReasonEnum;
import com.pip.studio.module.publish.model.dto.PublishSceneDependencyDTO;

import java.util.List;

/** 后台场景依赖诊断 HTTP 契约。 */
public record PublishSceneDependencyVO(
        String sceneKey,
        String platformKey,
        String ruleBundleId,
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
        List<ReasonVO> blockers) {

    public static PublishSceneDependencyVO from(PublishSceneDependencyDTO value) {
        return new PublishSceneDependencyVO(value.sceneKey(), value.platformKey(),
                value.ruleBundleId() == null ? null : value.ruleBundleId().toString(),
                value.ruleVersionNo(), value.ruleHash(), value.adapterKey(), value.adapterVersion(),
                value.platformIdentitySupported(), value.workerReady(), value.preparationIntegrated(),
                value.submissionIntegrated(), value.applicationRequired(), value.applicationAvailable(),
                value.resourcesAvailable(), value.blockers().stream().map(ReasonVO::from).toList());
    }

    public record ReasonVO(String code, String message) {
        private static ReasonVO from(PublishCapabilityReasonEnum value) {
            return new ReasonVO(value.getValue(), value.getDesc());
        }
    }
}
