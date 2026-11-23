package com.pip.studio.module.content.model.vo;

import com.pip.studio.module.content.model.dto.ContentEditCandidateDTO;
import com.pip.studio.module.content.model.dto.ContentEditPreparationDTO;

import java.time.LocalDateTime;

/** 独立编辑的受限投影，不返回冻结原文、Prompt、Command 原载荷或模型凭据。 */
public record ContentEditVO(
        String workspaceId,
        String contentItemId,
        String baseBodyId,
        String baseItemVersion,
        String baseBodyVersion,
        String baseBodyHash,
        String commandId,
        String commandStatus,
        LocalDateTime confirmedTime,
        String scopeHash,
        String maximumQuotaUnits,
        com.pip.studio.common.enums.CreationModelSourceEnum modelSource,
        CreativeGenerationVO.JobVO job,
        CreativeGenerationVO.QuotaVO quota,
        CandidateVO candidate,
        String errorCode,
        String errorMessage) {
    public static ContentEditVO from(ContentEditPreparationDTO value) {
        var command = value.command();
        var job = value.job();
        var quota = value.quota();
        return new ContentEditVO(command.workspaceId().toString(), value.contentItemId().toString(),
                value.baseBodyId().toString(), value.baseItemVersion().toString(),
                value.baseBodyVersion().toString(), value.baseBodyHash(), command.commandId().toString(), command.status(),
                command.confirmedTime(), value.workspacePolicy() == null ? value.policy().scopeHash() : value.workspacePolicy().scopeHash(),
                value.policy() == null ? null : value.policy().maximumUnits().toPlainString(),
                value.workspacePolicy() == null ? com.pip.studio.common.enums.CreationModelSourceEnum.MANAGED
                        : com.pip.studio.common.enums.CreationModelSourceEnum.WORKSPACE,
                job == null ? null : new CreativeGenerationVO.JobVO(job.jobId().toString(), job.status(),
                        Boolean.TRUE.equals(job.cancelRequested()), job.attempts(), job.maxAttempts(), job.message()),
                quota == null ? null : new CreativeGenerationVO.QuotaVO(quota.reservationId().toString(),
                        quota.status().getValue(), quota.maximumUnits().toPlainString(),
                        quota.remainingUnits().toPlainString(), quota.allocatedUnits().toPlainString(),
                        quota.consumedUnits().toPlainString()),
                CandidateVO.from(value.candidate()),
                command.errorCode() == null ? "" : command.errorCode(),
                command.errorMessage() == null ? "" : command.errorMessage());
    }

    /** 完整替换稿仅在原任务成功时返回，未采用前不覆盖工作稿。 */
    public record CandidateVO(String candidateId, String documentHash, ContentDocumentVO document,
            String adoptedBodyId) {
        private static CandidateVO from(ContentEditCandidateDTO value) {
            return value == null ? null : new CandidateVO(value.candidateId().toString(), value.documentHash(),
                    ContentDocumentVO.from(value.document()),
                    value.adoptedBodyId() == null ? null : value.adoptedBodyId().toString());
        }
    }
}
