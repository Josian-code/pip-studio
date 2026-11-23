package com.pip.studio.module.content.model.dto;

import com.pip.studio.module.billing.model.dto.CreationBudgetPolicyDTO;
import com.pip.studio.module.billing.model.dto.QuotaBudgetSnapshotDTO;
import com.pip.studio.module.billing.model.dto.QuotaImageStepRecordDTO;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.dto.WorkspaceCreationPolicyDTO;
import java.util.List;

/** 生成意图、原输入、任务和独立预算的业务组合；HTTP 必须经过白名单 VO 投影。 */
public record CreativeGenerationSnapshotDTO(CommandRefDTO command, CreativeGenerationRequestDTO request,
        CreativeBriefVersionDTO inputVersion, CreationBudgetPolicyDTO policy, JobRefDTO job, QuotaBudgetSnapshotDTO quota,
        CreativeGenerationOutcomeDTO outcome, List<QuotaImageStepRecordDTO> imageSteps, WorkspaceCreationPolicyDTO workspacePolicy) {
}
