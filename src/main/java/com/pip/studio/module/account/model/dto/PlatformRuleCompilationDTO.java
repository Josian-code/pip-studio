package com.pip.studio.module.account.model.dto;

/** 规则结构校验后的规范化快照；仅证明结构合法，不代表已联调或允许上线。 */
public record PlatformRuleCompilationDTO(
        String ruleJson,
        String ruleHash,
        PlatformRuleSpecDTO spec
) {}
