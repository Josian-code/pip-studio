package com.pip.studio.module.content.model.dto;

import com.pip.studio.module.ai.model.dto.ManagedTextStepInputDTO;

import java.math.BigDecimal;

/**
 * 复刻方法分析的待冻结输入；仅供 content Owner 持久化和建立独立确认，不是执行许可。
 *
 * @param briefId 原 Brief
 * @param briefVersion 准备时的头 CAS
 * @param sourceSnapshotId 已采用的来源快照
 * @param sourceSnapshotHash 原来源证据摘要
 * @param contextHash 覆盖意图、要求、画像、来源和模型策略的上下文摘要
 * @param textInput 单次文本分析输入，包含不可信来源正文，禁止写入 Command 或日志
 * @param textInputHash 模型步骤的原样输入摘要
 * @param maximumQuotaUnits 独立分析的最高额度，尚未经用户确认
 */
public record CreativeReplicaAnalysisInputDTO(Long briefId, Long briefVersion, Long sourceSnapshotId,
        String sourceSnapshotHash, String contextHash, ManagedTextStepInputDTO textInput,
        String textInputHash, BigDecimal maximumQuotaUnits) {
    @Override
    public String toString() {
        return "CreativeReplicaAnalysisInputDTO[briefId=" + briefId + ", briefVersion=" + briefVersion + "]";
    }
}
