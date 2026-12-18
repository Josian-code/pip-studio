package com.pip.studio.module.execution.model.dto;

import lombok.Data;

/** 批量恢复及其单渠道任务的实时汇总，独立于产物列表分页。 */
@Data
public class JobBatchRecoveryProgressDTO {
    private Long jobId;
    private Boolean active;
    private Integer total;
    private Integer queued;
    private Integer running;
    private Integer recovered;
    private Integer failed;
    private Integer skipped;
}
