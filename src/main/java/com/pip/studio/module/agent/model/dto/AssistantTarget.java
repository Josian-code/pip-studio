package com.pip.studio.module.agent.model.dto;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;

import java.util.Set;

/** 用户明确选择的执行器和设备。平台目标无需设备，本机标识只允许配对记录 ID。 */
public record AssistantTarget(String provider, @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) Long deviceId) {
    /** 平台默认，复用空间策略。 */
    public static final AssistantTarget PLATFORM = new AssistantTarget("agentscope", null);
    /** 与连接器的内核标识一一对应，不接受外部命令或路径。 */
    public static final Set<String> LOCAL = Set.of("codex", "claude", "deepseek");

    public AssistantTarget {
        if (!("agentscope".equals(provider) && deviceId == null)
                && (provider == null || !LOCAL.contains(provider) || deviceId == null || deviceId <= 0)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "请选择有效的助手和电脑");
        }
    }

    /** 是否需要本机执行。 */
    public boolean local() {
        return deviceId != null;
    }
}
