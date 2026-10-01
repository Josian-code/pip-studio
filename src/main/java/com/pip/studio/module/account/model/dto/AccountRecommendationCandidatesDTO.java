package com.pip.studio.module.account.model.dto;

import java.util.List;

/** 账号 Owner 的只读有界召回；截断不表示其他账号不合适，不携带凭据或执行资格。 */
public record AccountRecommendationCandidatesDTO(List<PlatformAccountSummaryDTO> records, boolean truncated) {
    public AccountRecommendationCandidatesDTO {
        records = List.copyOf(records);
    }
}
