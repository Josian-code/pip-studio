package com.pip.studio.module.content.model.dto;

import com.pip.studio.module.billing.model.dto.CreationBudgetPolicyDTO;
import com.pip.studio.module.billing.model.dto.QuotaBudgetSnapshotDTO;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;

/** 单图受控编辑的受限投影源；不直接返回冻结正文或模型步骤。 */
public record ContentImageEditPreparationDTO(CommandRefDTO command, ContentImageEditInputSnapshotDTO frozen,
        CreationBudgetPolicyDTO policy, JobRefDTO job, QuotaBudgetSnapshotDTO quota,
        ContentImageEditCandidateDTO candidate, Long generatedAssetId) {
    @Override
    public String toString() {
        return "ContentImageEditPreparationDTO[inputId=" + frozen.inputId() + "]";
    }
}
