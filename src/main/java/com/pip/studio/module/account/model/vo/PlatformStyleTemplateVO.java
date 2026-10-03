package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformStyleTemplateDTO;

/** 平台场景样式模板 HTTP 响应。 */
public record PlatformStyleTemplateVO(String id, String platformKey, String sceneKey, String contentType,
        String templateKey, Integer templateVersion, String schemaJson, String previewJson, String adapterKey,
        Integer minAdapterVersion, Integer maxAdapterVersion, String status, String version) {
    public static PlatformStyleTemplateVO from(PlatformStyleTemplateDTO value) {
        return new PlatformStyleTemplateVO(String.valueOf(value.id()), value.platformKey(), value.sceneKey(),
                value.contentType(), value.templateKey(), value.templateVersion(), value.schemaJson(),
                value.previewJson(), value.adapterKey(), value.minAdapterVersion(), value.maxAdapterVersion(),
                value.status(), value.version() == null ? null : String.valueOf(value.version()));
    }
}
