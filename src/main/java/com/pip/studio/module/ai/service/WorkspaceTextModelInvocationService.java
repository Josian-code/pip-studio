package com.pip.studio.module.ai.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.module.ai.model.dto.ModelSelectionPreviewDTO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.enums.CreationModelSourceEnum;
import com.pip.studio.common.enums.ModelSelectionReasonEnum;
import com.pip.studio.common.enums.ModelConnectionProtocolEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.model.dto.TextModelInvocationDTO;
import com.pip.studio.module.ai.model.dto.WorkspaceTextStepInputDTO;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Objects;

/** 复用既有自带模型执行器；租约及 dispatch 记录阻止结果未知时重复收费。 */
@Service
@RequiredArgsConstructor
public class WorkspaceTextModelInvocationService {
    private final CreationModelSelectionService selectionService;
    private final TextModelRuntimeService runtimeService;
    private final JobService jobService;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    /** 在确认前冻结当前空间的角色默认；执行阶段不再追随默认值切换。 */
    public ModelSelectionPreviewDTO defaultModel(WorkspaceRequestContext context, CreationModelRoleEnum role) {
        return selectionService.workspaceDefault(context, role);
    }

    /** 读取同一 Job 已保存的真实步骤产物；未知调用结果仍由 dispatch 标记阻止重复调用。 */
    public JsonNode resultArtifact(JobExecutionLeaseDTO lease, String stepKey, WorkspaceTextStepInputDTO input) {
        return jobService.workspaceTextArtifact(lease, stepKey, inputHash(input));
    }

    /** 在下一模型步骤开始前独立持久化已验证产物。 */
    public void storeResultArtifact(JobExecutionLeaseDTO lease, String stepKey, WorkspaceTextStepInputDTO input, JsonNode result) {
        jobService.storeWorkspaceTextArtifact(lease, stepKey, inputHash(input), result);
    }

    /** 校验冻结值，只计算原调用摘要，不读取当前配置或调用供应商。 */
    public String inputHash(WorkspaceTextStepInputDTO input) {
        var model = input == null ? null : input.model();
        if (input == null || !validator.validate(input).isEmpty() || model == null
                || model.source() != CreationModelSourceEnum.WORKSPACE || model.reason() != ModelSelectionReasonEnum.CONFIGURED
                || model.role() != CreationModelRoleEnum.EXECUTOR && model.role() != CreationModelRoleEnum.STRATEGY
                || model.configurationId() == null || model.configurationId() <= 0
                || model.configurationVersion() == null || model.configurationVersion() < 0
                || model.configurationHash() == null || !model.configurationHash().matches("[a-f0-9]{64}")
                || model.protocol() != ModelConnectionProtocolEnum.TEXT_OPENAI || model.model() == null || model.model().isBlank()
                || model.textPrice() != null || model.imagePrice() != null) {
            throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        }
        return DigestUtil.sha256Hex(JsonPayloads.toJsonString(input));
    }

    /** 复核原 ID/版本/摘要；修改默认不改变原选择，修改原配置则要求重新准备。 */
    public void verify(WorkspaceRequestContext context, WorkspaceTextStepInputDTO input) {
        inputHash(input);
        var expected = input.model();
        var current = selectionService.preview(context, expected.role(), CreationModelSourceEnum.WORKSPACE,
                expected.configurationId());
        if (current.reason() != ModelSelectionReasonEnum.CONFIGURED
                || !Objects.equals(current.configurationVersion(), expected.configurationVersion())
                || !Objects.equals(current.configurationHash(), expected.configurationHash())) {
            throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        }
    }

    /** 执行一次已确认的原步骤，先持久化 dispatch，再使用精确配置版本调用。 */
    public TextModelInvocationDTO invoke(WorkspaceRequestContext context, JobExecutionLeaseDTO lease,
            String stepKey, WorkspaceTextStepInputDTO input) {
        verify(context, input);
        String hash = inputHash(input);
        jobService.beginWorkspaceTextCall(lease, stepKey, hash);
        var result = runtimeService.invokeFrozenText(context, input);
        jobService.completeWorkspaceTextCall(lease, stepKey, hash, objectMapper.valueToTree(result.evidence()));
        return result;
    }
}
