package com.pip.studio.module.ai.model.dto;

import java.math.BigDecimal;

/**
 * 单步本地报价，不是执行许可或供应商货币账单，也不替代内容 Owner 的不可变输入存储。
 *
 * @param inputHash 原样提示词、模型/价格引用、参数及协议语义的 SHA-256
 * @param maximumQuotaUnits 单步需确认额度，须纳入整次创作预算
 */
public record ManagedTextStepQuoteDTO(String inputHash, BigDecimal maximumQuotaUnits) {
}
