package com.pip.studio.module.ai.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ContentJobTypeEnum;
import com.pip.studio.common.enums.QuotaStepStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.model.dto.ManagedImageStepInputDTO;
import com.pip.studio.module.ai.model.dto.ManagedImageStepResultDTO;
import com.pip.studio.module.ai.model.dto.ModelStepMeteringResultDTO;
import com.pip.studio.module.billing.model.dto.QuotaImagePolicyRefDTO;
import com.pip.studio.module.billing.model.dto.QuotaStepPrepareDTO;
import com.pip.studio.module.billing.service.CreationQuotaService;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.external.ai.client.ManagedModelEndpointClient;
import com.pip.studio.module.external.ai.model.dto.ManagedImageCallRequestDTO;
import com.pip.studio.module.external.ai.model.dto.ManagedImageCallResultDTO;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.material.service.MaterialCreationReferenceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

/** AI Owner 的图片步骤：冻结策略与预算许可、单次传输、素材归档、回执、核算顺序不可颠倒。 */
@Service
@RequiredArgsConstructor
public class ManagedImageModelInvocationService {
    /** 不把调用者提供的上下文误当作当前账号或已确认任务。 */
    private static final String REQUEST_SOURCE = "creation.managedImage";

    private final ManagedImageStepQuoteService quoteService;
    private final ManagedModelEndpointClient endpointClient;
    private final CreationQuotaService quotaService;
    private final ImageModelMeteringService meteringService;
    private final ImmutableImageService immutableImageService;
    private final MaterialCreationReferenceService materialReferenceService;

    /**
     * 只消费内容 Owner 的冻结单图输入与原 Job 预算；已开始步骤永远不能由本方法重发。
     *
     * @param lease 服务端领取的图片生成 Job，不得来自 HTTP 表单
     * @param reservationId 已确认并预占的原预算 ID
     * @param scopeHash 整次创作已确认的不可变摘要
     * @param stepKey 冻结的单图步骤键
     * @param input 冻结的提示词、策略和画布
     * @param expectedInputHash 内容 Owner 冻结时保存的图片摘要
     * @return 资产与计量状态；完整资产出现后仍须由内容 Owner 采用成作品
     */
    @Transactional(propagation = Propagation.NEVER)
    public ManagedImageStepResultDTO invoke(JobExecutionLeaseDTO lease, Long reservationId, String scopeHash,
            String stepKey, ManagedImageStepInputDTO input, String expectedInputHash) {
        if (lease == null || !ContentJobTypeEnum.supportsImageStep(lease.jobType(), stepKey)) {
            throw new BusinessException(Code.JOB_LEASE_LOST);
        }
        var context = WorkspaceRequestContext.builder().workspaceId(lease.workspaceId())
                .operatorUserId(lease.operatorUserId()).traceId(lease.traceId()).requestSource(REQUEST_SOURCE).build();
        var policy = quoteService.executablePolicy(context, input);
        String hash = quoteService.frozenInputHash(input);
        if (!Objects.equals(hash, expectedInputHash)) {
            throw new BusinessException(Code.MODEL_METERING_INVALID);
        }
        var spec = policy.spec();
        var referenceQuotaUnits = input.referenceImage() == null ? null
                : spec.imagePrice().referenceQuotaUnitsPerImage();
        var stepQuotaUnits = referenceQuotaUnits == null
                ? spec.imagePrice().quotaUnitsPerImage() : referenceQuotaUnits;
        var step = quotaService.prepareStep(lease, new QuotaStepPrepareDTO(reservationId, scopeHash, stepKey, hash,
                stepQuotaUnits, spec.endpointRef(), spec.model(), null,
                new QuotaImagePolicyRefDTO(policy.id(), policy.configurationHash())));
        if (step.status() != QuotaStepStatusEnum.PREPARED) {
            throw new BusinessException(Code.QUOTA_STEP_CONFLICT);
        }
        policy = quoteService.executablePolicy(context, input);
        spec = policy.spec();
        byte[] referenceBytes = input.referenceImage() == null ? null
                : materialReferenceService.readFrozenImage(context, input.referenceImage());
        var request = new ManagedImageCallRequestDTO(spec.endpointRef(), policy.endpointIdentityHash(), spec.model(),
                input.prompt(), input.size(), spec.maxInputCharacters(), spec.timeoutSeconds(),
                referenceBytes, input.referenceImage() == null ? null : input.referenceImage().contentType());
        var dispatch = quotaService.beginStep(lease, step.stepId());
        ManagedImageCallResultDTO call;
        try {
            call = endpointClient.invokeImage(request);
        } catch (RuntimeException exception) {
            quotaService.markUnknown(dispatch);
            throw new BusinessException(Code.IMAGE_MODEL_REQUEST_FAILED);
        }
        ImmutableImageRefDTO asset = null;
        if (call.failure() == null) {
            try {
                asset = immutableImageService.ingestGenerated(lease, stepKey, call.imageBytes());
                if (!Objects.equals(asset.checksum(), call.evidence().imageHash())
                        || asset.sizeBytes() != call.evidence().imageBytes()
                        || !Objects.equals(asset.workspaceId(), lease.workspaceId())
                        || !input.size().equals(asset.width() + "x" + asset.height())
                        || !"image/png".equals(asset.contentType())) {
                    throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
                }
            } catch (RuntimeException exception) {
                // 已发送后无法证明免费：保留成功响应的哈希，同时只记录缺少资产的未知回执。
                try {
                    meteringService.recordAndSettle(dispatch, policy.id(), policy.configurationHash(), hash,
                            referenceQuotaUnits, call.evidence(), null);
                } catch (RuntimeException ignored) {
                    quotaService.markUnknown(dispatch);
                }
                throw new BusinessException(Code.MATERIAL_IMAGE_INVALID);
            }
        }
        ModelStepMeteringResultDTO metering;
        try {
            metering = meteringService.recordAndSettle(dispatch, policy.id(), policy.configurationHash(), hash,
                    referenceQuotaUnits, call.evidence(), asset);
        } catch (RuntimeException exception) {
            quotaService.markUnknown(dispatch);
            throw new BusinessException(Code.MODEL_METERING_INVALID);
        }
        Code failure = call.failure();
        if (metering.step().status() != QuotaStepStatusEnum.SETTLED) {
            failure = Code.MODEL_METERING_INVALID;
        }
        return new ManagedImageStepResultDTO(asset, failure, metering);
    }

    /**
     * 对原图片 Job 已归档回执继续核算；不会读取 Prompt、生成图片或创建新 dispatch。
     *
     * @param lease 当前图片任务租约
     * @param reservationId 原预算
     * @param stepKey 原冻结步骤键
     * @param expectedInputHash 原冻结单图摘要
     * @return 结算状态；没有可核算回执时为空，未知用量仍保留占用
     */
    @Transactional(propagation = Propagation.NEVER)
    public ModelStepMeteringResultDTO settleRecorded(JobExecutionLeaseDTO lease, Long reservationId,
            String stepKey, String expectedInputHash) {
        var dispatch = quotaService.recordedImageDispatch(lease, reservationId, stepKey, expectedInputHash);
        return dispatch == null ? null : meteringService.settleRecorded(dispatch);
    }
}
