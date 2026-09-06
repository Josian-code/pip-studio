package com.pip.studio.module.inspiration.model.form;

import lombok.Data;

/** Personal subscription settings, never channel governance or platform ownership. */
@Data
public class InspirationSubscriptionSettingsForm {
    private String customTitle;
    private String category;
    private Boolean isPrivate;
    private Boolean hideFromTimeline;

    public void validateSettings() {
        if (customTitle != null && customTitle.trim().length() > 255
                || category != null && category.trim().length() > 1024) {
            throw new com.pip.studio.common.exception.BusinessException(
                    com.pip.studio.common.code.Code.PARAM_VERIFY_FAILED, "订阅名称最多 255 字，目录路径最多 1024 字");
        }
    }
}
