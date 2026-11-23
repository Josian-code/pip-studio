package com.pip.studio.module.content.model.vo;

import com.pip.studio.module.content.model.dto.ContentImageEditCandidateDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditPreparationDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditTargetDTO;
import java.time.LocalDateTime;
import java.util.List;

/** 单图编辑报价/任务/候选的HTTP投影，不返回冻结原文、模型输入或存储Key。 */
public record ContentImageEditVO(String workspaceId, String contentItemId, String inputId,
        String baseBodyId, String baseItemVersion, String baseBodyVersion, String baseBodyHash,
        TargetVO target, String commandId, String commandStatus, LocalDateTime confirmedTime,
        String scopeHash, String maximumQuotaUnits, CreativeGenerationVO.JobVO job,
        CreativeGenerationVO.QuotaVO quota, CandidateVO candidate, String generatedAssetId,
        String errorCode, String errorMessage, String modelSource) {
    /** 只映射公开字段；所有Long身份均编码为字符串。 */
    public static ContentImageEditVO from(ContentImageEditPreparationDTO value) {
        var command = value.command();
        var frozen = value.frozen();
        var input = frozen.input();
        var job = value.job();
        var quota = value.quota();
        return new ContentImageEditVO(command.workspaceId().toString(), input.contentItemId().toString(),
                frozen.inputId().toString(), input.baseBodyId().toString(), input.baseItemVersion().toString(),
                input.baseBodyVersion().toString(), input.baseBodyHash(), TargetVO.from(input.target()),
                command.commandId().toString(), command.status(), command.confirmedTime(), value.scopeHash(),
                value.policy() == null ? null : value.policy().maximumUnits().toPlainString(),
                job == null ? null : new CreativeGenerationVO.JobVO(job.jobId().toString(), job.status(),
                        Boolean.TRUE.equals(job.cancelRequested()), job.attempts(), job.maxAttempts(), job.message()),
                quota == null ? null : new CreativeGenerationVO.QuotaVO(quota.reservationId().toString(), quota.status().getValue(),
                        quota.maximumUnits().toPlainString(), quota.remainingUnits().toPlainString(),
                        quota.allocatedUnits().toPlainString(), quota.consumedUnits().toPlainString()),
                CandidateVO.from(value.candidate()), value.generatedAssetId() == null ? null : value.generatedAssetId().toString(),
                command.errorCode() == null ? "" : command.errorCode(), command.errorMessage() == null ? "" : command.errorMessage(),
                value.workspacePolicy() == null ? "managed" : "workspace");
    }

    /** 原稿精确位置，不包含参考快照对象地址；原图ID仅在当前空间有效。 */
    public record TargetVO(String operation, String role, Integer mediaIndex, List<Integer> nodePath,
            Integer afterBlockIndex, String sourceAssetId) {
        private static TargetVO from(ContentImageEditTargetDTO target) {
            return new TargetVO(target.operation().getValue(), target.role().getValue(), target.mediaIndex(),
                    target.nodePath(), target.afterBlockIndex(), target.sourceAssetId() == null ? null : target.sourceAssetId().toString());
        }
    }

    /** 用户审阅完整候选后才采用；生成图ID也是鉴权下载定位。 */
    public record CandidateVO(String candidateId, String generatedAssetId, String documentHash,
            ContentDocumentVO document, String adoptedBodyId) {
        private static CandidateVO from(ContentImageEditCandidateDTO value) {
            return value == null ? null : new CandidateVO(value.candidateId().toString(), value.generatedAssetId().toString(),
                    value.documentHash(), ContentDocumentVO.from(value.document()),
                    value.adoptedBodyId() == null ? null : value.adoptedBodyId().toString());
        }
    }
}
