package com.pip.studio.module.external.ai.model.dto;

import com.pip.studio.common.code.Code;

/** 一次调用的原图字节及观测；失败也需要保存/核对证据，不能视为免费或自动重发。 */
public record ManagedImageCallResultDTO(byte[] imageBytes, ManagedImageCallEvidenceDTO evidence, Code failure) {
    public ManagedImageCallResultDTO {
        imageBytes = imageBytes == null ? null : imageBytes.clone();
    }

    @Override
    public byte[] imageBytes() {
        return imageBytes == null ? null : imageBytes.clone();
    }

    @Override
    public String toString() {
        return "ManagedImageCallResultDTO[failure=" + (failure == null ? "none" : failure.name()) + "]";
    }
}
