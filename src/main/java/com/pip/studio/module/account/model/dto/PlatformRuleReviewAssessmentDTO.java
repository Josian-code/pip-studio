package com.pip.studio.module.account.model.dto;

import jakarta.validation.constraints.Size;

/** 评审人填写的核验范围与缺口，仅为人工说明，不是系统验证结果。 */
public record PlatformRuleReviewAssessmentDTO(
        @Size(max = 500) String applicationScope,
        @Size(max = 500) String mediaBoundary,
        @Size(max = 500) String failureCases,
        @Size(max = 500) String deploymentCoverage,
        @Size(max = 1000) String openGaps
) {}
