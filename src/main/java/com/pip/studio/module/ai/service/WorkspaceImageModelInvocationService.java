package com.pip.studio.module.ai.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.*;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.ai.model.dto.WorkspaceImageStepInputDTO;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

/** 自带图片模型只调用一次，复用原供应商客户端及不可变图片；未知出站不会自动重发。 */
@Service
@RequiredArgsConstructor
public class WorkspaceImageModelInvocationService {
    private final CreationModelSelectionService selections;
    private final ImageModelRuntimeService runtime;
    private final ImmutableImageService images;
    private final JobService jobs;
    private final Validator validator;

    /** 只校验冻结值和计算摘要，不读取秘密或当前默认。 */
    public String inputHash(WorkspaceImageStepInputDTO input) {
        var model = input == null ? null : input.model();
        if (input == null || !validator.validate(input).isEmpty() || model == null
                || model.source() != CreationModelSourceEnum.WORKSPACE || model.role() != CreationModelRoleEnum.IMAGE
                || model.reason() != ModelSelectionReasonEnum.CONFIGURED || model.protocol() == null || !model.protocol().isImage()
                || model.configurationId() == null || model.configurationId() <= 0
                || model.configurationVersion() == null || model.configurationVersion() < 0
                || model.configurationHash() == null || !model.configurationHash().matches("[a-f0-9]{64}")
                || model.model() == null || model.model().isBlank() || model.textPrice() != null || model.imagePrice() != null)
            throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        return DigestUtil.sha256Hex(JsonPayloads.toJsonString(input));
    }

    /** 首次执行复核同一空间原配置的版本与摘要；配置变更需要重新准备。 */
    public void verify(WorkspaceRequestContext context, WorkspaceImageStepInputDTO input) {
        inputHash(input);
        var model = input.model();
        var current = selections.preview(context, CreationModelRoleEnum.IMAGE, CreationModelSourceEnum.WORKSPACE, model.configurationId());
        if (current.reason() != ModelSelectionReasonEnum.CONFIGURED
                || !Objects.equals(current.configurationVersion(), model.configurationVersion())
                || !Objects.equals(current.configurationHash(), model.configurationHash()))
            throw new BusinessException(Code.MODEL_SELECTION_INVALID);
    }

    /** 只读原Job已归档图片，允许恢复“素材成功、回执写入失败”的窗口，不读取当前模型配置。 */
    public ImmutableImageRefDTO recorded(WorkspaceRequestContext context, JobRefDTO job, WorkspaceImageStepInputDTO input) {
        String hash = inputHash(input);
        if (job == null || !Objects.equals(job.workspaceId(), context.getWorkspaceId())
                || !Objects.equals(job.userId(), context.getOperatorUserId())
                || !BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue().equals(job.type()))
            throw new BusinessException(Code.JOB_LEASE_LOST);
        var output = JsonPayloads.parseJson(job.outputJson());
        var call = output == null ? null : output.path("workspaceCalls").path(ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY);
        if (call == null || call.isMissingNode()) return null;
        if (!hash.equals(call.path("inputHash").asText())
                || !java.util.Set.of("dispatched", "returned").contains(call.path("status").asText()))
            throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        var image = images.recoverGenerated(context, job.jobId(), ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY);
        if (image == null) return null;
        validateImage(context, input, image);
        if ("returned".equals(call.path("status").asText())
                && (!image.assetId().toString().equals(call.path("evidence").path("assetId").asText())
                || !image.checksum().equals(call.path("evidence").path("checksum").asText())))
            throw new BusinessException(Code.JOB_ARTIFACT_INVALID);
        return image;
    }

    /** 首次派发先落原Job标记，成功字节先归档；本地恢复只完成回执和候选，不再调模型。 */
    @Transactional(propagation = Propagation.NEVER)
    public ImmutableImageRefDTO invoke(WorkspaceRequestContext context, JobExecutionLeaseDTO lease,
            WorkspaceImageStepInputDTO input, boolean allowInvoke) {
        jobs.requireExecutionLease(lease, false);
        var job = jobs.findJobRef(lease.jobId());
        var image = recorded(context, job, input);
        String hash = inputHash(input);
        if (image == null) {
            if (!allowInvoke) throw new BusinessException(Code.CREATIVE_GENERATION_INTERRUPTED);
            verify(context, input);
            jobs.beginWorkspaceImageCall(lease, ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY, hash);
            image = images.ingestGenerated(lease, ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY, runtime.invokeFrozenImage(context, input));
            validateImage(context, input, image);
        } else {
            var output = JsonPayloads.parseJson(job.outputJson());
            if ("returned".equals(output.path("workspaceCalls").path(ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY).path("status").asText()))
                return image;
        }
        jobs.completeWorkspaceImageCall(lease, ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY, hash,
                JsonPayloads.objectNode().put("assetId", image.assetId().toString()).put("checksum", image.checksum())
                        .put("sizeBytes", image.sizeBytes()).put("width", image.width()).put("height", image.height()));
        return image;
    }

    private void validateImage(WorkspaceRequestContext context, WorkspaceImageStepInputDTO input, ImmutableImageRefDTO image) {
        if (!Objects.equals(image.workspaceId(), context.getWorkspaceId())
                || !input.size().equals(image.width() + "x" + image.height()))
            throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
    }
}
