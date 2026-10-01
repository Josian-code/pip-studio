package com.pip.studio.module.publish.model.vo;

/** 按原请求恢复人工核对意图；未观察到不等于证明原请求未创建。 */
public record PublishManualReconciliationRecoveryVO(
        boolean observed, PublishManualReconciliationConfirmationVO confirmation) {
}
