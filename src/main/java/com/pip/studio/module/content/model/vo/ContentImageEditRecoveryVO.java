package com.pip.studio.module.content.model.vo;

/** 原键只读核对；observed=false不证明原请求失败，也不授权换键重发。 */
public record ContentImageEditRecoveryVO(boolean observed, ContentImageEditVO edit) {
}
