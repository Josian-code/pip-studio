package com.pip.studio.module.ai.model.dto;

import com.pip.studio.common.code.Code;

/**
 * 单步文本结果与独立计量结论；生成失败也可能有费用，生成有文本也可能用量未知。
 *
 * @param invocation 文本及原观测，Owner 保存作品前仍需业务验收及 Job fencing
 * @param failure 固定协议失败码，空表示有文本；length 等停止原因仍需由创作流程处理
 * @param metering 持久化账本状态，不意味着作品或 Job 已完成
 */
public record ManagedTextStepResultDTO(TextModelInvocationDTO invocation, Code failure, ModelStepMeteringResultDTO metering) {
    @Override
    public String toString() {
        return "ManagedTextStepResultDTO[failure=" + (failure == null ? "none" : failure.name()) + "]";
    }
}
