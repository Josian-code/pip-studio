package com.pip.studio.module.account.model.form;

/** 受控投递观察的共用输入；具体草稿/投稿表单分别声明接口校验。 */
public interface PlatformControlledReceiptRequest {
    String requestId();
    Long workspaceId();
    Long attemptId();
    Long testGrantId();
    String sceneKey();
    Long ruleBundleId();
    Long expectedSceneVersion();
    Long expectedRuleVersion();
    String expectedRuleHash();
    String reason();
}
