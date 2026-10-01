package com.pip.studio.module.account.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/** 只读结构校验结果，无规则状态或提交资格副作用。 */
public record PlatformRuleStructureVO(
        @Schema(description = "已校验的规则结构版本") int schemaVersion,
        @Schema(description = "本次规范化规则 SHA-256") String ruleHash
) {}
