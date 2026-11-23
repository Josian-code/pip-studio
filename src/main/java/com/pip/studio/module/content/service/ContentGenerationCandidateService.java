package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.JobCompletionStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.billing.model.dto.CreationBudgetPolicyDTO;
import com.pip.studio.module.billing.service.CreationQuotaService;
import com.pip.studio.module.content.model.dto.*;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 候选及原执行事实的原子收尾；不调用模型，不读取当前 Brief 或重新选择策略。 */
@Service
@RequiredArgsConstructor
public class ContentGenerationCandidateService {
    /** 原生成归因 Schema，不随生产输入版本升级。 */
    private static final int PROVENANCE_SCHEMA_VERSION = 1;
    private final ContentRevisionService revisionService;
    private final ContentDocumentService documentService;
    private final JobService jobService;
    private final CommandService commandService;
    private final CreationQuotaService quotaService;

    /**
     * 加入公共 Owner 已锁预算、复核权限/输入/基线的短事务，候选及收尾全部原子保存。
     * 无有效事务或租约时拒绝；不另建作品，不自动采用，不允许策略单独结束预算。
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void persist(WorkspaceRequestContext context, JobExecutionLeaseDTO lease, CreativeBriefVersionDTO version,
            CreativeGenerationRequestDTO request, CreationBudgetPolicyDTO policy, ContentProductionResultDTO result) {
        var job = jobService.requireExecutionLease(lease, false);
        var input = version.preparation().input();
        if (result == null || result.document() == null || !input.usesWorkspaceModel() && result.meteringStatus() == null
                || input.usesWorkspaceModel() && (result.meteringStatus() != null || policy != null)
                || result.document().contentType() != input.input().contentType()
                || result.factReferences() != null && input.source() == null) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
        documentService.validate(result.document(), true);
        var provenance = new CreativeCandidateProvenanceDTO(PROVENANCE_SCHEMA_VERSION, lease.jobId(), lease.commandId(),
                policy == null ? commandService.workspaceCreationPolicy(
                        commandService.requireCommandRef(context.getWorkspaceId(), lease.commandId())).scopeHash() : policy.scopeHash(),
                request, result.sourceThinking(), result.verificationNotes(),
                result.factReferences() == null ? null : input.source().snapshotId(), result.factReferences());
        var candidate = revisionService.appendCandidate(context, lease, input, result.document(), provenance);
        var outcome = JsonPayloads.toJsonNode(new CreativeGenerationOutcomeDTO(candidate.contentItemId(),
                candidate.contentBodyId(), candidate.bodyHash(), result.meteringStatus()));
        jobService.addJobArtifactRef(job, result.artifactType(), result.artifactName(), outcome, outcome, "active");
        commandService.completeConfirmedAction(context, lease.commandId(), outcome);
        jobService.finishLeasedJob(lease, JobCompletionStatusEnum.COMPLETED, outcome, result.completionMessage());
        if (!input.usesWorkspaceModel()) quotaService.finishGenerationBudget(lease.workspaceId(), lease.jobId());
    }
}
