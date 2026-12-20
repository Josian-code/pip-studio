package com.pip.studio.module.execution.model.vo;

/** 仅在发起配对时返回一次性挑战和到期时间，单位毫秒。 */
public record AssistantPairVO(String deviceId, String code, Long expiresAt) {}
