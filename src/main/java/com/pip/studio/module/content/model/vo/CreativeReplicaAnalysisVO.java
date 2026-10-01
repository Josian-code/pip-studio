package com.pip.studio.module.content.model.vo;

import com.pip.studio.module.content.model.dto.CreativeReplicaAnalysisCandidateDTO;
import com.pip.studio.module.content.model.dto.CreativeReplicaAnalysisPreparationDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

/** 仅展示原分析定位、独立报价、状态和可审阅候选；不返回原文或冻结模型输入。 */
public record CreativeReplicaAnalysisVO(
        @Schema(description = "空间 ID，十进制字符串") String workspaceId,
        @Schema(description = "原 Brief ID，十进制字符串") String briefId,
        @Schema(description = "分析准备时的 Brief 头 CAS，十进制字符串") String briefVersion,
        @Schema(description = "已采用来源快照 ID，十进制字符串") String sourceSnapshotId,
        @Schema(description = "已采用来源 SHA-256") String sourceSnapshotHash,
        @Schema(description = "原分析 Command ID，十进制字符串") String commandId,
        @Schema(description = "准备/确认/完成状态，不是生成或投递结果") String commandStatus,
        @Schema(description = "原确认时间，未确认时为空") LocalDateTime confirmedTime,
        @Schema(description = "用户看到的原范围及独立费用摘要") String scopeHash,
        @Schema(description = "最高额度，quotaUnit 十进制字符串") String maximumQuotaUnits,
        @Schema(description = "唯一分析任务，启动前为空") CreativeGenerationVO.JobVO job,
        @Schema(description = "预算状态，预占前为空") CreativeGenerationVO.QuotaVO quota,
        @Schema(description = "完成候选 ID，未成功时为空") String candidateId,
        @Schema(description = "来源声称、模型推断及原创建议分栏，须用户审阅后采用") CandidateVO candidate,
        @Schema(description = "固定失败代码，无失败时为空字符串") String errorCode,
        @Schema(description = "固定失败说明，不包含第三方原始响应") String errorMessage) {
    /** 受限投影，禁止把内部 Command/Job/输入 DTO 直接序列化为 HTTP。 */
    public static CreativeReplicaAnalysisVO from(CreativeReplicaAnalysisPreparationDTO value) {
        var command = value.command();
        var job = value.job();
        var quota = value.quota();
        return new CreativeReplicaAnalysisVO(command.workspaceId().toString(), value.briefId().toString(),
                value.briefVersion().toString(), value.sourceSnapshotId().toString(), value.sourceSnapshotHash(),
                command.commandId().toString(), command.status(), command.confirmedTime(),
                value.policy().scopeHash(), value.policy().maximumUnits().toPlainString(),
                job == null ? null : new CreativeGenerationVO.JobVO(job.jobId().toString(), job.status(),
                        Boolean.TRUE.equals(job.cancelRequested()), job.attempts(), job.maxAttempts(), job.message()),
                quota == null ? null : new CreativeGenerationVO.QuotaVO(quota.reservationId().toString(),
                        quota.status().getValue(), quota.maximumUnits().toPlainString(),
                        quota.remainingUnits().toPlainString(), quota.allocatedUnits().toPlainString(),
                        quota.consumedUnits().toPlainString()),
                id(value.candidateId()), CandidateVO.from(value.candidate()),
                command.errorCode() == null ? "" : command.errorCode(),
                command.errorMessage() == null ? "" : command.errorMessage());
    }

    private static String id(Long value) {
        return value == null ? null : value.toString();
    }

    /** 引文仅证明片段中有该文字；不证明现实事实或版权授权。 */
    public record ClaimVO(String claim, String evidenceExcerpt) {
        private static ClaimVO from(CreativeReplicaAnalysisCandidateDTO.SourceClaim value) {
            return new ClaimVO(value.claim(), value.evidenceExcerpt());
        }
    }

    /** 模型推断的组织方法，与原文事实分离。 */
    public record MethodVO(String angle, String structure, String rhythm, String expression) {
        private static MethodVO from(CreativeReplicaAnalysisCandidateDTO.Method value) {
            return new MethodVO(value.angle(), value.structure(), value.rhythm(), value.expression());
        }
    }

    /** 完整候选只在 Job 和 Command 成功且永久落库后展示。 */
    public record CandidateVO(List<ClaimVO> sourceFacts, List<ClaimVO> sourceOpinions,
            MethodVO method, String originalBrief, List<String> uncertainties) {
        private static CandidateVO from(CreativeReplicaAnalysisCandidateDTO value) {
            return value == null ? null : new CandidateVO(
                    value.sourceFacts().stream().map(ClaimVO::from).toList(),
                    value.sourceOpinions().stream().map(ClaimVO::from).toList(),
                    MethodVO.from(value.method()), value.originalBrief(), value.uncertainties());
        }
    }
}
