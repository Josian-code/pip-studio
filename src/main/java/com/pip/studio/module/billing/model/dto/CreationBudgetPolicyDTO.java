package com.pip.studio.module.billing.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** 由业务 Owner 计算并放入确认的额度上限，不是可接受任意金额的 HTTP Form。 */
public record CreationBudgetPolicyDTO(
        @NotNull @Positive @Schema(description = "预算策略格式版本，当前只接受 1") Integer schemaVersion,
        @NotNull @Positive @Schema(description = "明确空间内 creationQuota 钱包 ID") Long walletId,
        @NotNull @DecimalMin("0.0001") @Digits(integer = 14, fraction = 4)
        @Schema(description = "本次创作获确认的最大额度，quotaUnit；不是人民币或供应商账单") BigDecimal maximumUnits,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "冻结输入及模型/价格策略共同摘要，不含凭据") String scopeHash) {
    /** 当前预算策略格式版本，不与模型或供应商版本混用。 */
    private static final int SCHEMA_VERSION = 1;
    /** numeric(18,4) 的小数位数。 */
    private static final int AMOUNT_SCALE = 4;
    /** numeric(18,4) 的总有效精度。 */
    private static final int AMOUNT_PRECISION = 18;
    /** 冻结输入和策略的 SHA-256 文本格式。 */
    private static final String SCOPE_HASH_PATTERN = "[a-f0-9]{64}";

    /** 值对象在非 HTTP 调用中也保持同样边界；不允许构造未定义的价格或额度。 */
    public CreationBudgetPolicyDTO {
        if (!Integer.valueOf(SCHEMA_VERSION).equals(schemaVersion) || walletId == null || walletId <= 0
                || maximumUnits == null || maximumUnits.signum() <= 0 || maximumUnits.scale() > AMOUNT_SCALE
                || (long) maximumUnits.precision() - maximumUnits.scale() > AMOUNT_PRECISION - AMOUNT_SCALE
                || scopeHash == null || !scopeHash.matches(SCOPE_HASH_PATTERN)) {
            throw new IllegalArgumentException("创作预算策略参数不合法");
        }
        try {
            maximumUnits = maximumUnits.setScale(AMOUNT_SCALE, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("创作额度最多四位小数");
        }
        if (maximumUnits.precision() > AMOUNT_PRECISION) {
            throw new IllegalArgumentException("创作额度超出存储范围");
        }
    }
}
