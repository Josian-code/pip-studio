package com.pip.studio.module.execution.model.form;

/** 已登录网页的工作空间、设备与人工核对码。 */
public record AssistantDeviceForm(Long workspaceId, Long deviceId, String verification) {}
