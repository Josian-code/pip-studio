package com.pip.studio.module.account.model.dto;

import java.util.Objects;

/** 平台场景样式模板跨层引用。 */
public record PlatformStyleTemplateDTO(Long id, String platformKey, String sceneKey, String contentType,
        String templateKey, Integer templateVersion, String schemaJson, String previewJson, String adapterKey,
        Integer minAdapterVersion, Integer maxAdapterVersion, String status, Long version) {
    /** 判断模板是否兼容当前适配器版本。 */
    public boolean supports(String key, int adapterVersion) {
        return Objects.equals(adapterKey, key) && adapterVersion >= minAdapterVersion
                && adapterVersion <= maxAdapterVersion && "active".equals(status);
    }
}
