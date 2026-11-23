package com.pip.studio.module.content.model.dto;

import com.pip.studio.module.billing.model.dto.CreationBudgetPolicyDTO;
import com.pip.studio.module.billing.model.dto.QuotaBudgetSnapshotDTO;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.dto.WorkspaceCreationPolicyDTO;

/** 独立编辑确认内部快照；不能把冻结原文或模型输入直接投影为 HTTP。 */
public record ContentEditPreparationDTO(CommandRefDTO command, Long inputId, String inputHash,
        Long contentItemId, Long baseBodyId, Long baseItemVersion, Long baseBodyVersion, String baseBodyHash,
        CreationBudgetPolicyDTO policy, JobRefDTO job,
        QuotaBudgetSnapshotDTO quota, ContentEditCandidateDTO candidate, WorkspaceCreationPolicyDTO workspacePolicy) {
    public ContentEditPreparationDTO(CommandRefDTO command, Long inputId, String inputHash,
            Long contentItemId, Long baseBodyId, Long baseItemVersion, Long baseBodyVersion, String baseBodyHash,
            CreationBudgetPolicyDTO policy, JobRefDTO job, QuotaBudgetSnapshotDTO quota, ContentEditCandidateDTO candidate) {
        this(command, inputId, inputHash, contentItemId, baseBodyId, baseItemVersion, baseBodyVersion, baseBodyHash,
                policy, job, quota, candidate, null);
    }
}
