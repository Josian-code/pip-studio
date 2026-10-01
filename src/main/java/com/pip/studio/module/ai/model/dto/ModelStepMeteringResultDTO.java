package com.pip.studio.module.ai.model.dto;

import com.pip.studio.common.enums.ModelMeteringReasonEnum;
import com.pip.studio.module.billing.model.dto.QuotaStepSnapshotDTO;

/**
 * AI 核算与账本步骤的组合结果；即使可核算也可能超额待核对，不能只看 reason 判断扣费成功。
 *
 * @param reason 价格核算结论
 * @param step 已持久化的步骤事实，含 settled/unknown/reconciliationRequired 等状态
 */
public record ModelStepMeteringResultDTO(ModelMeteringReasonEnum reason, QuotaStepSnapshotDTO step) {
}
