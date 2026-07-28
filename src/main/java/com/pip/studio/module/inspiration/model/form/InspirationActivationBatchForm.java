package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 首次批量激活请求。大批量订阅使用同一计划 ID 分批提交。
 */
@Data
@Schema(name = "InspirationActivationBatchForm", description = "首次批量激活请求")
public class InspirationActivationBatchForm {

    @Schema(description = "激活计划 ID；首批可留空，由服务端生成，后续分批复用")
    private String activationPlanId;

    @Schema(description = "本批渠道，单次最多 200 个")
    private List<InspirationActivationTargetForm> targets;
}
