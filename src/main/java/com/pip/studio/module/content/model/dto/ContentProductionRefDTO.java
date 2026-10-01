package com.pip.studio.module.content.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 冻结生产契约身份，不引用可变 Bean 名称或当前默认实现。 */
public record ContentProductionRefDTO(
        @Schema(description = "稳定生产器键") String producerKey,
        @Schema(description = "精确生产契约版本") int contractVersion) { }
