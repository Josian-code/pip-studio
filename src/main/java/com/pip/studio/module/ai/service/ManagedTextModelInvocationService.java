package com.pip.studio.module.ai.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ModelConnectionProtocolEnum;
import com.pip.studio.common.enums.QuotaStepStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.ai.model.dto.ManagedModelPolicySnapshotDTO;
import com.pip.studio.module.ai.model.dto.ManagedTextStepInputDTO;
import com.pip.studio.module.ai.model.dto.ManagedTextStepQuoteDTO;
import com.pip.studio.module.ai.model.dto.ManagedTextStepResultDTO;
import com.pip.studio.module.ai.model.dto.TextModelInvocationDTO;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.billing.model.dto.QuotaStepPrepareDTO;
import com.pip.studio.module.billing.model.dto.QuotaTextPolicyRefDTO;
import com.pip.studio.module.billing.service.CreationQuotaService;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.external.ai.client.ManagedModelEndpointClient;
import com.pip.studio.module.external.ai.model.dto.ManagedTextCallRequestDTO;
import com.pip.studio.module.external.ai.model.dto.ManagedTextCallResultDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

/** AI Owner 的托管文本执行边界；只消费已冻结输入及有效 Job，不创建作品、Command 或第二次调用。 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ManagedTextModelInvocationService {
    /** 调用审计资源为不可变策略。 */
    private static final String AUDIT_RESOURCE = "managed_model_policy";
    /** 单次受控调用的稳定审计动作。 */
    private static final String INVOKE_ACTION = "ai.managedText.invoke";
    /** 托管生成的服务端请求来源。 */
    private static final String REQUEST_SOURCE = "creation.managedText";
    /** 当前唯一受控文本协议的业务值，与 external 返回值对应。 */
    private static final String OPENAI_PROTOCOL = "openai";
    /** 模型返回可消费文本，不等于创作或账单全部完成。 */
    private static final String SUCCEEDED = "succeeded";
    /** 固定失败状态，不保存外部异常信息。 */
    private static final String FAILED = "failed";
    /** 审计前态表示当前已经获得一次调用许可。 */
    private static final String DISPATCHED = "dispatched";

    private final ManagedModelPolicyService policyService;
    private final ManagedModelEndpointClient endpointClient;
    private final CreationQuotaService quotaService;
    private final TextModelMeteringService meteringService;
    private final WorkspaceService workspaceService;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    /**
     * 为内容 Owner 计算明确输入的本地摘要及单步骤上限，不调用模型、不写预算或冻结事实。
     *
     * @param context 实际空间和操作者，实时核实 content.write
     * @param input 准备冻结的提示词、参数及明确策略引用
     * @return 应随不可变输入一起保存的摘要与报价；不能凭此绕过 Command 确认
     */
    public ManagedTextStepQuoteDTO quote(WorkspaceRequestContext context, ManagedTextStepInputDTO input) {
        requirePermission(context);
        var policy = requirePolicy(input);
        return new ManagedTextStepQuoteDTO(hash(input), policy.spec().textPrice().maximumQuotaUnits());
    }

    /**
     * 回算已冻结文本步骤的语义摘要，不读取当前策略、秘密或部署控制。
     *
     * @param input 已持久化的原输入，仍校验结构和有限数值
     * @return 原协议与输入的 SHA-256；只用于完整性核对，不是运行资格
     */
    public String frozenInputHash(ManagedTextStepInputDTO input) {
        if (input == null || !validator.validate(input).isEmpty()
                || input.temperature() != null && !Double.isFinite(input.temperature())) {
            throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        }
        return hash(input);
    }

    /**
     * 消费一次有效 Job 领取与已确认预算，提交调用许可后才发送，并先保存回执再结算。
     *
     * @param lease 服务端真实 Worker 领取；账本在短事务内复核身份、取消和期限
     * @param reservationId 已预占的父预算
     * @param scopeHash 内容 Owner 冻结的整次创作摘要，须与确认预算相同
     * @param stepKey 冻结的稳定步骤键，不能换键自动重试
     * @param input 内容 Owner 从原冻结版本读取的输入，不读取最新默认策略
     * @param expectedInputHash 随冻结版本保存的原单步骤摘要
     * @return 生成观测与独立账本状态；已开始/终态步骤拒绝重发，失败不能直接重试本方法
     */
    @Transactional(propagation = Propagation.NEVER)
    public ManagedTextStepResultDTO invoke(JobExecutionLeaseDTO lease, Long reservationId, String scopeHash,
            String stepKey, ManagedTextStepInputDTO input, String expectedInputHash) {
        if (lease == null) {
            throw new BusinessException(Code.JOB_LEASE_LOST);
        }
        var context = WorkspaceRequestContext.builder().workspaceId(lease.workspaceId())
                .operatorUserId(lease.operatorUserId()).traceId(lease.traceId()).requestSource(REQUEST_SOURCE).build();
        requirePermission(context);
        var policy = requirePolicy(input);
        String inputHash = hash(input);
        if (!Objects.equals(expectedInputHash, inputHash)) {
            throw new BusinessException(Code.MODEL_METERING_INVALID);
        }
        var step = quotaService.prepareStep(lease, new QuotaStepPrepareDTO(reservationId, scopeHash, stepKey, inputHash,
                policy.spec().textPrice().maximumQuotaUnits(), policy.spec().endpointRef(), policy.spec().model(),
                new QuotaTextPolicyRefDTO(policy.id(), policy.configurationHash())));
        if (step.status() != QuotaStepStatusEnum.PREPARED) {
            throw new BusinessException(Code.QUOTA_STEP_CONFLICT);
        }
        // 等待预算锁后再读停用控制；端点实际发送前还会复核目标身份，不变更已冻结参数。
        policy = requirePolicy(input);
        var spec = policy.spec();
        var request = new ManagedTextCallRequestDTO(spec.endpointRef(), policy.endpointIdentityHash(), spec.model(),
                input.systemPrompt(), input.userPrompt(), input.temperature(),
                spec.maxInputCharacters(), spec.maxOutputTokens(), spec.timeoutSeconds());
        var dispatch = quotaService.beginStep(lease, step.stepId());
        Code outcome = Code.MODEL_METERING_INVALID;
        try {
            ManagedTextCallResultDTO call;
            try {
                call = endpointClient.invokeText(request);
            } catch (BusinessException exception) {
                outcome = Code.MANAGED_MODEL_ENDPOINT_UNAVAILABLE;
                quotaService.markUnknown(dispatch);
                throw exception;
            } catch (RuntimeException exception) {
                outcome = Code.TEXT_MODEL_REQUEST_FAILED;
                quotaService.markUnknown(dispatch);
                throw new BusinessException(Code.TEXT_MODEL_REQUEST_FAILED);
            }
            var metering = meteringService.recordAndSettle(dispatch, policy.id(), policy.configurationHash(), inputHash, call.evidence());
            outcome = call.failure() == null ? Code.SUCCESS : call.failure();
            return new ManagedTextStepResultDTO(new TextModelInvocationDTO(OPENAI_PROTOCOL, call.reply(), call.evidence()),
                    call.failure(), metering);
        } finally {
            recordAudit(context, lease, policy, step.stepId(), inputHash, outcome);
        }
    }

    private ManagedModelPolicySnapshotDTO requirePolicy(ManagedTextStepInputDTO input) {
        if (input == null || !validator.validate(input).isEmpty()
                || (input.temperature() != null && !Double.isFinite(input.temperature()))) {
            throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        }
        var policy = policyService.detail(input.policyId());
        if (!policy.enabled() || !Objects.equals(input.configurationHash(), policy.configurationHash())) {
            throw new BusinessException(Code.MODEL_POLICY_CONFLICT);
        }
        var spec = policy.spec();
        if (policy.protocol() != ModelConnectionProtocolEnum.TEXT_OPENAI || spec.textPrice() == null) {
            throw new BusinessException(Code.MODEL_PRICE_UNAVAILABLE);
        }
        if ((long) input.systemPrompt().length() + input.userPrompt().length() > spec.maxInputCharacters()) {
            throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        }
        var endpoint = endpointClient.describe(spec.endpointRef());
        if (endpoint.protocol() != policy.protocol() || !endpoint.credentialConfigured()
                || !Objects.equals(endpoint.identityHash(), policy.endpointIdentityHash())) {
            throw new BusinessException(Code.MANAGED_MODEL_ENDPOINT_UNAVAILABLE);
        }
        return policy;
    }

    private String hash(ManagedTextStepInputDTO input) {
        try {
            return DigestUtil.sha256Hex(objectMapper.writeValueAsString(new InvocationIdentity(ManagedTextCallRequestDTO.CONTRACT, input)));
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.MODEL_METERING_INVALID);
        }
    }

    private void requirePermission(WorkspaceRequestContext context) {
        if (context == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_WRITE);
    }

    private void recordAudit(WorkspaceRequestContext context, JobExecutionLeaseDTO lease,
            ManagedModelPolicySnapshotDTO policy, Long stepId, String inputHash, Code outcome) {
        try {
            String status = outcome == Code.SUCCESS ? SUCCEEDED : FAILED;
            auditLogService.recordWorkspaceExecutionResult(context, AUDIT_RESOURCE, policy.id(), INVOKE_ACTION,
                    DISPATCHED, status, status, String.valueOf(outcome.getCode()),
                    JsonPayloads.objectNode().put("stepId", stepId.toString()).put("inputHash", inputHash)
                            .put("configurationHash", policy.configurationHash()),
                    lease.commandId(), lease.jobId());
        } catch (RuntimeException ignored) {
            // 业务回执在账本中独立持久化；审计告警不能导致再发模型或覆盖调用结果。
            log.warn("Managed text invocation audit failed; no model retry");
        }
    }

    /** 协议编码变化必须使用新契约版本，不能在旧 inputHash 下改变实际请求语义。 */
    private record InvocationIdentity(String contract, ManagedTextStepInputDTO input) {
    }
}
