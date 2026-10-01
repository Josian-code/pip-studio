package com.pip.studio.module.inspiration.model.dto;

import java.util.List;

/** 一个来源对应的真实账号建议；发布资格需在准备和提交时复核。 */
public record CreationAccountSuggestionDTO(Long accountId, String platformKey, String platformName,
        String accountName, String audienceSummary, List<String> contentTypes, List<String> reasons,
        List<String> attentionReasons) {
}
