package com.pip.studio.module.agent.model.vo;

import com.pip.studio.module.execution.model.dto.AssistantDeviceDTO;
import java.util.List;

/** 实际可见的本人设备，以及平台模型来源和连接器是否部署。 */
public record AssistantProvidersVO(boolean installed, String platformModel, String platformSource, List<AssistantDeviceDTO> devices) {}
