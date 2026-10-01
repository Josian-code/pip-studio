package com.pip.studio.module.content.model.dto;

import com.pip.studio.module.billing.model.dto.CreationBudgetPolicyDTO;
import com.pip.studio.module.billing.model.dto.QuotaBudgetSnapshotDTO;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;

/** 分析准备内部快照；HTTP 后续只能投影 ID、报价和状态，不能直接返回原 Command。 */
public record CreativeReplicaAnalysisPreparationDTO(CommandRefDTO command, Long inputId,
        String inputHash, Long briefId, Long briefVersion, Long sourceSnapshotId, String sourceSnapshotHash,
        CreationBudgetPolicyDTO policy, JobRefDTO job, QuotaBudgetSnapshotDTO quota,
        Long candidateId, CreativeReplicaAnalysisCandidateDTO candidate) {
}
