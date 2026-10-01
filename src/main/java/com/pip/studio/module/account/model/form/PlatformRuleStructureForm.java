package com.pip.studio.module.account.model.form;

import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** 纯结构检查不需要伪造写入原因或目标 CAS。 */
public record PlatformRuleStructureForm(
        @NotNull @Schema(description = "待检查的有限规则规格") PlatformRuleSpecDTO spec
) {}
