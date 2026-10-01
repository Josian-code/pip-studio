package com.pip.studio.module.ai.model.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * 随托管模型策略冻结的内部额度价格，不是供应商货币账单或最新市场报价。
 * 修改价格须新建模型策略；推理/预测等输出子项包含在输出总量中，不重复收费。
 */
public record TextModelPriceSpecDTO(
        @NotNull @Min(1) @Max(1)
        @Schema(description = "计价格式版本，目前仅 1：OpenAI 非流式文本 token 计量") Integer schemaVersion,
        @NotNull @DecimalMin("0") @Digits(integer = 12, fraction = 8)
        @JsonFormat(shape = JsonFormat.Shape.STRING)
        @Schema(description = "每百万普通输入 token 的 quotaUnit，不是货币") BigDecimal inputUnitsPerMillion,
        @DecimalMin("0") @Digits(integer = 12, fraction = 8)
        @JsonFormat(shape = JsonFormat.Shape.STRING)
        @Schema(description = "每百万缓存输入 token 的 quotaUnit；空表示不区分缓存，非空则必须有缓存计数")
        BigDecimal cachedInputUnitsPerMillion,
        @NotNull @DecimalMin("0") @Digits(integer = 12, fraction = 8)
        @JsonFormat(shape = JsonFormat.Shape.STRING)
        @Schema(description = "每百万输出 token 的 quotaUnit，含推理/预测等子项") BigDecimal outputUnitsPerMillion,
        @NotNull @DecimalMin("0.0001") @Digits(integer = 14, fraction = 4)
        @JsonFormat(shape = JsonFormat.Shape.STRING)
        @Schema(description = "单步骤需确认的额度上限；不是供应商的硬性扣费上限") BigDecimal maximumQuotaUnits,
        @NotNull @Size(min = 1, max = 16)
        @Schema(description = "允许核算的精确响应型号；别名需逐个登记，不做前缀或模糊匹配")
        List<@Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9._:/-]{0,254}") String> responseModels) {

    /** 单价最多八位小数，入库规范化后参与不可变摘要。 */
    private static final int RATE_SCALE = 8;
    /** 内部额度与账本一致，四位小数。 */
    private static final int QUOTA_SCALE = 4;
    /** 单价整数位上限，先于 setScale 检查，避免极端指数扩大内存。 */
    private static final int RATE_INTEGER_DIGITS = 12;
    /** 额度整数位上限，与 numeric(18,4) 一致。 */
    private static final int QUOTA_INTEGER_DIGITS = 14;

    public TextModelPriceSpecDTO {
        inputUnitsPerMillion = canonical(inputUnitsPerMillion, RATE_SCALE);
        cachedInputUnitsPerMillion = canonical(cachedInputUnitsPerMillion, RATE_SCALE);
        outputUnitsPerMillion = canonical(outputUnitsPerMillion, RATE_SCALE);
        maximumQuotaUnits = canonical(maximumQuotaUnits, QUOTA_SCALE);
        responseModels = responseModels == null ? null : List.copyOf(responseModels);
    }

    private static BigDecimal canonical(BigDecimal value, int scale) {
        if (value == null) {
            return null;
        }
        int integerDigits = scale == RATE_SCALE ? RATE_INTEGER_DIGITS : QUOTA_INTEGER_DIGITS;
        if (value.signum() < 0 || value.scale() > scale || (long) value.precision() - value.scale() > integerDigits) {
            throw new IllegalArgumentException("模型价格范围不合法");
        }
        try {
            return value.setScale(scale, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("模型价格精度不合法");
        }
    }
}
