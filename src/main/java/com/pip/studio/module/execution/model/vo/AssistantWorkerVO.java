package com.pip.studio.module.execution.model.vo;

import com.pip.studio.module.execution.model.dto.AssistantWorkerDTO;

/** 双端核对提示、设备状态、复检请求时间与唯一领取结果。 */
public record AssistantWorkerVO(String state, String deviceId, String workspaceId, String verification,
                                Long refreshAt, AssistantWorkerDTO task) {}
