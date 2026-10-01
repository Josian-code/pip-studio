package com.pip.studio.module.ai.model.dto;

import com.pip.studio.common.code.Code;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;

/** 单图产物与独立账本状态；调用成功不等于内容作品已采用或账单已经核对。 */
public record ManagedImageStepResultDTO(ImmutableImageRefDTO image, Code failure,
        ModelStepMeteringResultDTO metering) {
    @Override
    public String toString() {
        return "ManagedImageStepResultDTO[failure=" + (failure == null ? "none" : failure.name()) + "]";
    }
}
