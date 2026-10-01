package com.pip.studio.module.content.model.dto;

import com.pip.studio.module.billing.model.dto.CreationBudgetPolicyDTO;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import io.swagger.v3.oas.annotations.media.Schema;

/** 原公共 Owner 校验后传入的执行事实，不携带回调、Service 或事务。 */
public record ContentProductionExecutionContextDTO(
        @Schema(description = "真实执行空间与操作者") WorkspaceRequestContext context,
        @Schema(description = "原有效租约") JobExecutionLeaseDTO lease,
        @Schema(description = "原确认 Command") CommandRefDTO command,
        @Schema(description = "原不可变请求") CreativeGenerationRequestDTO request,
        @Schema(description = "已校验原输入版本") CreativeBriefVersionDTO version,
        @Schema(description = "原独立预算策略") CreationBudgetPolicyDTO budgetPolicy) {
    @Override public String toString() { return "ContentProductionExecutionContextDTO[jobId=" + lease.jobId() + "]"; }
}
