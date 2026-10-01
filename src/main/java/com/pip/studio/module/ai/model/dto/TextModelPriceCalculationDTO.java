package com.pip.studio.module.ai.model.dto;

import com.pip.studio.common.enums.ModelMeteringReasonEnum;
import java.math.BigDecimal;

/**
 * 纯核算结果，不拥有扣费副作用；未知时金额和数量必须为空，不能用零替代。
 *
 * @param reason 核算结论
 * @param quotaUnits 按冻结价格计算的实际额度，仅 calculable 非空
 * @param quantity 供应商报告且关系校验通过的总 token 数，仅 calculable 非空
 */
public record TextModelPriceCalculationDTO(ModelMeteringReasonEnum reason, BigDecimal quotaUnits, BigDecimal quantity) {
}
