package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 解析后条件的字段标识，用于解释来源，不作为可执行表达式。 */
@Getter
@RequiredArgsConstructor
public enum CreativeRequirementFieldEnum {
    POSITIONING("positioning", "表达定位"),
    AUDIENCE("audience", "受众"),
    DOMAIN("domain", "领域"),
    LANGUAGE_TAG("languageTag", "语言"),
    WRITING_PERSONA("writingPersona", "写作人格"),
    WRITING_STYLE("writingStyle", "写作风格"),
    VISUAL_STYLE("visualStyle", "视觉风格"),
    TONE("tone", "语气"),
    NOTES("notes", "补充要求"),
    TOPICS("topics", "主题方向"),
    AVOID_TERMS("avoidTerms", "禁用表达"),
    MUST_PRESERVE("mustPreserve", "必须保留"),
    WIDTH_PX("widthPx", "宽度"),
    HEIGHT_PX("heightPx", "高度"),
    IMAGE_COUNT("imageCount", "图片数量"),
    TARGET_WORDS("targetWords", "建议正文字数"),
    PARAGRAPH_COUNT("paragraphCount", "建议段落数"),
    CONTENT_DEFAULTS("contentDefaults", "本次采用的创作默认"),
    MEDIA_PREFERENCES("mediaPreferences", "本次采用的媒介偏好");

    /** 稳定字段名。 */
    @JsonValue private final String value;
    /** 中文字段说明。 */
    private final String desc;
}
