package com.pip.studio.module.content.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pip.studio.common.enums.QuotaStepStatusEnum;
import com.pip.studio.common.enums.CreationModelSourceEnum;
import com.pip.studio.module.content.model.dto.CreativeGenerationSnapshotDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.IntStream;

/** 生成条件、执行与预算各自表达；不返回原始 Command、Prompt、端点或租约。 */
public record CreativeGenerationVO(
        @Schema(description = "空间 ID，十进制字符串") String workspaceId,
        @Schema(description = "生成 Command ID，十进制字符串") String commandId,
        @Schema(description = "原 Command 状态，不等于 Job 或平台状态") String commandStatus,
        @Schema(description = "原确认时间，未确认时为空") LocalDateTime confirmedTime,
        @Schema(description = "用户接受的原完整条件 SHA-256，不能静默换摘要重试") String scopeHash,
        @Schema(description = "原最高额度，十进制字符串，单位 quotaUnit") String maximumQuotaUnits,
        @Schema(description = "原输入和编辑基线，重试不得替换") CreativeGenerationRequestVO request,
        @Schema(description = "原冻结输入的展示投影，不含 Prompt") CreativeBriefVersionVO inputVersion,
        @Schema(description = "唯一任务，启动前为空") JobVO job,
        @Schema(description = "独立预算实时状态，预占前为空；不是供应商货币账单") QuotaVO quota,
        @Schema(description = "成功保存的候选引用，无候选时为空") OutcomeVO outcome,
        @Schema(description = "固定失败代码，无失败时为空字符串") String errorCode,
        @Schema(description = "固定失败说明，不暴露供应商原始异常") String errorMessage,
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        @Schema(description = "图片冻结顺序的步骤状态，未开始为 pending；图文任务省略") List<ImageStepVO> imageSteps,
        @Schema(description = "本次实际模型来源；workspace不使用平台额度") CreationModelSourceEnum modelSource) {
    /** 按白名单转换原条件，不将完成候选解释为已采用或可发送。 */
    public static CreativeGenerationVO from(CreativeGenerationSnapshotDTO dto) {
        var command = dto.command();
        var job = dto.job();
        var quota = dto.quota();
        var outcome = dto.outcome();
        return new CreativeGenerationVO(command.workspaceId().toString(), command.commandId().toString(),
                command.status(), command.confirmedTime(), dto.workspacePolicy() == null ? dto.policy().scopeHash() : dto.workspacePolicy().scopeHash(),
                dto.policy() == null ? null : dto.policy().maximumUnits().toPlainString(),
                CreativeGenerationRequestVO.from(dto.request()), CreativeBriefVersionVO.from(dto.inputVersion()),
                job == null ? null : new JobVO(job.jobId().toString(), job.status(), Boolean.TRUE.equals(job.cancelRequested()),
                        job.attempts(), job.maxAttempts(), job.message()),
                quota == null ? null : new QuotaVO(quota.reservationId().toString(), quota.status().getValue(),
                        quota.maximumUnits().toPlainString(), quota.remainingUnits().toPlainString(),
                        quota.allocatedUnits().toPlainString(), quota.consumedUnits().toPlainString()),
                outcome == null ? null : new OutcomeVO(outcome.candidateBodyId().toString(), outcome.bodyHash(),
                        outcome.meteringStatus() == null ? null : outcome.meteringStatus().getValue()),
                command.errorCode() == null ? "" : command.errorCode(),
                command.errorMessage() == null ? "" : command.errorMessage(),
                dto.imageSteps().isEmpty() ? List.of() : IntStream.range(0, dto.imageSteps().size()).mapToObj(index -> {
                    var frozen = dto.request().retryOfCommandId() == null
                            ? dto.inputVersion().preparation().input().imageSteps().get(index)
                            : dto.inputVersion().preparation().input().imageSteps().stream()
                                .filter(step -> step.stepKey().equals(dto.request().retryStepKey()))
                                .findFirst().orElseThrow();
                    var record = dto.imageSteps().get(index);
                    return new ImageStepVO(frozen.stepKey(), record == null ? "pending" : record.step().status().getValue(),
                            record != null && record.step().status() == QuotaStepStatusEnum.SETTLED
                                    && record.receipt() != null && record.receipt().assetId() != null
                                ? record.receipt().assetId().toString() : null);
                }).toList(), dto.workspacePolicy() == null ? CreationModelSourceEnum.MANAGED : CreationModelSourceEnum.WORKSPACE);
    }

    public record JobVO(
            @Schema(description = "Job ID，十进制字符串") String jobId,
            @Schema(description = "queued/running/completed/failed/canceled，completed 仅表示候选落存") String status,
            @Schema(description = "是否请求取消，不能抹去已发生调用") boolean cancelRequested,
            @Schema(description = "领取次数，不是模型调用次数") Integer attempts,
            @Schema(description = "最大领取次数，已 dispatch 的步骤不可重发") Integer maxAttempts,
            @Schema(description = "当前固定任务说明") String message) {
    }

    public record QuotaVO(
            @Schema(description = "预算 ID，十进制字符串") String reservationId,
            @Schema(description = "reserved/closed/reconciliationRequired") String status,
            @Schema(description = "已确认最高额度，十进制字符串") String maximumUnits,
            @Schema(description = "剩余预占，包含未结算步骤；不是可用余额") String remainingUnits,
            @Schema(description = "已分配但未结算额度，十进制字符串") String allocatedUnits,
            @Schema(description = "累计已结算额度，十进制字符串") String consumedUnits) {
    }

    public record OutcomeVO(
            @Schema(description = "独立候选正文 ID，十进制字符串") String candidateBodyId,
            @Schema(description = "候选正文 SHA-256") String bodyHash,
            @Schema(description = "完成时计量观测，后续预算核对不回写此历史字段") String meteringStatusAtCompletion) {
    }

    public record ImageStepVO(
            @Schema(description = "冻结的有序单图键") String stepKey,
            @Schema(description = "pending/prepared/dispatched/unknown/settled/released/reconciliationRequired") String status,
            @Schema(description = "仅结算且归档成功时的图片资产 ID，十进制字符串") String assetId) {
    }
}
