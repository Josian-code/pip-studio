package com.pip.studio.module.ai.model.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** 托管图片按请求类型登记内部单张额度；失败或回执不明不能据此判为免费。 */
public record ImageModelPriceSpecDTO(
        @NotNull @Min(1) @Max(2)
        @Schema(description = "版本 1 只支持无参考图生成；版本 2 另登记参考图编辑价格") Integer schemaVersion,
        @NotNull @DecimalMin("0.0001") @Digits(integer = 14, fraction = 4)
        @JsonFormat(shape = JsonFormat.Shape.STRING)
        @Schema(description = "纯文本生图的单次上限及成功图片内部 quotaUnit，不是供应商货币单价")
        BigDecimal quotaUnitsPerImage,
        @DecimalMin("0.0001") @Digits(integer = 14, fraction = 4)
        @JsonFormat(shape = JsonFormat.Shape.STRING) @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "版本 2 必填：含参考图编辑的单次上限及成功图片内部 quotaUnit")
        BigDecimal referenceQuotaUnitsPerImage) {
    /** 与额度钱包 numeric(18,4) 的小数精度一致。 */
    private static final int QUOTA_SCALE = 4;
    /** 与额度钱包 numeric(18,4) 的整数精度一致。 */
    private static final int QUOTA_INTEGER_DIGITS = 14;

    public ImageModelPriceSpecDTO {
        if (schemaVersion != null && (schemaVersion == 1 && referenceQuotaUnitsPerImage != null
                || schemaVersion == 2 && referenceQuotaUnitsPerImage == null)) {
            throw new IllegalArgumentException("参考图编辑额度与价格版本不一致");
        }
        quotaUnitsPerImage = normalize(quotaUnitsPerImage);
        referenceQuotaUnitsPerImage = normalize(referenceQuotaUnitsPerImage);
    }

    private static BigDecimal normalize(BigDecimal value) {
        if (value == null) return null;
        if (value.signum() <= 0 || value.scale() > QUOTA_SCALE
                || (long) value.precision() - value.scale() > QUOTA_INTEGER_DIGITS) {
            throw new IllegalArgumentException("图片额度价格范围不合法");
        }
        return value.setScale(QUOTA_SCALE, RoundingMode.UNNECESSARY);
    }
}
