package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/** 只读原键回查；未观察到不等于先前准备一定失败。 */
public record CreativeReplicaAnalysisRecoveryVO(
        @Schema(description = "是否观察到原准备") boolean observed,
        @Schema(description = "原分析状态，未观察到为空") CreativeReplicaAnalysisVO analysis) {
}
