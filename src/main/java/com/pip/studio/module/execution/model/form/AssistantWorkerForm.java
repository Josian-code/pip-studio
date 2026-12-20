package com.pip.studio.module.execution.model.form;

import com.pip.studio.module.execution.model.dto.AssistantDeviceDTO.Agent;
import java.util.List;

/**
 * 连接器协议。注册时带一次性配对码和别名，之后以设备凭据鉴权。
 * 心跳只上传用户允许的检测摘要。完成时只接收原领取的纯文本或预定义失败类别。
 */
public record AssistantWorkerForm(String action, String code, String name, List<Agent> agents, Long refreshAt,
                                  String requestId, String receipt, String text, String failure) {
    @Override public String toString() { return "AssistantWorkerForm[redacted]"; }
}
