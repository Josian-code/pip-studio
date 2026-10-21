package com.pip.studio.module.content.model.dto;

/** 发布记录使用的原冻结创作分类，不返回正文、Prompt 或画像。 */
public record ContentCreationOriginDTO(Long contentBodyId, Long contentItemId, String creationMode, String creationMethod) { }
