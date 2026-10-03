package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 历史结果的人工作业结论，不冒充供应商认证或公开发布证明。 */
@Getter
@RequiredArgsConstructor
public enum LegacyPublishOutcomeEnum {
    UNKNOWN_LEGACY("unknownLegacy", "结果仍无法核实"),
    DRAFT_SAVED("draftSaved", "已人工核对平台草稿"),
    PUBLICATION_REPORTED("publicationReported", "用户报告已公开"),
    NO_EFFECT_CONFIRMED("noEffectConfirmed", "已核对原包从未投递");

    @JsonValue private final String value;
    private final String desc;
}
