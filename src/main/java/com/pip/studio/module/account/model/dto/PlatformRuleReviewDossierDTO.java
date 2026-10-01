package com.pip.studio.module.account.model.dto;

import java.util.List;

/** 审核中规则的原 CAS 证据索引；不表示材料真实、验证完成或可激活。 */
public record PlatformRuleReviewDossierDTO(
        PlatformRuleTransitionDTO transition, String currentRuleStatus, Long currentRuleVersion,
        Long currentSceneVersion, boolean sourceReviewLinked, boolean currentSnapshotMatches,
        List<PlatformIntegrationOpinionCountDTO> originalMaterialOpinions
) {}
