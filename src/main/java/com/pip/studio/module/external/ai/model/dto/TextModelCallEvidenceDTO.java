package com.pip.studio.module.external.ai.model.dto;

import com.pip.studio.common.enums.ModelCallObservationStatusEnum;
import com.pip.studio.common.enums.ModelUsageEvidenceStatusEnum;
import com.pip.studio.common.enums.ModelUsageMetricEnum;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.Map;

/**
 * 单次客户端观察的无正文、无密钥证据；缺项不补零，也不从 SDK 生成的 UUID 推断供应商身份。
 *
 * @param format 证据提取格式版本，不是计价策略
 * @param callStatus 客户端订阅结果，不代表供应商受理或收费结果
 * @param usageStatus 计数完整度；reported 仍需终止证据、价格策略和执行许可才能用于核对
 * @param providerResponseId 响应体原始响应 ID；不是 HTTP 请求 ID 或账单请求 ID，缺失为 null
 * @param responseModel 响应体报告的模型，缺失为 null，不使用请求型号补齐
 * @param finishReason 响应体报告的停止原因，缺失为 null
 * @param finishObserved 是否观察到非空停止原因；不等于已见 SSE DONE 或供应商账单终态
 * @param completeResponseObserved 是否来自完整非流式 chat.completion 响应；流式和旧观测缺省为 false
 * @param units 已实际报告的 token 计数；缺失键表示未知，禁止转成零，子项不可重复累加
 */
public record TextModelCallEvidenceDTO(
        @NotNull @Pattern(regexp = "[a-z][a-z0-9-]{0,63}") String format,
        @NotNull ModelCallObservationStatusEnum callStatus,
        @NotNull ModelUsageEvidenceStatusEnum usageStatus,
        @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:/-]{0,254}") String providerResponseId,
        @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:/-]{0,254}") String responseModel,
        @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:/-]{0,254}") String finishReason,
        boolean finishObserved,
        boolean completeResponseObserved,
        @NotNull @Size(max = 9) Map<@NotNull ModelUsageMetricEnum, @NotNull @PositiveOrZero Long> units
) {
    public TextModelCallEvidenceDTO {
        units = units == null ? Map.of() : Map.copyOf(units);
    }
}
