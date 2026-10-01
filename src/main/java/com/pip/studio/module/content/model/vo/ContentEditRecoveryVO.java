package com.pip.studio.module.content.model.vo;

/** 原请求暂未观察到时不创建新收费意图。 */
public record ContentEditRecoveryVO(boolean observed, ContentEditVO edit) {
}
