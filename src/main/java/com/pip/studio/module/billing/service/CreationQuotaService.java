package com.pip.studio.module.billing.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ContentCommandTypeEnum;
import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.common.enums.ContentJobTypeEnum;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.common.enums.QuotaBudgetStatusEnum;
import com.pip.studio.common.enums.QuotaStepStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.billing.entity.TbQuotaReservation;
import com.pip.studio.module.billing.entity.TbQuotaWallet;
import com.pip.studio.module.billing.entity.TbUsageLedger;
import com.pip.studio.module.billing.entity.TbUsageRecord;
import com.pip.studio.module.billing.mapper.TbQuotaReservationMapper;
import com.pip.studio.module.billing.mapper.TbQuotaWalletMapper;
import com.pip.studio.module.billing.mapper.TbUsageLedgerMapper;
import com.pip.studio.module.billing.mapper.TbUsageRecordMapper;
import com.pip.studio.module.billing.model.dto.CreationBudgetPolicyDTO;
import com.pip.studio.module.billing.model.dto.QuotaBudgetSnapshotDTO;
import com.pip.studio.module.billing.model.dto.QuotaImagePolicyRefDTO;
import com.pip.studio.module.billing.model.dto.QuotaImageReceiptDTO;
import com.pip.studio.module.billing.model.dto.QuotaImageStepRecordDTO;
import com.pip.studio.module.billing.model.dto.QuotaStepDispatchDTO;
import com.pip.studio.module.billing.model.dto.QuotaStepPrepareDTO;
import com.pip.studio.module.billing.model.dto.QuotaStepSettlementDTO;
import com.pip.studio.module.billing.model.dto.QuotaStepSnapshotDTO;
import com.pip.studio.module.billing.model.dto.QuotaTextReceiptDTO;
import com.pip.studio.module.billing.model.dto.QuotaTextPolicyRefDTO;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.execution.service.CommandReferenceService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 统一创作的预算与步骤用量 Owner；所有事务只操作本地事实，不包含模型调用。 */
@Service
@RequiredArgsConstructor
public class CreationQuotaService {
    /** 新创作使用明确授予额度的钱包，不自动继承 MVP 赠送或演示余额。 */
    private static final String WALLET_TYPE = "creationQuota";
    /** 额度单位不是货币，价格换算由冻结的 AI 策略负责。 */
    private static final String CURRENCY = "quotaUnit";
    /** 新预算的持久化类型，与历史 commandEstimate 隔离。 */
    private static final String RESERVATION_TYPE = "creationBudget";
    /** 新模型步骤的用量分类。 */
    private static final String USAGE_CATEGORY = "creationModel";
    /** 用量类型与最长 128 字符的步骤键分开，适配既有 96 字符字段。 */
    private static final String USAGE_TYPE = "modelCall";
    /** 图片每步恰好一张，不复用文本 token 用量类型。 */
    private static final String IMAGE_USAGE_TYPE = "imageCall";
    /** 图片固定价格的计量单位。 */
    private static final String IMAGE_UNIT = "image";
    /** 预算明细的稳定来源。 */
    private static final String USAGE_SOURCE = "creation.quota";
    /** 有效钱包的现有状态。 */
    private static final String ACTIVE = "active";
    /** 已持久化额度流水的现有状态。 */
    private static final String LEDGER_RECORDED = "recorded";
    /** 创建预算仅允许已确认、未取消的 Command。 */
    private static final String COMMAND_APPROVED = "approved";
    /** 单次预算最多保留的步骤身份，释放/结算也不重置该上限。 */
    private static final long MAX_STEPS = 128;
    /** 单次图片成品最多二十张，与冻结输入和媒体清单一致。 */
    private static final int MAX_IMAGE_STEPS = 20;
    /** 数据库额度统一四位小数，禁止隐式舍入后授予更多额度。 */
    private static final int SCALE = 4;
    /** numeric(18,4) 的总精度。 */
    private static final int PRECISION = 18;
    /** 与数据库相同精度的零额度。 */
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(SCALE);
    /** 整次创作预占流水类型。 */
    private static final String HOLD_LEDGER = "creationBudgetHold";
    /** 步骤实际用量扣减流水类型。 */
    private static final String CONSUME_LEDGER = "creationStepConsume";
    /** 预算关闭时剩余额度释放流水类型。 */
    private static final String RELEASE_LEDGER = "creationBudgetRelease";
    /** 预算审计资源；摘要不记录 Prompt、原文、凭据或原始回执。 */
    private static final String AUDIT_RESOURCE = "creation_budget";
    /** 预算预占审计动作。 */
    private static final String RESERVE_ACTION = "billing.creation.reserve";
    /** 步骤分配审计动作。 */
    private static final String PREPARE_ACTION = "billing.creation.step.prepare";
    /** 步骤获准调用审计动作。 */
    private static final String DISPATCH_ACTION = "billing.creation.step.dispatch";
    /** 步骤用量结算审计动作。 */
    private static final String SETTLE_ACTION = "billing.creation.step.settle";
    /** 步骤结果未知审计动作。 */
    private static final String UNKNOWN_ACTION = "billing.creation.step.unknown";
    /** 未调用步骤释放审计动作。 */
    private static final String RELEASE_ACTION = "billing.creation.step.release";
    /** 预算关闭审计动作。 */
    private static final String CLOSE_ACTION = "billing.creation.close";
    /** 服务端 SHA-256 摘要格式，不包含来源原文。 */
    private static final String HASH_PATTERN = "[a-f0-9]{64}";
    /** 步骤身份格式，单 Job 内不可复用为不同输入。 */
    private static final String STEP_KEY_PATTERN = "[A-Za-z0-9][A-Za-z0-9_.:-]{0,127}";
    /** 模型回执写入审计动作；回执详情只留在步骤元数据，不复制到审计正文。 */
    private static final String RECEIPT_ACTION = "billing.creation.step.receipt";
    /** 文本和图片回执各自使用版本封套，不写原始第三方 JSON。 */
    private static final int RECEIPT_FORMAT_VERSION = 1;
    /** 模型白名单回执序列化上限，单位字符。 */
    private static final int MAX_RECEIPT_CHARACTERS = 16_384;
    /** 只有不能继续 dispatch 的生成 Job 终态才允许安全关闭剩余额度。 */
    private static final Set<String> GENERATION_TERMINAL_STATUSES = Set.of("completed", "failed", "canceled");

    private final TbQuotaWalletMapper walletMapper;
    private final TbQuotaReservationMapper reservationMapper;
    private final TbUsageRecordMapper usageMapper;
    private final TbUsageLedgerMapper ledgerMapper;
    private final WorkspaceService workspaceService;
    private final CommandReferenceService commandService;
    private final JobService jobService;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;
    private final Validator validator;
    private final PlatformTransactionManager transactionManager;

    /**
     * 为原冻结输入选择本空间唯一创作钱包；不创建钱包、不赠送额度、不预占。
     *
     * @param context 当前内容读写成员
     * @param maximumUnits content 从不可变模型报价求得的上限，不能来自 HTTP 金额
     * @param scopeHash 完整生成条件摘要
     * @return 可供用户确认的预算策略；真正余额判断仍在 reserve
     */
    public CreationBudgetPolicyDTO quotePolicy(WorkspaceRequestContext context, BigDecimal maximumUnits, String scopeHash) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        var wallet = walletMapper.selectOne(Wrappers.<TbQuotaWallet>lambdaQuery()
                .eq(TbQuotaWallet::getWorkspaceId, context.getWorkspaceId())
                .eq(TbQuotaWallet::getWalletType, WALLET_TYPE).eq(TbQuotaWallet::getCurrency, CURRENCY)
                .eq(TbQuotaWallet::getStatus, ACTIVE));
        if (wallet == null) {
            throw new BusinessException(Code.QUOTA_WALLET_UNAVAILABLE);
        }
        validateWallet(wallet);
        try {
            return new CreationBudgetPolicyDTO(1, wallet.getId(), maximumUnits, scopeHash);
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
    }

    /**
     * 按 Job -> 钱包 -> 预算顺序锁定生成收尾，随后 content 才能锁作品，避免启动/收尾反向加锁。
     *
     * @param lease 原 Worker 身份，允许取消但不允许过期或其他实例
     * @return 原预算；不启动调用或更改费用，撤权后仍可安全收尾已发生事实
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public QuotaBudgetSnapshotDTO lockGenerationFinish(JobExecutionLeaseDTO lease) {
        var job = jobService.requireExecutionLease(lease, true);
        var command = commandService.findCommandRef(job.workspaceId(), job.commandId());
        if (!BudgetedGenerationTypeEnum.isJob(job.type()) || command == null
                || !Objects.equals(BudgetedGenerationTypeEnum.commandForJob(job.type()), command.commandType())
                || !Objects.equals(command.operatorUserId(), job.userId())
                || command.quotaReservationId() == null || command.quotaReservationId() <= 0) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        var budget = lockBudget(job.workspaceId(), command.quotaReservationId(), false).budget();
        verifyPolicy(budget, command, policy(command));
        return budgetSnapshot(budget);
    }

    /**
     * 与生成 Job 终态在同一事务内收尾预算，不用当前成员权限抹去既有费用事实。
     *
     * @param workspaceId 服务端任务归属
     * @param jobId 已在调用者事务内终结的生成 Job，不能从未确认任务释放
     * @return 关闭或保留待核对的原预算；prepared 可释放，dispatched 转 unknown 不退款
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public QuotaBudgetSnapshotDTO finishGenerationBudget(Long workspaceId, Long jobId) {
        var job = jobService.findJobRef(jobId);
        if (job == null || !Objects.equals(job.workspaceId(), workspaceId) || !BudgetedGenerationTypeEnum.isJob(job.type())
                || !GENERATION_TERMINAL_STATUSES.contains(job.status())) {
            throw new BusinessException(Code.QUOTA_BUDGET_CONFLICT);
        }
        var command = commandService.findCommandRef(workspaceId, job.commandId());
        if (command == null || !Objects.equals(BudgetedGenerationTypeEnum.commandForJob(job.type()), command.commandType())
                || !Objects.equals(command.operatorUserId(), job.userId())
                || command.confirmedTime() == null || command.quotaReservationId() == null || command.quotaReservationId() <= 0) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        var locked = lockBudget(workspaceId, command.quotaReservationId(), false);
        var budget = locked.budget();
        verifyPolicy(budget, command, policy(command));
        if (budgetStatus(budget) == QuotaBudgetStatusEnum.CLOSED) {
            return budgetSnapshot(budget);
        }
        var steps = usageMapper.selectPage(new Page<TbUsageRecord>(1, MAX_STEPS + 1, false),
                Wrappers.<TbUsageRecord>lambdaQuery().eq(TbUsageRecord::getWorkspaceId, workspaceId)
                    .eq(TbUsageRecord::getQuotaReservationId, budget.getId()).orderByAsc(TbUsageRecord::getId)).getRecords();
        if (steps.size() > MAX_STEPS) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
        for (var ref : steps) {
            var step = usageMapper.lockStep(workspaceId, ref.getId());
            if (step == null || !Objects.equals(step.getJobId(), jobId)
                    || !Objects.equals(step.getCommandId(), command.commandId())
                    || !Objects.equals(step.getQuotaReservationId(), budget.getId())
                    || !Objects.equals(step.getCreateUserId(), job.userId())) {
                throw new BusinessException(Code.QUOTA_DATA_INVALID);
            }
            validateStep(step);
            var before = stepStatus(step);
            if (before == QuotaStepStatusEnum.PREPARED) {
                budget.setAllocatedUnits(amount(budget.getAllocatedUnits()).subtract(amount(step.getEstimatedCostUnits())));
                step.setStatus(QuotaStepStatusEnum.RELEASED.getValue());
                step.setResolvedTime(LocalDateTime.now());
                saveStep(step);
                audit(budget, step, RELEASE_ACTION, before.getValue(), step.getStatus());
            } else if (before == QuotaStepStatusEnum.DISPATCHED) {
                step.setStatus(QuotaStepStatusEnum.UNKNOWN.getValue());
                saveStep(step);
                audit(budget, step, UNKNOWN_ACTION, before.getValue(), step.getStatus());
            }
        }
        saveBudget(budget, job.userId());
        if (amount(budget.getAllocatedUnits()).signum() == 0) {
            return closeLockedBudget(locked, job.userId());
        }
        return budgetSnapshot(budget);
    }

    /**
     * 根据已确认的服务端创作策略预占整个预算，余额不足不创建预算或调用模型。
     *
     * @param context 明确空间及确认的原始操作者，复查 content.write
     * @param commandId 受控创作 Command；金额和钱包只能从冻结策略读取
     * @return 预算快照；相同 Command 幂等，不初始化钱包或赠送额度
     */
    @Transactional(rollbackFor = Exception.class)
    public QuotaBudgetSnapshotDTO reserve(WorkspaceRequestContext context, Long commandId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        var command = requireApproved(context, commandId);
        var policy = policy(command);
        var wallet = lockWallet(context.getWorkspaceId(), policy.walletId(), true);
        var existing = reservationMapper.selectOne(Wrappers.<TbQuotaReservation>lambdaQuery()
                .eq(TbQuotaReservation::getWorkspaceId, context.getWorkspaceId())
                .eq(TbQuotaReservation::getCommandId, commandId)
                .eq(TbQuotaReservation::getReservationType, RESERVATION_TYPE));
        if (existing != null) {
            verifyPolicy(existing, command, policy);
            return budgetSnapshot(existing);
        }
        if (available(wallet).compareTo(policy.maximumUnits()) < 0) {
            throw new BusinessException(Code.QUOTA_INSUFFICIENT);
        }
        var row = new TbQuotaReservation();
        row.setWorkspaceId(context.getWorkspaceId());
        row.setCommandId(commandId);
        row.setWalletId(wallet.getId());
        row.setReservationType(RESERVATION_TYPE);
        row.setEstimatedUnits(policy.maximumUnits());
        row.setReservedUnits(policy.maximumUnits());
        row.setAllocatedUnits(ZERO);
        row.setConsumedUnits(ZERO);
        row.setScopeHash(policy.scopeHash());
        row.setExempted(false);
        row.setExemptionReason("");
        row.setStatus(QuotaBudgetStatusEnum.RESERVED.getValue());
        row.setVersion(0L);
        row.setTraceId(command.traceId());
        row.setMetaJson("{}");
        row.setCreateUserId(context.getOperatorUserId());
        row.setUpdateUserId(context.getOperatorUserId());
        requireOne(reservationMapper.insert(row));
        wallet.setReservedUnits(amount(wallet.getReservedUnits()).add(policy.maximumUnits()));
        saveWallet(wallet, context.getOperatorUserId());
        ledger(wallet, row, null, HOLD_LEDGER, policy.maximumUnits());
        audit(row, null, RESERVE_ACTION, "", row.getStatus());
        return budgetSnapshot(row);
    }

    /**
     * 从预算中为一个 Job 步骤分配上限，重复输入只返回状态，不授予外部调用许可。
     *
     * @param lease 当前有效 Job 领取身份，不能来自 HTTP 请求
     * @param request AI Owner 已冻结的步骤输入和最大用量
     * @return 稳定步骤快照；相同键不同输入冲突，已结束步骤不重开
     */
    @Transactional(rollbackFor = Exception.class)
    public QuotaStepSnapshotDTO prepareStep(JobExecutionLeaseDTO lease, QuotaStepPrepareDTO request) {
        var context = requireLease(lease);
        if (request == null || !validator.validate(request).isEmpty()) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        if (request.textPolicy() != null && request.imagePolicy() != null
                || request.imagePolicy() != null && !ContentJobTypeEnum.supportsImageStep(lease.jobType(), request.stepKey())
                || request.imagePolicy() == null && ContentJobTypeEnum.isImageStepJob(lease.jobType())) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        var locked = lockBudget(context.getWorkspaceId(), request.reservationId(), true);
        var budget = locked.budget();
        requireOperator(context, budget);
        if (!Objects.equals(lease.commandId(), budget.getCommandId())
                || !Objects.equals(request.scopeHash(), budget.getScopeHash())) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        var command = requireApproved(context, budget.getCommandId());
        verifyPolicy(budget, command, policy(command));
        var existing = usageMapper.selectOne(Wrappers.<TbUsageRecord>lambdaQuery()
                .eq(TbUsageRecord::getWorkspaceId, context.getWorkspaceId()).eq(TbUsageRecord::getJobId, lease.jobId())
                .eq(TbUsageRecord::getStepKey, request.stepKey()));
        if (existing != null) {
            if (!Objects.equals(existing.getQuotaReservationId(), budget.getId())
                    || !Objects.equals(existing.getInputHash(), request.inputHash())
                    || amount(existing.getEstimatedCostUnits()).compareTo(amount(request.maximumUnits())) != 0
                    || !Objects.equals(existing.getProvider(), request.provider())
                    || !Objects.equals(existing.getModelName(), request.modelName())
                    || !Objects.equals(textPolicy(existing), request.textPolicy())
                    || !Objects.equals(imagePolicy(existing), request.imagePolicy())) {
                throw new BusinessException(Code.QUOTA_STEP_CONFLICT);
            }
            return stepSnapshot(existing);
        }
        requireOpen(budget);
        if (amount(budget.getReservedUnits()).subtract(amount(budget.getAllocatedUnits())).compareTo(request.maximumUnits()) < 0) {
            throw new BusinessException(Code.QUOTA_INSUFFICIENT);
        }
        Long count = usageMapper.selectCount(Wrappers.<TbUsageRecord>lambdaQuery()
                .eq(TbUsageRecord::getWorkspaceId, context.getWorkspaceId()).eq(TbUsageRecord::getQuotaReservationId, budget.getId()));
        if (count == null || count >= MAX_STEPS) {
            throw new BusinessException(Code.QUOTA_BUDGET_CONFLICT);
        }
        var step = new TbUsageRecord();
        step.setWorkspaceId(context.getWorkspaceId());
        step.setCommandId(budget.getCommandId());
        step.setJobId(lease.jobId());
        step.setQuotaReservationId(budget.getId());
        step.setStepKey(request.stepKey());
        step.setInputHash(request.inputHash());
        step.setModelPolicyId(request.imagePolicy() != null ? request.imagePolicy().policyId()
                : request.textPolicy() == null ? null : request.textPolicy().policyId());
        step.setModelConfigurationHash(request.imagePolicy() != null ? request.imagePolicy().configurationHash()
                : request.textPolicy() == null ? null : request.textPolicy().configurationHash());
        step.setUsageCategory(USAGE_CATEGORY);
        step.setUsageType(request.imagePolicy() == null ? USAGE_TYPE : IMAGE_USAGE_TYPE);
        step.setProvider(request.provider());
        step.setModelName(request.modelName());
        step.setUnit(CURRENCY);
        step.setQuantity(ZERO);
        step.setEstimatedCostUnits(amount(request.maximumUnits()));
        step.setActualCostUnits(ZERO);
        step.setSource(USAGE_SOURCE);
        step.setStatus(QuotaStepStatusEnum.PREPARED.getValue());
        step.setVersion(0L);
        step.setPayloadJson("{}");
        step.setMetaJson("{}");
        step.setTraceId(lease.traceId());
        step.setCreateUserId(context.getOperatorUserId());
        step.setUpdateUserId(context.getOperatorUserId());
        requireOne(usageMapper.insert(step));
        budget.setAllocatedUnits(amount(budget.getAllocatedUnits()).add(amount(request.maximumUnits())));
        saveBudget(budget, context.getOperatorUserId());
        audit(budget, step, PREPARE_ACTION, "", step.getStatus());
        return stepSnapshot(step);
    }

    /**
     * 原子允许一个 prepared 步骤开始一次调用；重复开始一律拒绝。
     *
     * @param lease 当前有效且未取消的 Job 领取身份
     * @param stepId 本 Job 的已分配步骤
     * @return 仅本次结果回填使用的内部凭证；短事务成功提交后才返回，不调用模型
     * @throws org.springframework.transaction.IllegalTransactionStateException 调用方仍持有事务时拒绝
     */
    @Transactional(propagation = Propagation.NEVER)
    public QuotaStepDispatchDTO beginStep(JobExecutionLeaseDTO lease, Long stepId) {
        // 不允许加入或挂起调用者未提交的事务，以免提前获得许可或持锁调用模型。
        var transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return transaction.execute(status -> dispatchStep(lease, stepId));
    }

    /** Job -> 钱包 -> 预算 -> 步骤依序加锁，等待锁后再次核实租约和权限。 */
    private QuotaStepDispatchDTO dispatchStep(JobExecutionLeaseDTO lease, Long stepId) {
        var context = requireLease(lease);
        var locked = lockStep(context.getWorkspaceId(), stepId, true);
        var step = locked.step();
        var budget = locked.budget();
        requireOperator(context, budget);
        var command = requireApproved(context, budget.getCommandId());
        verifyPolicy(budget, command, policy(command));
        if (!Objects.equals(step.getJobId(), lease.jobId()) || !Objects.equals(step.getCommandId(), lease.commandId())
                || stepStatus(step) != QuotaStepStatusEnum.PREPARED) {
            throw new BusinessException(Code.QUOTA_STEP_CONFLICT);
        }
        requireOpen(budget);
        requireLease(lease);
        step.setStatus(QuotaStepStatusEnum.DISPATCHED.getValue());
        step.setDispatchToken(UUID.randomUUID().toString());
        step.setDispatchedTime(LocalDateTime.now());
        saveStep(step);
        audit(budget, step, DISPATCH_ACTION, QuotaStepStatusEnum.PREPARED.getValue(), step.getStatus());
        return new QuotaStepDispatchDTO(step.getWorkspaceId(), step.getId(), step.getDispatchToken());
    }

    /**
     * 回填已发生调用的真实用量；撤权或旧租约失效不抹掉已发生事实，但此凭证不能启动新调用。
     *
     * @param dispatch 单次调用内部凭证，不接受用户自报
     * @param result AI Owner 依据真实回执/账单与冻结策略计算的用量证据
     * @return 结算状态；相同回执只结算一次，超步骤上限保存待核对事实，不自动超额扣费
     */
    @Transactional(rollbackFor = Exception.class)
    public QuotaStepSnapshotDTO settle(QuotaStepDispatchDTO dispatch, QuotaStepSettlementDTO result) {
        if (result == null || !validator.validate(result).isEmpty()) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        var locked = requireDispatch(dispatch);
        var budget = locked.budget();
        var step = locked.step();
        var textReceipt = receipt(step);
        var imageReceipt = imageReceipt(step);
        if ((textPolicy(step) != null && textReceipt == null)
                || (imagePolicy(step) != null && imageReceipt == null)
                || (textReceipt != null && !receiptHash(textReceipt).equals(result.evidenceHash()))
                || (imageReceipt != null && !imageReceiptHash(imageReceipt).equals(result.evidenceHash()))) {
            throw new BusinessException(Code.QUOTA_SETTLEMENT_CONFLICT);
        }
        if (imagePolicy(step) != null && (imageReceipt.assetId() == null
                || !IMAGE_UNIT.equals(result.unit())
                || amount(result.quantity()).compareTo(BigDecimal.ONE) != 0
                || amount(result.actualUnits()).compareTo(amount(step.getEstimatedCostUnits())) != 0)) {
            throw new BusinessException(Code.QUOTA_SETTLEMENT_CONFLICT);
        }
        var before = stepStatus(step);
        String evidence = json(new QuotaStepSettlementDTO(amount(result.actualUnits()), amount(result.quantity()),
                result.unit(), result.evidenceHash()));
        if (before == QuotaStepStatusEnum.SETTLED || before == QuotaStepStatusEnum.RECONCILIATION_REQUIRED) {
            if (!Objects.equals(parse(step.getPayloadJson(), QuotaStepSettlementDTO.class),
                    parse(evidence, QuotaStepSettlementDTO.class))) {
                throw new BusinessException(Code.QUOTA_SETTLEMENT_CONFLICT);
            }
            return stepSnapshot(step);
        }
        if (before != QuotaStepStatusEnum.DISPATCHED && before != QuotaStepStatusEnum.UNKNOWN) {
            throw new BusinessException(Code.QUOTA_STEP_CONFLICT);
        }
        BigDecimal actual = amount(result.actualUnits());
        step.setPayloadJson(evidence);
        step.setQuantity(amount(result.quantity()));
        step.setUnit(result.unit());
        step.setActualCostUnits(actual);
        if (actual.compareTo(amount(step.getEstimatedCostUnits())) > 0) {
            step.setStatus(QuotaStepStatusEnum.RECONCILIATION_REQUIRED.getValue());
            budget.setStatus(QuotaBudgetStatusEnum.RECONCILIATION_REQUIRED.getValue());
            // 保留全部已分配占用，不能通过报错丢失超额证据，也不能直接向用户扣除未确认的超额。
            saveBudget(budget, step.getCreateUserId());
        } else {
            budget.setAllocatedUnits(amount(budget.getAllocatedUnits()).subtract(amount(step.getEstimatedCostUnits())));
            budget.setReservedUnits(amount(budget.getReservedUnits()).subtract(actual));
            budget.setConsumedUnits(amount(budget.getConsumedUnits()).add(actual));
            budget.setConsumedTime(LocalDateTime.now());
            var wallet = locked.wallet();
            wallet.setReservedUnits(amount(wallet.getReservedUnits()).subtract(actual));
            wallet.setConsumedUnits(amount(wallet.getConsumedUnits()).add(actual));
            step.setStatus(QuotaStepStatusEnum.SETTLED.getValue());
            step.setResolvedTime(LocalDateTime.now());
            saveWallet(wallet, step.getCreateUserId());
            saveBudget(budget, step.getCreateUserId());
            ledger(wallet, budget, step, CONSUME_LEDGER, actual);
        }
        saveStep(step);
        audit(budget, step, SETTLE_ACTION, before.getValue(), step.getStatus());
        if (stepStatus(step) == QuotaStepStatusEnum.SETTLED && amount(budget.getAllocatedUnits()).signum() == 0
                && budgetStatus(budget) == QuotaBudgetStatusEnum.RESERVED) {
            var job = jobService.findJobRef(step.getJobId());
            if (job != null && Objects.equals(job.workspaceId(), budget.getWorkspaceId())
                    && BudgetedGenerationTypeEnum.isJob(job.type()) && GENERATION_TERMINAL_STATUSES.contains(job.status())) {
                closeLockedBudget(new LockedBudget(locked.wallet(), budget), step.getCreateUserId());
            }
        }
        return stepSnapshot(step);
    }

    /**
     * 将原调用的文本回执在独立于结算的短事务内持久化；先落回执，才允许 AI Owner 尝试核算。
     *
     * @param dispatch 原单次 dispatch 凭证；不复核新调用权限，不授予重发许可
     * @param receipt AI Owner 的无秘密终态观测，输入必须与步骤一致
     * @return 规范回执 SHA-256，供后续幂等结算绑定；相同回执幂等，不覆盖不同回执
     */
    @Transactional(rollbackFor = Exception.class)
    public String recordTextReceipt(QuotaStepDispatchDTO dispatch, QuotaTextReceiptDTO receipt) {
        if (receipt == null || !validator.validate(receipt).isEmpty()) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        var locked = requireDispatch(dispatch);
        var step = locked.step();
        var policy = textPolicy(step);
        if (!Objects.equals(step.getInputHash(), receipt.inputHash()) || policy == null
                || !Objects.equals(policy.policyId(), receipt.policyId())
                || !Objects.equals(policy.configurationHash(), receipt.configurationHash())) {
            throw new BusinessException(Code.QUOTA_STEP_CONFLICT);
        }
        String serialized = json(new TextReceiptEnvelope(RECEIPT_FORMAT_VERSION, receipt));
        if (serialized.length() > MAX_RECEIPT_CHARACTERS) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        var stored = receipt(step);
        if (stored != null) {
            if (!Objects.equals(stored, receipt)) {
                throw new BusinessException(Code.QUOTA_SETTLEMENT_CONFLICT);
            }
            return receiptHash(stored);
        }
        var before = stepStatus(step);
        if (before != QuotaStepStatusEnum.DISPATCHED && before != QuotaStepStatusEnum.UNKNOWN) {
            throw new BusinessException(Code.QUOTA_STEP_CONFLICT);
        }
        step.setMetaJson(serialized);
        step.setStatus(QuotaStepStatusEnum.UNKNOWN.getValue());
        saveStep(step);
        audit(locked.budget(), step, RECEIPT_ACTION, before.getValue(), step.getStatus());
        return receiptHash(receipt);
    }

    /**
     * 原调用者读取已保存回执以恢复结算，不触发模型、费用或新调用许可。
     *
     * @param dispatch 原 dispatch 身份
     * @return 已保存的文本回执，没有时为 null；不是用户可访问的凭证查询接口
     */
    @Transactional(rollbackFor = Exception.class)
    public QuotaTextReceiptDTO textReceipt(QuotaStepDispatchDTO dispatch) {
        return receipt(requireDispatch(dispatch).step());
    }

    /**
     * 在独立短事务中登记原图片观测及已归档资产；拒绝文本步骤或覆盖已有不同回执。
     *
     * @param dispatch 原步骤的唯一调用凭证
     * @param receipt 图片本地响应观测及可选可信资产，不含图片字节/Prompt
     * @return 回执摘要，只有完整有效原图可据此按冻结单价核算
     */
    @Transactional(rollbackFor = Exception.class)
    public String recordImageReceipt(QuotaStepDispatchDTO dispatch, QuotaImageReceiptDTO receipt) {
        if (receipt == null || !validator.validate(receipt).isEmpty()) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        var locked = requireDispatch(dispatch);
        var step = locked.step();
        var policy = imagePolicy(step);
        if (policy == null || !Objects.equals(step.getInputHash(), receipt.inputHash())
                || !Objects.equals(policy.policyId(), receipt.policyId())
                || !Objects.equals(policy.configurationHash(), receipt.configurationHash())
                || receipt.referenceQuotaUnits() != null
                    && amount(receipt.referenceQuotaUnits()).compareTo(amount(step.getEstimatedCostUnits())) != 0
                || (receipt.assetId() == null) != (receipt.assetChecksum() == null)
                || receipt.assetId() != null && (!receipt.evidence().completeResponseObserved()
                    || receipt.evidence().callStatus() != com.pip.studio.common.enums.ModelCallObservationStatusEnum.RETURNED
                    || !Objects.equals(receipt.assetChecksum(), receipt.evidence().imageHash())
                    || receipt.evidence().imageBytes() == null || receipt.evidence().responseHash() == null)) {
            throw new BusinessException(Code.QUOTA_STEP_CONFLICT);
        }
        String serialized = json(new ImageReceiptEnvelope(RECEIPT_FORMAT_VERSION, receipt));
        if (serialized.length() > MAX_RECEIPT_CHARACTERS) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        var stored = imageReceipt(step);
        if (stored != null) {
            if (!Objects.equals(stored, receipt)) {
                throw new BusinessException(Code.QUOTA_SETTLEMENT_CONFLICT);
            }
            return imageReceiptHash(stored);
        }
        var before = stepStatus(step);
        if (before != QuotaStepStatusEnum.DISPATCHED && before != QuotaStepStatusEnum.UNKNOWN) {
            throw new BusinessException(Code.QUOTA_STEP_CONFLICT);
        }
        step.setMetaJson(serialized);
        step.setStatus(QuotaStepStatusEnum.UNKNOWN.getValue());
        saveStep(step);
        audit(locked.budget(), step, RECEIPT_ACTION, before.getValue(), step.getStatus());
        return imageReceiptHash(receipt);
    }

    /**
     * 从持久化步骤读取图片回执；不发起请求或授予新的调用许可。
     *
     * @param dispatch 原调用身份
     * @return 图片回执，未持久化时为空
     */
    @Transactional(rollbackFor = Exception.class)
    public QuotaImageReceiptDTO imageReceipt(QuotaStepDispatchDTO dispatch) {
        return imageReceipt(requireDispatch(dispatch).step());
    }

    /**
     * 按冻结步骤键读取原图片账本；只供内容 Owner 恢复，不返回调度令牌或外部请求详情。
     *
     * @param lease 当前图片任务租约
     * @param reservationId 原预算
     * @param stepKey 冻结步骤键
     * @return 尚未准备时为空；已 dispatch 的状态不得据此取得再次调用许可
     */
    // 租约复核会锁 Job 行；此查询不能开启 PostgreSQL 只读事务。
    @Transactional(rollbackFor = Exception.class)
    public QuotaImageStepRecordDTO imageStep(JobExecutionLeaseDTO lease, Long reservationId, String stepKey) {
        if (lease == null || !ContentJobTypeEnum.supportsImageStep(lease.jobType(), stepKey)
                || reservationId == null || reservationId <= 0 || stepKey == null || !stepKey.matches(STEP_KEY_PATTERN)) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        requireLease(lease);
        var row = usageMapper.selectOne(Wrappers.<TbUsageRecord>lambdaQuery()
                .eq(TbUsageRecord::getWorkspaceId, lease.workspaceId())
                .eq(TbUsageRecord::getJobId, lease.jobId()).eq(TbUsageRecord::getStepKey, stepKey));
        if (row == null) return null;
        validateStep(row);
        if (!Objects.equals(row.getQuotaReservationId(), reservationId)
                || !Objects.equals(row.getCommandId(), lease.commandId()) || imagePolicy(row) == null) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
        return imageRecord(row);
    }

    /**
     * 仅对已归档完整图片回执恢复原调用凭证，用于核算原步骤；不能准备、dispatch 或再次请求模型。
     *
     * @param lease 当前图片 Job 租约
     * @param reservationId 原确认预算
     * @param stepKey 原冻结步骤键
     * @param inputHash 原单图输入摘要
     * @return 原 dispatch 凭证；无可核算回执时为空
     */
    @Transactional(rollbackFor = Exception.class)
    public QuotaStepDispatchDTO recordedImageDispatch(JobExecutionLeaseDTO lease, Long reservationId,
            String stepKey, String inputHash) {
        if (lease == null || !ContentJobTypeEnum.supportsImageStep(lease.jobType(), stepKey)
                || reservationId == null || reservationId <= 0 || stepKey == null || !stepKey.matches(STEP_KEY_PATTERN)
                || inputHash == null || !inputHash.matches(HASH_PATTERN)) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        var context = requireLease(lease);
        var row = usageMapper.selectOne(Wrappers.<TbUsageRecord>lambdaQuery()
                .eq(TbUsageRecord::getWorkspaceId, context.getWorkspaceId())
                .eq(TbUsageRecord::getJobId, lease.jobId()).eq(TbUsageRecord::getStepKey, stepKey));
        if (row == null) return null;
        var locked = lockStep(context.getWorkspaceId(), row.getId(), true);
        var step = locked.step();
        var budget = locked.budget();
        requireOperator(context, budget);
        var command = requireApproved(context, budget.getCommandId());
        verifyPolicy(budget, command, policy(command));
        if (!Objects.equals(budget.getId(), reservationId) || !Objects.equals(step.getJobId(), lease.jobId())
                || !Objects.equals(step.getCommandId(), lease.commandId())
                || !Objects.equals(step.getInputHash(), inputHash) || imagePolicy(step) == null
                || stepStatus(step) != QuotaStepStatusEnum.UNKNOWN) {
            throw new BusinessException(Code.QUOTA_STEP_CONFLICT);
        }
        var receipt = imageReceipt(step);
        if (receipt == null || receipt.assetId() == null
                || receipt.evidence().callStatus() != com.pip.studio.common.enums.ModelCallObservationStatusEnum.RETURNED
                || !receipt.evidence().completeResponseObserved()) {
            return null;
        }
        return new QuotaStepDispatchDTO(context.getWorkspaceId(), step.getId(), step.getDispatchToken());
    }

    /**
     * 读取原操作者已确认图片任务的有序步骤结果；未准备的步骤返回空位，绝不推断为免费。
     *
     * @param context 明确 Workspace 的内容读取成员
     * @param reservationId 原生成预算
     * @param jobId 原唯一生成 Job
     * @param stepKeys 冻结步骤顺序，最多二十张
     * @return 与冻结顺序等长的步骤列表，尚未执行位置为 null
     */
    @Transactional(readOnly = true)
    public List<QuotaImageStepRecordDTO> imageSteps(WorkspaceRequestContext context, Long reservationId,
            Long jobId, List<String> stepKeys) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        if (jobId == null || jobId <= 0 || stepKeys == null || stepKeys.isEmpty() || stepKeys.size() > MAX_IMAGE_STEPS
                || stepKeys.stream().anyMatch(key -> key == null || !key.matches(STEP_KEY_PATTERN))
                || stepKeys.stream().distinct().count() != stepKeys.size()) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        var budget = findBudget(context.getWorkspaceId(), reservationId);
        validateBudget(budget);
        requireOperator(context, budget);
        var job = jobService.findConfirmedJobRef(context, budget.getCommandId());
        if (job == null || !Objects.equals(job.jobId(), jobId)
                || !ContentJobTypeEnum.isImageStepJob(job.type())
                || stepKeys.stream().anyMatch(key -> !ContentJobTypeEnum.supportsImageStep(job.type(), key))) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
        var rows = usageMapper.selectList(Wrappers.<TbUsageRecord>lambdaQuery()
                .eq(TbUsageRecord::getWorkspaceId, context.getWorkspaceId())
                .eq(TbUsageRecord::getQuotaReservationId, reservationId)
                .eq(TbUsageRecord::getJobId, jobId).in(TbUsageRecord::getStepKey, stepKeys));
        Map<String, TbUsageRecord> found = rows.stream().collect(Collectors.toMap(TbUsageRecord::getStepKey, Function.identity(),
                (first, second) -> { throw new BusinessException(Code.QUOTA_DATA_INVALID); }));
        return stepKeys.stream().map(key -> {
            var row = found.get(key);
            if (row == null) return null;
            validateStep(row);
            if (!Objects.equals(row.getCommandId(), budget.getCommandId()) || imagePolicy(row) == null) {
                throw new BusinessException(Code.QUOTA_DATA_INVALID);
            }
            return imageRecord(row);
        }).toList();
    }

    /** 成功步骤必须有完整不可变图片回执，不能只凭状态字符串向用户报告成功。 */
    private QuotaImageStepRecordDTO imageRecord(TbUsageRecord row) {
        var snapshot = stepSnapshot(row);
        var receipt = imageReceipt(row);
        if (snapshot.status() == QuotaStepStatusEnum.SETTLED && (receipt == null || receipt.assetId() == null)
                || (snapshot.status() == QuotaStepStatusEnum.PREPARED || snapshot.status() == QuotaStepStatusEnum.RELEASED)
                    && receipt != null) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
        return new QuotaImageStepRecordDTO(snapshot, row.getInputHash(), receipt);
    }

    /**
     * 记录本次请求结果未知，保留占用；晚到真实回执仍可用原凭证结算。
     *
     * @param dispatch 原调用凭证，不能据此创建第二次调用
     * @return 持久化状态，已结算或已待核对时不回退
     */
    @Transactional(rollbackFor = Exception.class)
    public QuotaStepSnapshotDTO markUnknown(QuotaStepDispatchDTO dispatch) {
        var locked = requireDispatch(dispatch);
        var step = locked.step();
        if (stepStatus(step) == QuotaStepStatusEnum.DISPATCHED) {
            step.setStatus(QuotaStepStatusEnum.UNKNOWN.getValue());
            saveStep(step);
            audit(locked.budget(), step, UNKNOWN_ACTION, QuotaStepStatusEnum.DISPATCHED.getValue(), step.getStatus());
        }
        return stepSnapshot(step);
    }

    /**
     * 释放尚未获得调用许可的步骤，取消与 beginStep 使用同一预算锁，不能释放在途调用。
     *
     * @param context 明确空间及原始操作者，复查 content.write
     * @param stepId 待取消步骤；不要求旧 Worker 在线
     * @return released 或原 released 状态，不重开同键步骤、不退回已发生费用
     */
    @Transactional(rollbackFor = Exception.class)
    public QuotaStepSnapshotDTO releasePreparedStep(WorkspaceRequestContext context, Long stepId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        var locked = lockStep(context.getWorkspaceId(), stepId, false);
        requireOperator(context, locked.budget());
        var step = locked.step();
        if (stepStatus(step) == QuotaStepStatusEnum.RELEASED) {
            return stepSnapshot(step);
        }
        if (stepStatus(step) != QuotaStepStatusEnum.PREPARED) {
            throw new BusinessException(Code.QUOTA_STEP_CONFLICT);
        }
        var budget = locked.budget();
        budget.setAllocatedUnits(amount(budget.getAllocatedUnits()).subtract(amount(step.getEstimatedCostUnits())));
        step.setStatus(QuotaStepStatusEnum.RELEASED.getValue());
        step.setResolvedTime(LocalDateTime.now());
        saveBudget(budget, context.getOperatorUserId());
        saveStep(step);
        audit(budget, step, RELEASE_ACTION, QuotaStepStatusEnum.PREPARED.getValue(), step.getStatus());
        return stepSnapshot(step);
    }

    /**
     * 关闭无待处理步骤的预算并释放全部剩余额度，不依赖任务终态猜测是否收费。
     *
     * @param context 明确空间及原始操作者，复查 content.write
     * @param reservationId 创作预算 ID
     * @return closed 状态；存在 prepared/dispatched/unknown/待核对步骤时拒绝
     */
    @Transactional(rollbackFor = Exception.class)
    public QuotaBudgetSnapshotDTO close(WorkspaceRequestContext context, Long reservationId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        var locked = lockBudget(context.getWorkspaceId(), reservationId, false);
        var budget = locked.budget();
        requireOperator(context, budget);
        if (budgetStatus(budget) == QuotaBudgetStatusEnum.CLOSED) {
            return budgetSnapshot(budget);
        }
        requireOpen(budget);
        if (amount(budget.getAllocatedUnits()).signum() != 0) {
            throw new BusinessException(Code.QUOTA_BUDGET_CONFLICT);
        }
        return closeLockedBudget(locked, context.getOperatorUserId());
    }

    private QuotaBudgetSnapshotDTO closeLockedBudget(LockedBudget locked, Long operatorUserId) {
        var budget = locked.budget();
        requireOpen(budget);
        if (amount(budget.getAllocatedUnits()).signum() != 0) {
            throw new BusinessException(Code.QUOTA_BUDGET_CONFLICT);
        }
        BigDecimal released = amount(budget.getReservedUnits());
        var wallet = locked.wallet();
        wallet.setReservedUnits(amount(wallet.getReservedUnits()).subtract(released));
        budget.setReservedUnits(ZERO);
        budget.setStatus(QuotaBudgetStatusEnum.CLOSED.getValue());
        budget.setReleasedTime(LocalDateTime.now());
        saveWallet(wallet, operatorUserId);
        saveBudget(budget, operatorUserId);
        ledger(wallet, budget, null, RELEASE_LEDGER, released);
        audit(budget, null, CLOSE_ACTION, QuotaBudgetStatusEnum.RESERVED.getValue(), budget.getStatus());
        return budgetSnapshot(budget);
    }

    /**
     * 只读查询明确空间预算，不初始化钱包或释放占用。
     *
     * @param context 明确空间和有 content.read 的当前成员
     * @param reservationId 预算 ID
     * @return 当前数额，不是调用许可
     */
    public QuotaBudgetSnapshotDTO detail(WorkspaceRequestContext context, Long reservationId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        return budgetSnapshot(findBudget(context.getWorkspaceId(), reservationId));
    }

    private WorkspaceRequestContext requireLease(JobExecutionLeaseDTO lease) {
        var job = jobService.requireExecutionLease(lease, false);
        var context = WorkspaceRequestContext.builder().workspaceId(job.workspaceId()).operatorUserId(job.userId())
                .requestSource(USAGE_SOURCE).traceId(job.traceId()).build();
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        return context;
    }

    private CommandRefDTO requireApproved(WorkspaceRequestContext context, Long commandId) {
        var command = commandService.findCommandRef(context.getWorkspaceId(), commandId);
        if (command == null || !BudgetedGenerationTypeEnum.isCommand(command.commandType())
                || !Objects.equals(command.operatorUserId(), context.getOperatorUserId())
                || !COMMAND_APPROVED.equals(command.status()) || !Boolean.TRUE.equals(command.requiresConfirmation())
                || command.confirmedTime() == null) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        return command;
    }

    private CreationBudgetPolicyDTO policy(CommandRefDTO command) {
        var value = parse(command.policySnapshotJson(), CreationBudgetPolicyDTO.class);
        if (value == null || !validator.validate(value).isEmpty()) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        return value;
    }

    private void verifyPolicy(TbQuotaReservation budget, CommandRefDTO command, CreationBudgetPolicyDTO policy) {
        if (!Objects.equals(budget.getCommandId(), command.commandId())
                || !Objects.equals(budget.getCreateUserId(), command.operatorUserId())
                || !Objects.equals(budget.getWalletId(), policy.walletId())
                || !Objects.equals(budget.getScopeHash(), policy.scopeHash())
                || amount(budget.getEstimatedUnits()).compareTo(policy.maximumUnits()) != 0) {
            throw new BusinessException(Code.QUOTA_BUDGET_CONFLICT);
        }
    }

    private TbQuotaWallet lockWallet(Long workspaceId, Long walletId, boolean requireActive) {
        var wallet = walletMapper.lockWallet(workspaceId, walletId);
        if (wallet == null || !WALLET_TYPE.equals(wallet.getWalletType()) || !CURRENCY.equals(wallet.getCurrency())
                || (requireActive && !ACTIVE.equals(wallet.getStatus()))) {
            throw new BusinessException(Code.QUOTA_WALLET_UNAVAILABLE);
        }
        validateWallet(wallet);
        return wallet;
    }

    private LockedBudget lockBudget(Long workspaceId, Long reservationId, boolean requireActive) {
        var ref = findBudget(workspaceId, reservationId);
        var wallet = lockWallet(workspaceId, ref.getWalletId(), requireActive);
        var budget = reservationMapper.lockBudget(workspaceId, reservationId);
        if (budget == null || !Objects.equals(budget.getWalletId(), wallet.getId()) || !RESERVATION_TYPE.equals(budget.getReservationType())) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
        validateBudget(budget);
        if (amount(wallet.getReservedUnits()).compareTo(amount(budget.getReservedUnits())) < 0) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
        return new LockedBudget(wallet, budget);
    }

    private LockedStep lockStep(Long workspaceId, Long stepId, boolean requireActive) {
        var ref = findStep(workspaceId, stepId);
        var locked = lockBudget(workspaceId, ref.getQuotaReservationId(), requireActive);
        var step = usageMapper.lockStep(workspaceId, stepId);
        if (step == null || !Objects.equals(step.getQuotaReservationId(), locked.budget().getId())
                || !Objects.equals(step.getCommandId(), locked.budget().getCommandId())
                || !Objects.equals(step.getCreateUserId(), locked.budget().getCreateUserId())) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
        validateStep(step);
        return new LockedStep(locked.wallet(), locked.budget(), step);
    }

    private LockedStep requireDispatch(QuotaStepDispatchDTO dispatch) {
        if (dispatch == null || dispatch.workspaceId() == null || dispatch.dispatchToken() == null || dispatch.dispatchToken().isBlank()) {
            throw new BusinessException(Code.QUOTA_STEP_CONFLICT);
        }
        var locked = lockStep(dispatch.workspaceId(), dispatch.stepId(), false);
        if (!Objects.equals(locked.step().getDispatchToken(), dispatch.dispatchToken())) {
            throw new BusinessException(Code.QUOTA_STEP_CONFLICT);
        }
        return locked;
    }

    private TbQuotaReservation findBudget(Long workspaceId, Long id) {
        if (id == null || id <= 0) {
            throw new BusinessException(Code.QUOTA_BUDGET_NOT_FOUND);
        }
        var row = reservationMapper.selectOne(Wrappers.<TbQuotaReservation>lambdaQuery()
                .eq(TbQuotaReservation::getWorkspaceId, workspaceId).eq(TbQuotaReservation::getId, id)
                .eq(TbQuotaReservation::getReservationType, RESERVATION_TYPE));
        if (row == null) {
            throw new BusinessException(Code.QUOTA_BUDGET_NOT_FOUND);
        }
        return row;
    }

    private TbUsageRecord findStep(Long workspaceId, Long id) {
        if (id == null || id <= 0) {
            throw new BusinessException(Code.QUOTA_STEP_NOT_FOUND);
        }
        var row = usageMapper.selectOne(Wrappers.<TbUsageRecord>lambdaQuery()
                .eq(TbUsageRecord::getWorkspaceId, workspaceId).eq(TbUsageRecord::getId, id)
                .eq(TbUsageRecord::getUsageCategory, USAGE_CATEGORY));
        if (row == null || row.getQuotaReservationId() == null || row.getStepKey() == null) {
            throw new BusinessException(Code.QUOTA_STEP_NOT_FOUND);
        }
        return row;
    }

    private void requirePermission(WorkspaceRequestContext context, WorkspacePermissionEnum permission) {
        if (context == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), permission);
    }

    private void requireOperator(WorkspaceRequestContext context, TbQuotaReservation budget) {
        if (!Objects.equals(context.getOperatorUserId(), budget.getCreateUserId())) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
    }

    private void requireOpen(TbQuotaReservation budget) {
        if (budgetStatus(budget) != QuotaBudgetStatusEnum.RESERVED) {
            throw new BusinessException(Code.QUOTA_BUDGET_CONFLICT);
        }
    }

    private void saveWallet(TbQuotaWallet wallet, Long operator) {
        validateWallet(wallet);
        wallet.setUpdateUserId(operator);
        requireOne(walletMapper.updateAmounts(wallet, wallet.getVersion()));
        wallet.setVersion(wallet.getVersion() + 1);
    }

    private void saveBudget(TbQuotaReservation budget, Long operator) {
        validateBudget(budget);
        budget.setUpdateUserId(operator);
        requireOne(reservationMapper.updateBudget(budget, budget.getVersion()));
        budget.setVersion(budget.getVersion() + 1);
    }

    private void saveStep(TbUsageRecord step) {
        validateStep(step);
        step.setUpdateUserId(step.getCreateUserId());
        requireOne(usageMapper.updateStep(step, step.getVersion()));
        step.setVersion(step.getVersion() + 1);
    }

    private void validateWallet(TbQuotaWallet wallet) {
        amount(wallet.getBalanceUnits());
        amount(wallet.getReservedUnits());
        amount(wallet.getConsumedUnits());
        if (wallet.getVersion() == null || wallet.getVersion() < 0
                || wallet.getVersion() == Long.MAX_VALUE || available(wallet).signum() < 0) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
    }

    private void validateBudget(TbQuotaReservation row) {
        var maximum = amount(row.getEstimatedUnits());
        var remaining = amount(row.getReservedUnits());
        var allocated = amount(row.getAllocatedUnits());
        var consumed = amount(row.getConsumedUnits());
        var status = budgetStatus(row);
        if (maximum.signum() == 0 || row.getVersion() == null || row.getVersion() < 0 || row.getVersion() == Long.MAX_VALUE
                || !RESERVATION_TYPE.equals(row.getReservationType())
                || row.getScopeHash() == null || !row.getScopeHash().matches(HASH_PATTERN)
                || allocated.compareTo(remaining) > 0 || consumed.compareTo(maximum) > 0
                || (status == QuotaBudgetStatusEnum.CLOSED ? remaining.signum() != 0 || allocated.signum() != 0
                    : remaining.add(consumed).compareTo(maximum) != 0)) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
    }

    /** 拒绝损坏的步骤事实，避免空令牌、非法终态或负数分配进入钱包运算。 */
    private void validateStep(TbUsageRecord row) {
        textPolicy(row);
        imagePolicy(row);
        var maximum = amount(row.getEstimatedCostUnits());
        var actual = amount(row.getActualCostUnits());
        amount(row.getQuantity());
        var status = stepStatus(row);
        boolean notDispatched = status == QuotaStepStatusEnum.PREPARED || status == QuotaStepStatusEnum.RELEASED;
        boolean resolved = status == QuotaStepStatusEnum.SETTLED || status == QuotaStepStatusEnum.RELEASED;
        boolean hasToken = row.getDispatchToken() != null && !row.getDispatchToken().isBlank();
        if (!USAGE_CATEGORY.equals(row.getUsageCategory()) || maximum.signum() == 0
                || row.getVersion() == null || row.getVersion() < 0 || row.getVersion() == Long.MAX_VALUE
                || row.getInputHash() == null || !row.getInputHash().matches(HASH_PATTERN)
                || row.getStepKey() == null || !row.getStepKey().matches(STEP_KEY_PATTERN)
                || row.getJobId() == null || row.getJobId() <= 0
                || hasToken == notDispatched || (row.getDispatchedTime() != null) == notDispatched
                || (row.getResolvedTime() != null) != resolved
                || (status == QuotaStepStatusEnum.RECONCILIATION_REQUIRED
                    ? actual.compareTo(maximum) <= 0 : actual.compareTo(maximum) > 0)
                || (status != QuotaStepStatusEnum.SETTLED && status != QuotaStepStatusEnum.RECONCILIATION_REQUIRED
                    && (actual.signum() != 0 || amount(row.getQuantity()).signum() != 0))) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
    }

    private BigDecimal amount(BigDecimal value) {
        try {
            if (value == null || value.signum() < 0 || value.scale() > SCALE
                    || (long) value.precision() - value.scale() > PRECISION - SCALE) {
                throw new BusinessException(Code.QUOTA_DATA_INVALID);
            }
            var normalized = value.setScale(SCALE, RoundingMode.UNNECESSARY);
            if (normalized.precision() > PRECISION) {
                throw new BusinessException(Code.QUOTA_DATA_INVALID);
            }
            return normalized;
        } catch (ArithmeticException exception) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
    }

    private BigDecimal available(TbQuotaWallet wallet) {
        return amount(wallet.getBalanceUnits()).subtract(amount(wallet.getReservedUnits())).subtract(amount(wallet.getConsumedUnits()));
    }

    private void requireOne(int affected) {
        if (affected != 1) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
    }

    private QuotaBudgetStatusEnum budgetStatus(TbQuotaReservation row) {
        return Arrays.stream(QuotaBudgetStatusEnum.values()).filter(value -> value.getValue().equals(row.getStatus()))
                .findFirst().orElseThrow(() -> new BusinessException(Code.QUOTA_DATA_INVALID));
    }

    private QuotaStepStatusEnum stepStatus(TbUsageRecord row) {
        return Arrays.stream(QuotaStepStatusEnum.values()).filter(value -> value.getValue().equals(row.getStatus()))
                .findFirst().orElseThrow(() -> new BusinessException(Code.QUOTA_DATA_INVALID));
    }

    private QuotaBudgetSnapshotDTO budgetSnapshot(TbQuotaReservation row) {
        validateBudget(row);
        return new QuotaBudgetSnapshotDTO(row.getId(), row.getWorkspaceId(), row.getCommandId(), amount(row.getEstimatedUnits()),
                amount(row.getReservedUnits()), amount(row.getAllocatedUnits()), amount(row.getConsumedUnits()), budgetStatus(row));
    }

    private QuotaStepSnapshotDTO stepSnapshot(TbUsageRecord row) {
        validateStep(row);
        return new QuotaStepSnapshotDTO(row.getId(), row.getQuotaReservationId(), row.getJobId(), row.getStepKey(),
                amount(row.getEstimatedCostUnits()), amount(row.getActualCostUnits()), stepStatus(row));
    }

    private void ledger(TbQuotaWallet wallet, TbQuotaReservation budget, TbUsageRecord step, String type, BigDecimal units) {
        var row = new TbUsageLedger();
        row.setWorkspaceId(budget.getWorkspaceId());
        row.setCommandId(budget.getCommandId());
        row.setWalletId(wallet.getId());
        row.setQuotaReservationId(budget.getId());
        row.setUsageRecordId(step == null ? null : step.getId());
        row.setLedgerType(type);
        row.setAmountUnits(units);
        row.setBalanceAfterUnits(available(wallet));
        row.setReason(type);
        row.setTraceId(budget.getTraceId());
        row.setStatus(LEDGER_RECORDED);
        row.setMetaJson("{}");
        row.setCreateUserId(budget.getCreateUserId());
        row.setUpdateUserId(budget.getCreateUserId());
        requireOne(ledgerMapper.insert(row));
    }

    private void audit(TbQuotaReservation budget, TbUsageRecord step, String action, String before, String after) {
        var context = WorkspaceRequestContext.builder().workspaceId(budget.getWorkspaceId())
                .operatorUserId(budget.getCreateUserId()).requestSource(USAGE_SOURCE).traceId(budget.getTraceId()).build();
        var summary = JsonPayloads.objectNode().put("reservationId", budget.getId().toString());
        if (step != null) {
            summary.put("stepId", step.getId().toString());
        }
        auditLogService.recordWorkspaceExecutionAction(context, AUDIT_RESOURCE, budget.getId(), action, before, after,
                summary, budget.getCommandId(), step == null ? null : step.getJobId());
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
    }

    private <T> T parse(String json, Class<T> type) {
        if (json == null) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        try {
            return objectMapper.readerFor(type)
                    .with(objectMapper.getDeserializationConfig().without(MapperFeature.ALLOW_COERCION_OF_SCALARS))
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                    .with(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                    .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT).readValue(json);
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
    }

    private QuotaTextReceiptDTO receipt(TbUsageRecord step) {
        if (!USAGE_TYPE.equals(step.getUsageType())) {
            return null;
        }
        String metadata = step.getMetaJson();
        if (metadata == null || metadata.isBlank() || "{}".equals(metadata.strip())) {
            return null;
        }
        if (metadata.length() > MAX_RECEIPT_CHARACTERS) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
        var envelope = parse(metadata, TextReceiptEnvelope.class);
        var policy = textPolicy(step);
        if (envelope == null || envelope.schemaVersion() != RECEIPT_FORMAT_VERSION || policy == null
                || envelope.receipt() == null) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
        var receipt = envelope.receipt();
        if (!validator.validate(receipt).isEmpty()
                || !Objects.equals(receipt.inputHash(), step.getInputHash())
                || !Objects.equals(receipt.policyId(), policy.policyId())
                || !Objects.equals(receipt.configurationHash(), policy.configurationHash())) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
        return receipt;
    }

    /** 计费关键绑定使用专用列；空值只允许成对出现，不能由回执补写计价策略。 */
    private QuotaTextPolicyRefDTO textPolicy(TbUsageRecord step) {
        if (!USAGE_TYPE.equals(step.getUsageType())) {
            return null;
        }
        if (step.getModelPolicyId() == null && step.getModelConfigurationHash() == null) {
            return null;
        }
        var policy = new QuotaTextPolicyRefDTO(step.getModelPolicyId(), step.getModelConfigurationHash());
        if (!validator.validate(policy).isEmpty()) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
        return policy;
    }

    private QuotaImagePolicyRefDTO imagePolicy(TbUsageRecord step) {
        if (!IMAGE_USAGE_TYPE.equals(step.getUsageType())) {
            return null;
        }
        var policy = new QuotaImagePolicyRefDTO(step.getModelPolicyId(), step.getModelConfigurationHash());
        if (!validator.validate(policy).isEmpty()) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
        return policy;
    }

    private QuotaImageReceiptDTO imageReceipt(TbUsageRecord step) {
        if (!IMAGE_USAGE_TYPE.equals(step.getUsageType())) {
            return null;
        }
        String metadata = step.getMetaJson();
        if (metadata == null || metadata.isBlank() || "{}".equals(metadata.strip())) {
            return null;
        }
        if (metadata.length() > MAX_RECEIPT_CHARACTERS) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
        var envelope = parse(metadata, ImageReceiptEnvelope.class);
        var receipt = envelope == null ? null : envelope.receipt();
        var policy = imagePolicy(step);
        if (envelope == null || envelope.schemaVersion() != RECEIPT_FORMAT_VERSION || receipt == null
                || !validator.validate(receipt).isEmpty()
                || !Objects.equals(receipt.inputHash(), step.getInputHash())
                || !Objects.equals(receipt.policyId(), policy.policyId())
                || !Objects.equals(receipt.configurationHash(), policy.configurationHash())
                || (receipt.assetId() == null) != (receipt.assetChecksum() == null)
                || receipt.assetId() != null && (!receipt.evidence().completeResponseObserved()
                    || !Objects.equals(receipt.assetChecksum(), receipt.evidence().imageHash()))) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
        return receipt;
    }

    private String imageReceiptHash(QuotaImageReceiptDTO receipt) {
        try {
            return DigestUtil.sha256Hex(objectMapper.writer().with(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                    .writeValueAsString(new ImageReceiptEnvelope(RECEIPT_FORMAT_VERSION, receipt)));
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
    }

    private String receiptHash(QuotaTextReceiptDTO receipt) {
        try {
            return DigestUtil.sha256Hex(objectMapper.writer().with(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                    .writeValueAsString(new TextReceiptEnvelope(RECEIPT_FORMAT_VERSION, receipt)));
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.QUOTA_DATA_INVALID);
        }
    }

    /** 只保留白名单回执，不放原文、费用推测或新的业务状态。 */
    private record TextReceiptEnvelope(int schemaVersion, QuotaTextReceiptDTO receipt) {
    }

    /** 图片结果只有落库的原图引用能支撑固定单价，未知结果仍占用预算。 */
    private record ImageReceiptEnvelope(int schemaVersion, QuotaImageReceiptDTO receipt) {
    }

    /** 钱包先于预算加锁，调用期间不保留这些实体。 */
    private record LockedBudget(TbQuotaWallet wallet, TbQuotaReservation budget) {
    }

    /** 同一预算锁串行化步骤状态，禁止跨事务或外部调用持有。 */
    private record LockedStep(TbQuotaWallet wallet, TbQuotaReservation budget, TbUsageRecord step) {
    }
}
