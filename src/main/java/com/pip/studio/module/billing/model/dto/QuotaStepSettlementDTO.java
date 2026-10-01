package com.pip.studio.module.billing.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** AI Owner 依据真实结果与冻结价格计算的用量，不接受浏览器自报免费或收费成功。 */
public record QuotaStepSettlementDTO(
        @NotNull @DecimalMin("0") @Digits(integer = 14, fraction = 4)
        @Schema(description = "按冻结策略核实的实际额度；明确不收费才能为零") BigDecimal actualUnits,
        @NotNull @DecimalMin("0") @Digits(integer = 14, fraction = 4)
        @Schema(description = "核实的计量数量") BigDecimal quantity,
        @NotBlank @Size(max = 64) @Schema(description = "计量单位，如 token/image；由冻结策略决定") String unit,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "供应商回执或可核实账单证据摘要，不能用错误文字冒充") String evidenceHash) {
}
