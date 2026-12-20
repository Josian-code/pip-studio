package com.pip.studio.module.execution.model.dto;

/** 服务端授权的单轮纯文本调用，不包含路径、启动参数、终端命令和平台密钥。 */
public record AssistantWorkerDTO(String requestId, String provider, String prompt, String receipt, int timeoutSeconds) {
    @Override public String toString() { return "AssistantWorkerDTO[redacted]"; }
}
