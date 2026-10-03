package com.pip.studio.module.external.ai.model.dto;

import com.pip.studio.common.enums.ModelCallObservationStatusEnum;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** 有界响应的本地观测；哈希证明读取的字节，不证明供应商账单或生成成功。 */
public record ManagedImageCallEvidenceDTO(
        @NotNull ModelCallObservationStatusEnum callStatus,
        @Pattern(regexp = "[a-f0-9]{64}") String responseHash,
        @Pattern(regexp = "[a-f0-9]{64}") String imageHash,
        @Positive Integer imageBytes,
        boolean completeResponseObserved) {
    @Override
    public String toString() {
        return "ManagedImageCallEvidenceDTO[callStatus=" + callStatus + ", complete=" + completeResponseObserved + "]";
    }
}
