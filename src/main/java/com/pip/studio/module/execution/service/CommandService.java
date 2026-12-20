package com.pip.studio.module.execution.service;

import com.pip.studio.module.execution.model.dto.CommandDetail;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.ConfirmedActionIntentDTO;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.pip.studio.common.util.JsonPayloads;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.enums.AccountCommandTypeEnum;
import com.pip.studio.common.enums.AccountJobTypeEnum;
import com.pip.studio.common.enums.ContentCommandTypeEnum;
import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.common.enums.PublishCommandTypeEnum;
import com.pip.studio.module.execution.model.dto.ConfirmedCreationIntentDTO;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.billing.service.BillingService;
import com.pip.studio.module.billing.model.dto.QuotaReservationRefDTO;
import com.pip.studio.module.billing.model.dto.CreationBudgetPolicyDTO;
import com.pip.studio.module.execution.model.dto.WorkspaceCreationPolicyDTO;
import com.pip.studio.module.billing.model.dto.QuotaBudgetSnapshotDTO;
import com.pip.studio.common.enums.ContentJobTypeEnum;
import com.pip.studio.module.execution.model.form.CommandConfirmForm;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.model.vo.CommandConfirmationVO;
import com.pip.studio.module.execution.model.vo.CommandDetailVO;
import com.pip.studio.module.execution.model.vo.CommandVO;
import com.pip.studio.module.execution.entity.TbCommandConfirmation;
import com.pip.studio.module.execution.mapper.TbCommandConfirmationMapper;
import com.pip.studio.module.execution.entity.TbCommandRequest;
import com.pip.studio.module.execution.mapper.TbCommandRequestMapper;
import com.pip.studio.module.execution.model.vo.JobVO;
import com.pip.studio.module.operation.service.OperatingBriefService;
import com.pip.studio.module.operation.model.dto.OperatingBriefSnapshotRefDTO;
import com.pip.studio.module.publish.model.dto.PublishPlanExecutionSummaryDTO;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * Command 统一入口用例服务。
 */
@Service
@RequiredArgsConstructor
public class CommandService {
    /** 仅供助手确认后使用的本机文本调用。 */
    public static final String ASSISTANT_LOCAL = "agent.local_text";
    /** 明确列举不调用模型的助手操作。不得用来源字段或前缀替代白名单。 */
    private static final java.util.Set<String> ASSISTANT_ACTIONS = java.util.Set.of(
            "agent.clear_history", "agent.creation_preview", "agent.publish_preview",
            "agent.list_hotspots", "agent.list_recent", "agent.account_status");


    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    /** 历史贴图规划的独立结果协议，不将同步执行误认为无 Job 即可重试。 */
    private static final String LEGACY_STICKER_PHASE = "legacyStickerPlanPhase";
    /** 历史贴图规划的唯一命令类型。 */
    private static final String LEGACY_STICKER_COMMAND = "content.generate_sticker_post";
    /** 旧贴图单张生图结果协议，阻止同一 Command 再次调用收费模型。 */
    private static final String LEGACY_STICKER_IMAGE_PHASE = "legacyStickerImagePhase";
    /** 旧贴图单张生图命令类型。 */
    private static final String LEGACY_STICKER_IMAGE_COMMAND = "content.generate_media";
    /** 新冻结请求以十进制字符串无损保存的旧贴图规划 ID 字段。 */
    private static final List<String> LEGACY_STICKER_PLAN_ID_FIELDS =
            List.of("contentItemId", "publishPackageId", "sourceContentItemId");

    public static final String STATUS_APPROVED = "approved";
    public static final String STATUS_AWAITING_CONFIRMATION = "awaitingConfirmation";
    public static final String STATUS_CANCELED = "canceled";
    /** 受控动作与业务事实已在同一事务中成功提交。 */
    public static final String STATUS_SUCCEEDED = "succeeded";
    /** 已确认动作失败；重新执行须创建新的确认，不能隐式重放外部操作。 */
    public static final String STATUS_FAILED = "failed";
    private static final String LEGACY_STATUS_PENDING_CONFIRMATION = "pendingConfirmation";
    public static final String CONFIRMATION_PENDING = "pending";
    public static final String CONFIRMATION_CONFIRMED = "confirmed";
    public static final String CONFIRMATION_REJECTED = "rejected";
    /** Command 幂等创建的数据库事务锁命名空间；同空间同键跨账号也必须串行。 */
    private static final String CREATION_LOCK_PREFIX = "command-create:";
    /** 创作 Command 只存冻结引用，限制引用 JSON 的字符数，不在此保存正文。 */
    private static final int MAX_CREATION_REQUEST_LENGTH = 8192;
    /** 创作确认的稳定请求键格式，长度 8 至 128 字符。 */
    private static final String CREATION_IDEMPOTENCY_PATTERN = "[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}";

    private final TbCommandRequestMapper commandRequestMapper;
    private final TbCommandConfirmationMapper commandConfirmationMapper;
    private final TbJobMapper jobMapper;
    private final WorkspaceService workspaceApplicationService;
    private final AuditLogService auditLogApplicationService;
    private final OperatingBriefService operatingBriefApplicationService;
    private final BillingService billingApplicationService;

    /**
     * 创建 Command。存在相同幂等键时返回已有记录。
     *
     * @param context 工作空间上下文
     * @param request 创建请求
     * @return Command 请求记录
     */
    @Transactional(rollbackFor = Exception.class)
    public TbCommandRequest createCommand(WorkspaceRequestContext context, CommandCreateForm request) {
        requireWorkspaceMember(context);
        if (request == null || request.getCommandType() == null || request.getCommandType().isBlank()
                || !context.getWorkspaceId().equals(request.getWorkspaceId())) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (com.pip.studio.common.enums.AdminCommandTypeEnum.isOwnerAction(request.getCommandType().trim())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        requireActionPermission(context, request.getCommandType().trim());
        String idempotencyKey = blankDefault(request.getIdempotencyKey(), "");
        if (!idempotencyKey.isBlank()) {
            jobMapper.lockHotspotChannelJob(CREATION_LOCK_PREFIX + context.getWorkspaceId() + ":" + idempotencyKey);
            TbCommandRequest existing = findByIdempotencyKey(context.getWorkspaceId(), idempotencyKey);
            if (existing != null) {
                if (!Objects.equals(existing.getCommandType(), request.getCommandType().trim())
                        || !Objects.equals(existing.getOperatorUserId(), context.getOperatorUserId())) {
                    throw new BusinessException(Code.COMMAND_STATUS_INVALID);
                }
                ensureQuotaReservation(context, existing);
                return existing;
            }
        }

        String commandType = request.getCommandType().trim();
        // 请求体的来源只是历史表单字段，不能获得服务端定时任务的免确认资格。
        String commandSource = blankDefault(context.getRequestSource(), "web");
        String riskLevel = resolveRiskLevel(commandType, request.getRiskLevel());
        boolean requiresConfirmation = Boolean.TRUE.equals(request.getRequiresConfirmation())
                || requiresConfirmationByPolicy(commandType, riskLevel, commandSource);
        String status = requiresConfirmation ? STATUS_AWAITING_CONFIRMATION : STATUS_APPROVED;
        Long operatingBriefSnapshotId = resolveOperatingBriefSnapshotId(context, request);
        TbCommandRequest command = new TbCommandRequest();
        command.setWorkspaceId(context.getWorkspaceId());
        command.setOperatorUserId(context.getOperatorUserId());
        command.setActivePlatformAccountId(request.getActivePlatformAccountId() == null
                ? context.getActivePlatformAccountId()
                : request.getActivePlatformAccountId());
        command.setCommandType(commandType);
        command.setCommandSource(commandSource);
        command.setIdempotencyKey(idempotencyKey);
        command.setStatus(status);
        command.setRiskLevel(riskLevel);
        command.setRequiresConfirmation(requiresConfirmation);
        command.setRequestJson(normalizeJson(request.getRequestJson(), "requestJson"));
        command.setOperatingBriefSnapshotId(operatingBriefSnapshotId);
        command.setPolicySnapshotJson(normalizeJson(request.getPolicySnapshotJson(), "policySnapshotJson"));
        command.setQuotaReservationId(0L);
        command.setResultJson("{}");
        command.setErrorCode("");
        command.setErrorMessage("");
        command.setTraceId(blankDefault(context.getTraceId(), ""));
        command.setMetaJson(normalizeJson(request.getMetaJson(), "metaJson"));
        command.setCreateUserId(context.getOperatorUserId());
        command.setUpdateUserId(context.getOperatorUserId());
        commandRequestMapper.insert(command);

        ensureQuotaReservation(context, command);

        if (requiresConfirmation) {
            createPendingConfirmation(context, command);
        }
        recordAudit(context, command, null, status, "command.create");
        return command;
    }

    /**
     * 创建 Command 并返回 HTTP 展示对象。
     *
     * @param context 工作空间上下文
     * @param request 创建请求
     * @return Command 响应
     */
    @Transactional(rollbackFor = Exception.class)
    public CommandVO createCommandResponse(WorkspaceRequestContext context, CommandCreateForm request) {
        if (request != null && (ASSISTANT_ACTIONS.contains(blankDefault(request.getCommandType(), "").trim())
                || ASSISTANT_LOCAL.equals(blankDefault(request.getCommandType(), "").trim())
                || OperationImportJobService.COMMAND.equals(blankDefault(request.getCommandType(), "").trim())
                || blankDefault(request.getIdempotencyKey(), "").trim().startsWith(OperationImportJobService.PREFIX)
                || blankDefault(request.getIdempotencyKey(), "").startsWith("pip-assistant:")
                || AccountCommandTypeEnum.isOwnerAction(blankDefault(request.getCommandType(), ""))
                || BudgetedGenerationTypeEnum.isCommand(blankDefault(request.getCommandType(), ""))
                || PublishCommandTypeEnum.isOwnerAction(blankDefault(request.getCommandType(), "")))) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return toCommandVO(createCommand(context, request));
    }

    /**
     * 创建 Command 并返回 Command ID，供跨模块业务服务避免依赖 execution 实体。
     *
     * @param context 工作空间上下文
     * @param request 创建请求
     * @return Command ID
     */
    @Transactional(rollbackFor = Exception.class)
    public Long createCommandId(WorkspaceRequestContext context, CommandCreateForm request) {
        TbCommandRequest command = createCommand(context, request);
        return command == null ? null : command.getId();
    }

    /**
     * 创建 Command 并返回跨模块引用快照，供业务服务避免依赖 execution 实体。
     *
     * @param context 工作空间上下文
     * @param request 创建请求
     * @return Command 引用快照
     */
    @Transactional(rollbackFor = Exception.class)
    public CommandRefDTO createCommandRef(WorkspaceRequestContext context, CommandCreateForm request) {
        return ExecutionRefs.toCommandRef(createCommand(context, request));
    }

    /**
     * 永久占用一次旧贴图规划；结果未知时保留原键，不重试模型或费用动作。
     *
     * @param context 当前空间和操作者
     * @param commandId 原命令 ID
     * @param accountId 规划账号 ID
     * @param input 已标准化的完整请求输入，不含 Command ID
     * @return 已完成时返回原响应，首次占用返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public JsonNode claimLegacyStickerPlan(WorkspaceRequestContext context, Long commandId, Long accountId, JsonNode input) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null
                || commandId == null || input == null || !input.isObject()) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        TbCommandRequest command = commandRequestMapper.lockLegacyStickerCommand(context.getWorkspaceId(), commandId, LEGACY_STICKER_COMMAND);
        requireLegacyStickerIdentity(command, context, accountId);
        requireBoundLegacyStickerClaimAccount(command, accountId);
        JsonNode request = JsonPayloads.parseJson(command.getRequestJson());
        // 旧前端仅冻结少量字段，不能证明正文、资料和图片相同；历史命令只能人工核对。
        if (request == null || !input.equals(normalizeLegacyStickerPlanIds(request.path("stickerPlanInput")))) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID, "原贴图规划输入无法核对，请保留原请求并在任务中心核实结果");
        }
        JsonNode result = JsonPayloads.parseJson(command.getResultJson());
        if (result != null && "completed".equals(result.path(LEGACY_STICKER_PHASE).asText())
                && STATUS_SUCCEEDED.equals(command.getStatus())
                && result.path("response").isObject()) {
            return result.path("response");
        }
        if (!STATUS_APPROVED.equals(command.getStatus()) || result == null || !result.isObject() || !result.isEmpty()) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID, "贴图规划已执行或结果未知，请核对原请求，不要自动重试");
        }
        ObjectNode claimed = OBJECT_MAPPER.createObjectNode();
        claimed.put(LEGACY_STICKER_PHASE, "executing");
        int changed = commandRequestMapper.update(null, new LambdaUpdateWrapper<TbCommandRequest>()
                .eq(TbCommandRequest::getWorkspaceId, context.getWorkspaceId())
                .eq(TbCommandRequest::getId, commandId)
                .eq(TbCommandRequest::getStatus, STATUS_APPROVED)
                .eq(TbCommandRequest::getResultJson, command.getResultJson())
                .set(TbCommandRequest::getResultJson, claimed.toString())
                .set(TbCommandRequest::getUpdateUserId, context.getOperatorUserId())
                .set(TbCommandRequest::getUpdateTime, LocalDateTime.now()));
        if (changed != 1) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return null;
    }

    private JsonNode normalizeLegacyStickerPlanIds(JsonNode frozen) {
        if (!(frozen instanceof ObjectNode object)) return frozen;
        ObjectNode normalized = object.deepCopy();
        for (String field : LEGACY_STICKER_PLAN_ID_FIELDS) {
            JsonNode value = normalized.get(field);
            if (value == null || !value.isTextual()) continue;
            String text = value.textValue();
            if (!text.matches("[1-9][0-9]{0,18}")) return frozen;
            try {
                normalized.put(field, Long.parseLong(text));
            } catch (NumberFormatException exception) {
                return frozen;
            }
        }
        return normalized;
    }

    /**
     * 保存旧贴图规划的最终响应；资产/账本写入失败时保留 executing 供只读核对。
     *
     * @param context 当前空间和操作者
     * @param commandId 原命令 ID
     * @param accountId 规划账号 ID
     * @param response 已保存作品的完整响应
     */
    @Transactional(rollbackFor = Exception.class)
    public void completeLegacyStickerPlan(WorkspaceRequestContext context, Long commandId, Long accountId, JsonNode response) {
        if (context == null || commandId == null || response == null || !response.isObject()
                || !response.path("plan").isObject() || response.path("contentItemId").asLong(0) <= 0) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        TbCommandRequest command = commandRequestMapper.lockLegacyStickerCommand(context.getWorkspaceId(), commandId, LEGACY_STICKER_COMMAND);
        requireLegacyStickerIdentity(command, context, accountId);
        JsonNode current = JsonPayloads.parseJson(command.getResultJson());
        if (!STATUS_APPROVED.equals(command.getStatus()) || current == null
                || !"executing".equals(current.path(LEGACY_STICKER_PHASE).asText())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        ObjectNode result = OBJECT_MAPPER.createObjectNode();
        result.put(LEGACY_STICKER_PHASE, "completed");
        result.set("response", response.deepCopy());
        int changed = commandRequestMapper.update(null, new LambdaUpdateWrapper<TbCommandRequest>()
                .eq(TbCommandRequest::getWorkspaceId, context.getWorkspaceId())
                .eq(TbCommandRequest::getId, commandId)
                .eq(TbCommandRequest::getStatus, STATUS_APPROVED)
                .eq(TbCommandRequest::getResultJson, command.getResultJson())
                .set(TbCommandRequest::getResultJson, result.toString())
                .set(TbCommandRequest::getStatus, STATUS_SUCCEEDED)
                .set(TbCommandRequest::getUpdateUserId, context.getOperatorUserId())
                .set(TbCommandRequest::getUpdateTime, LocalDateTime.now()));
        if (changed != 1) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
    }

    /**
     * 按原输入摘要占用旧贴图单张生图 Command；已完成时只读回放，不再次调用模型。
     *
     * @param context 原工作空间和操作者
     * @param commandId 原生图命令
     * @param accountId 原平台账号
     * @param input 包含作品、比例和提示词摘要的冻结输入
     * @return 已完成的响应，首次占用返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public JsonNode claimLegacyStickerImage(WorkspaceRequestContext context, Long commandId, Long accountId, JsonNode input) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null
                || commandId == null || input == null || !input.isObject()) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        TbCommandRequest command = commandRequestMapper.lockLegacyStickerCommand(context.getWorkspaceId(), commandId, LEGACY_STICKER_IMAGE_COMMAND);
        requireLegacyStickerImageInput(command, context, accountId, input);
        JsonNode result = JsonPayloads.parseJson(command.getResultJson());
        if (result != null && "completed".equals(result.path(LEGACY_STICKER_IMAGE_PHASE).asText())
                && STATUS_SUCCEEDED.equals(command.getStatus()) && result.path("response").isObject()) {
            return result.path("response");
        }
        if (!STATUS_APPROVED.equals(command.getStatus()) || result == null || !result.isObject() || !result.isEmpty()) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID, "生图已执行或结果未知，请核对原请求，不要自动重试");
        }
        ObjectNode claimed = OBJECT_MAPPER.createObjectNode();
        claimed.put(LEGACY_STICKER_IMAGE_PHASE, "executing");
        int changed = commandRequestMapper.update(null, new LambdaUpdateWrapper<TbCommandRequest>()
                .eq(TbCommandRequest::getWorkspaceId, context.getWorkspaceId())
                .eq(TbCommandRequest::getId, commandId)
                .eq(TbCommandRequest::getStatus, STATUS_APPROVED)
                .eq(TbCommandRequest::getResultJson, command.getResultJson())
                .set(TbCommandRequest::getResultJson, claimed.toString())
                .set(TbCommandRequest::getUpdateUserId, context.getOperatorUserId())
                .set(TbCommandRequest::getUpdateTime, LocalDateTime.now()));
        if (changed != 1) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return null;
    }

    /**
     * 模型当前不可用时只读核对原贴图生图结果，不占用未开始的 Command。
     *
     * @param context 原工作空间和操作者
     * @param commandId 原生图命令
     * @param accountId 原平台账号
     * @param input 原请求冻结输入
     * @return 已完成响应；原命令尚未执行时返回 null，未知状态拒绝回放
     */
    public JsonNode replayLegacyStickerImage(WorkspaceRequestContext context, Long commandId, Long accountId, JsonNode input) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null
                || commandId == null || input == null || !input.isObject()) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        TbCommandRequest command = requireCommand(context.getWorkspaceId(), commandId);
        requireLegacyStickerImageInput(command, context, accountId, input);
        JsonNode result = JsonPayloads.parseJson(command.getResultJson());
        if (result != null && "completed".equals(result.path(LEGACY_STICKER_IMAGE_PHASE).asText())
                && STATUS_SUCCEEDED.equals(command.getStatus()) && result.path("response").isObject()) {
            return result.path("response");
        }
        if (STATUS_APPROVED.equals(command.getStatus()) && result != null && result.isObject() && result.isEmpty()) {
            return null;
        }
        throw new BusinessException(Code.COMMAND_STATUS_INVALID, "生图已执行或结果未知，请核对原请求，不要自动重试");
    }

    private void requireLegacyStickerImageInput(TbCommandRequest command, WorkspaceRequestContext context,
                                                Long accountId, JsonNode input) {
        requireLegacyStickerIdentity(command, context, accountId, LEGACY_STICKER_IMAGE_COMMAND);
        requireBoundLegacyStickerClaimAccount(command, accountId);
        JsonNode request = JsonPayloads.parseJson(command.getRequestJson());
        if (request == null || !matchesLegacyStickerImageInput(input, request.path("stickerImageInput"))) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID, "原生图输入无法核对，请在任务中心核实结果，不要重复生成");
        }
    }

    private boolean matchesLegacyStickerImageInput(JsonNode input, JsonNode stored) {
        if (input.equals(stored)) {
            return true;
        }
        if (!input.isObject() || !stored.isObject()) {
            return false;
        }
        JsonNode currentId = input.path("contentItemId");
        JsonNode storedId = stored.path("contentItemId");
        if (!currentId.isTextual() || !storedId.isIntegralNumber()
                || !currentId.textValue().equals(storedId.asText())) {
            return false;
        }
        ObjectNode normalized = ((ObjectNode) stored).deepCopy();
        normalized.set("contentItemId", currentId);
        return input.equals(normalized);
    }

    /**
     * 保存单张生图最终结果；模型、素材或费用状态未知时保留 executing 供人工核对。
     *
     * @param context 原工作空间和操作者
     * @param commandId 原生图命令
     * @param accountId 原平台账号
     * @param response 已落素材后的生图响应
     */
    @Transactional(rollbackFor = Exception.class)
    public void completeLegacyStickerImage(WorkspaceRequestContext context, Long commandId, Long accountId, JsonNode response) {
        if (context == null || commandId == null || response == null || !response.isObject()
                || response.path("url").asText("").isBlank()) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        TbCommandRequest command = commandRequestMapper.lockLegacyStickerCommand(context.getWorkspaceId(), commandId, LEGACY_STICKER_IMAGE_COMMAND);
        requireLegacyStickerIdentity(command, context, accountId, LEGACY_STICKER_IMAGE_COMMAND);
        JsonNode current = JsonPayloads.parseJson(command.getResultJson());
        if (!STATUS_APPROVED.equals(command.getStatus()) || current == null
                || !"executing".equals(current.path(LEGACY_STICKER_IMAGE_PHASE).asText())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        ObjectNode result = OBJECT_MAPPER.createObjectNode();
        result.put(LEGACY_STICKER_IMAGE_PHASE, "completed");
        result.set("response", response.deepCopy());
        int changed = commandRequestMapper.update(null, new LambdaUpdateWrapper<TbCommandRequest>()
                .eq(TbCommandRequest::getWorkspaceId, context.getWorkspaceId())
                .eq(TbCommandRequest::getId, commandId)
                .eq(TbCommandRequest::getStatus, STATUS_APPROVED)
                .eq(TbCommandRequest::getResultJson, command.getResultJson())
                .set(TbCommandRequest::getResultJson, result.toString())
                .set(TbCommandRequest::getStatus, STATUS_SUCCEEDED)
                .set(TbCommandRequest::getUpdateUserId, context.getOperatorUserId())
                .set(TbCommandRequest::getUpdateTime, LocalDateTime.now()));
        if (changed != 1) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
    }

    private void requireLegacyStickerIdentity(TbCommandRequest command, WorkspaceRequestContext context, Long accountId) {
        requireLegacyStickerIdentity(command, context, accountId, LEGACY_STICKER_COMMAND);
    }

    private void requireLegacyStickerIdentity(TbCommandRequest command, WorkspaceRequestContext context, Long accountId, String commandType) {
        if (command == null || !Objects.equals(command.getOperatorUserId(), context.getOperatorUserId())
                || !commandType.equals(command.getCommandType())
                || command.getActivePlatformAccountId() != null && command.getActivePlatformAccountId() != 0L
                    && !Objects.equals(command.getActivePlatformAccountId(), accountId)) {
            throw new BusinessException(Code.COMMAND_NOT_FOUND);
        }
    }

    private void requireBoundLegacyStickerClaimAccount(TbCommandRequest command, Long accountId) {
        // 历史未绑定账号的请求只允许原键只读核对，不能据当前激活账号重入模型。
        if (accountId == null || accountId <= 0
                || !Objects.equals(command.getActivePlatformAccountId(), accountId)) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID,
                    "原贴图请求未绑定可核实的账号，请保留原请求并在任务中心核对结果");
        }
    }

    /**
     * 为 Owner 模块创建必须人工确认的动作，不让跨模块调用依赖 HTTP Form。
     *
     * @param context 空间和真实操作者
     * @param intent Owner 冻结的目标及无秘密输入，同幂等键不得复用于不同动作
     * @return 待确认或同一意图的已有 Command 引用；不执行业务副作用
     */
    @Transactional(rollbackFor = Exception.class)
    public CommandRefDTO createConfirmedActionRef(WorkspaceRequestContext context, ConfirmedActionIntentDTO intent) {
        requireWorkspaceMember(context);
        boolean planExecution = intent != null
                && PublishCommandTypeEnum.PLAN_EXECUTE.getValue().equals(intent.commandType());
        if (intent == null || intent.commandType() == null || intent.commandType().isBlank()
                || (!planExecution && (intent.accountId() == null || intent.accountId() <= 0))
                || intent.idempotencyKey() == null || intent.idempotencyKey().isBlank()
                || JsonPayloads.parseJson(intent.requestJson()) == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        requireActionPermission(context, intent.commandType());
        CommandCreateForm form = new CommandCreateForm();
        form.setWorkspaceId(context.getWorkspaceId());
        form.setCommandType(intent.commandType());
        form.setActivePlatformAccountId(planExecution ? null : intent.accountId());
        form.setIdempotencyKey(intent.idempotencyKey());
        form.setRequiresConfirmation(true);
        form.setRiskLevel("high");
        form.setRequestJson(intent.requestJson());
        // 计划级确认不能继承请求上下文中可能存在的激活账号。
        CommandRefDTO created = createCommandRef(context.toBuilder()
                .activePlatformAccountId(null)
                .activePlatformKey("")
                .build(), form);
        // 创建时间由数据库默认值生成，insert 后的 Entity 不会自动回填，确认有效期必须读持久化事实。
        CommandRefDTO result = requireCommandRef(context.getWorkspaceId(), created.commandId());
        if (!Objects.equals(result.commandType(), intent.commandType())
                || !Objects.equals(result.operatorUserId(), context.getOperatorUserId())
                || !Objects.equals(result.activePlatformAccountId(), planExecution ? null : intent.accountId())
                || !Boolean.TRUE.equals(result.requiresConfirmation())
                || !Objects.equals(JsonPayloads.parseJson(result.requestJson()), JsonPayloads.parseJson(intent.requestJson()))) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return result;
    }

    /**
     * 锁定受控动作的幂等请求并回查原 Command，供 Owner 在重新锁定可变业务事实前回放。
     *
     * @param context 当前空间及操作者
     * @param commandType Owner 动作类型
     * @param idempotencyKey 原请求幂等键
     * @return 本人原动作，或尚不存在时返回 null；不确认或执行业务动作
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public CommandRefDTO lockConfirmedActionRequest(WorkspaceRequestContext context,
            String commandType, String idempotencyKey) {
        requireWorkspaceMember(context);
        if ((!PublishCommandTypeEnum.isOwnerAction(commandType) && !AccountCommandTypeEnum.isOwnerAction(commandType)) || idempotencyKey == null
                || idempotencyKey.isBlank() || idempotencyKey.length() > 100) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        requireActionPermission(context, commandType);
        jobMapper.lockHotspotChannelJob(CREATION_LOCK_PREFIX + context.getWorkspaceId() + ":" + idempotencyKey);
        var existing = findByIdempotencyKey(context.getWorkspaceId(), idempotencyKey);
        if (existing != null && (!Objects.equals(existing.getCommandType(), commandType)
                || !Objects.equals(existing.getOperatorUserId(), context.getOperatorUserId()))) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return ExecutionRefs.toCommandRef(existing);
    }

    /**
     * 只读恢复本人受控动作请求；不锁定、不确认或执行业务动作。
     *
     * @param context 当前空间及操作者
     * @param commandType 原 Owner 动作类型
     * @param idempotencyKey 原请求幂等键
     * @return 原 Command，尚未观察到则返回空
     */
    public CommandRefDTO findConfirmedActionRequest(WorkspaceRequestContext context,
            String commandType, String idempotencyKey) {
        requireWorkspaceMember(context);
        if ((!PublishCommandTypeEnum.isOwnerAction(commandType) && !AccountCommandTypeEnum.isOwnerAction(commandType)) || idempotencyKey == null
                || idempotencyKey.isBlank() || idempotencyKey.length() > 100) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        requireActionPermission(context, commandType);
        var existing = findByIdempotencyKey(context.getWorkspaceId(), idempotencyKey);
        if (existing != null && (!Objects.equals(existing.getCommandType(), commandType)
                || !Objects.equals(existing.getOperatorUserId(), context.getOperatorUserId()))) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return ExecutionRefs.toCommandRef(existing);
    }

    /**
     * 为发布最终确认创建并立即确认 Owner Command；调用方必须在同一事务内完成其业务事实写入。
     *
     * @param context 原始操作者上下文
     * @param intent 发布计划冻结输入
     * @return 已确认的发布 Command 引用
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public CommandRefDTO createConfirmedPublishCommandRef(WorkspaceRequestContext context,
            ConfirmedActionIntentDTO intent) {
        if (intent == null || !PublishCommandTypeEnum.isOwnerAction(intent.commandType())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        var created = createConfirmedActionRef(context, intent);
        if (isAwaitingConfirmation(created)) {
            var form = new CommandConfirmForm();
            form.setCommandId(created.commandId());
            form.setDecision(CONFIRMATION_CONFIRMED);
            form.setDecisionJson("{}");
            confirmCommand(context, form);
        }
        var confirmed = requireCommandRef(context.getWorkspaceId(), created.commandId());
        if (!STATUS_APPROVED.equals(confirmed.status()) || confirmed.confirmedTime() == null) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return confirmed;
    }

    /**
     * 为 content Owner 创建统一创作确认，通用模式显式保留空账号。
     *
     * @param context 明确空间和原始操作者
     * @param intent 不可变 Brief/策略引用与已计算额度；Owner 负责验证引用和报价
     * @return 必须人工确认的 Command；不预占 MVP 钱包、不创建 Job 或调用模型
     */
    @Transactional(rollbackFor = Exception.class)
    public CommandRefDTO createConfirmedCreationRef(WorkspaceRequestContext context, ConfirmedCreationIntentDTO intent) {
        return createBudgetedGenerationRef(context, intent, ContentCommandTypeEnum.CREATE_FROM_BRIEF.getValue());
    }

    /**
     * 为 content Owner 的复刻前置分析创建独立确认；原文仅存于 content 的不可变输入。
     * @param context 明确空间和原操作者
     * @param intent 输入 ID/摘要与独立报价，不含来源正文或 Prompt
     * @return 待人工确认的分析 Command；不预占、不创建 Job
     */
    @Transactional(rollbackFor = Exception.class)
    public CommandRefDTO createConfirmedReplicaAnalysisRef(WorkspaceRequestContext context,
            ConfirmedCreationIntentDTO intent) {
        return createBudgetedGenerationRef(context, intent,
                BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getCommandType());
    }

    /**
     * 为精确工作稿选区编辑建立独立确认；请求只保存输入 ID/Hash，不保存正文或提示词。
     * @param context 原空间与操作者
     * @param intent content Owner 冻结的输入引用和独立最高额度
     * @return 未确认的 Command，不预占额度或创建任务
     */
    @Transactional(rollbackFor = Exception.class)
    public CommandRefDTO createConfirmedArticleEditRef(WorkspaceRequestContext context,
            ConfirmedCreationIntentDTO intent) {
        return createBudgetedGenerationRef(context, intent,
                BudgetedGenerationTypeEnum.ARTICLE_EDIT.getCommandType());
    }

    @Transactional(rollbackFor = Exception.class)
    public CommandRefDTO createConfirmedReviewRef(WorkspaceRequestContext context, ConfirmedCreationIntentDTO intent) {
        return createBudgetedGenerationRef(context, intent, BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getCommandType());
    }

    /** 单图Owner准备的独立确认，普通HTTP创建不能直接构造该收费意图。 */
    @Transactional(rollbackFor = Exception.class)
    public CommandRefDTO createConfirmedImageEditRef(WorkspaceRequestContext context,
            ConfirmedCreationIntentDTO intent) {
        return createBudgetedGenerationRef(context, intent,
                BudgetedGenerationTypeEnum.IMAGE_EDIT.getCommandType());
    }

    /** 灵感 Owner 创建必须确认的临时发散预算意图；请求仅含会话及输入摘要，不持久化候选正文。 */
    @Transactional(rollbackFor = Exception.class)
    public CommandRefDTO createConfirmedExpansionRef(WorkspaceRequestContext context, ConfirmedCreationIntentDTO intent) {
        return createBudgetedGenerationRef(context, intent,
                BudgetedGenerationTypeEnum.SUBSCRIPTION_EXPANSION.getCommandType());
    }

    /** 灵感 Owner 为明确来源类型创建确认意图；不得复用旧无预算热点 Command。 */
    @Transactional(rollbackFor = Exception.class)
    public CommandRefDTO createConfirmedExpansionRef(WorkspaceRequestContext context, ConfirmedCreationIntentDTO intent,
            BudgetedGenerationTypeEnum type) {
        if (type == null || !BudgetedGenerationTypeEnum.isInspirationExpansionJob(type.getValue())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return createBudgetedGenerationRef(context, intent, type.getCommandType());
    }

    /** 助手只允许在确认原报价后创建一个预算意图，模型步骤不再走旧的固定预占。 */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public CommandRefDTO createConfirmedAssistantRef(WorkspaceRequestContext context, ConfirmedCreationIntentDTO intent) {
        return createBudgetedGenerationRef(context, intent, BudgetedGenerationTypeEnum.ASSISTANT_CHAT.getCommandType());
    }

    private CommandRefDTO createBudgetedGenerationRef(WorkspaceRequestContext context,
            ConfirmedCreationIntentDTO intent, String commandType) {
        requireWorkspaceMember(context);
        JsonNode request = intent == null ? null : JsonPayloads.parseJson(intent.requestJson());
        if (intent == null || intent.budget() == null
                || (intent.accountId() != null && intent.accountId() <= 0)
                || intent.idempotencyKey() == null || !intent.idempotencyKey().matches(CREATION_IDEMPOTENCY_PATTERN)
                || intent.requestJson() == null || intent.requestJson().isBlank()
                || request == null || !request.isObject() || intent.requestJson().length() > MAX_CREATION_REQUEST_LENGTH) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        JsonNode policy = OBJECT_MAPPER.valueToTree(intent.budget());
        CommandCreateForm form = new CommandCreateForm();
        form.setWorkspaceId(context.getWorkspaceId());
        form.setCommandType(commandType);
        form.setActivePlatformAccountId(intent.accountId());
        form.setIdempotencyKey(intent.idempotencyKey());
        form.setRequiresConfirmation(true);
        form.setRiskLevel("high");
        form.setRequestJson(request.toString());
        form.setPolicySnapshotJson(policy.toString());
        var explicitContext = context.toBuilder().activePlatformAccountId(null).activePlatformKey("").build();
        var created = createCommandRef(explicitContext, form);
        var result = requireCommandRef(context.getWorkspaceId(), created.commandId());
        if (!Objects.equals(result.operatorUserId(), context.getOperatorUserId())
                || !Objects.equals(result.activePlatformAccountId(), intent.accountId())
                || !Boolean.TRUE.equals(result.requiresConfirmation())
                || !Objects.equals(JsonPayloads.parseJson(result.requestJson()), request)
                || !Objects.equals(creationBudgetPolicy(result.policySnapshotJson()), intent.budget())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return result;
    }

    /** 内容 Owner 为用户自带模型保存原输入确认；不创建平台钱包或托管预算。 */
    @Transactional(rollbackFor = Exception.class)
    public CommandRefDTO createConfirmedWorkspaceCreationRef(WorkspaceRequestContext context, Long accountId,
            String requestId, String requestJson, WorkspaceCreationPolicyDTO policy) {
        return createConfirmedWorkspaceActionRef(context, accountId, requestId, requestJson, policy,
                ContentCommandTypeEnum.CREATE_FROM_BRIEF.getValue());
    }

    /** 仅开放已经接入租约和候选持久化的内容 Owner 操作。 */
    @Transactional(rollbackFor = Exception.class)
    public CommandRefDTO createConfirmedWorkspaceActionRef(WorkspaceRequestContext context, Long accountId,
            String requestId, String requestJson, WorkspaceCreationPolicyDTO policy, String commandType) {
        requireWorkspaceMember(context);
        JsonNode request = JsonPayloads.parseJson(requestJson);
        if (!workspaceCommandType(commandType) || policy == null || accountId != null && accountId <= 0 || requestId == null
                || !requestId.matches(CREATION_IDEMPOTENCY_PATTERN) || requestJson == null
                || requestJson.length() > MAX_CREATION_REQUEST_LENGTH || request == null || !request.isObject()) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        var form = new CommandCreateForm();
        form.setWorkspaceId(context.getWorkspaceId());
        form.setCommandType(commandType);
        form.setActivePlatformAccountId(accountId);
        form.setIdempotencyKey(requestId);
        form.setRequiresConfirmation(true);
        form.setRiskLevel("high");
        form.setRequestJson(request.toString());
        form.setPolicySnapshotJson(OBJECT_MAPPER.valueToTree(policy).toString());
        var created = createCommandRef(context.toBuilder().activePlatformAccountId(null).activePlatformKey("").build(), form);
        var result = requireCommandRef(context.getWorkspaceId(), created.commandId());
        if (!Objects.equals(result.commandType(), commandType) || !Objects.equals(result.operatorUserId(), context.getOperatorUserId())
                || !Objects.equals(result.activePlatformAccountId(), accountId) || !Boolean.TRUE.equals(result.requiresConfirmation())
                || !Objects.equals(JsonPayloads.parseJson(result.requestJson()), request)
                || !Objects.equals(workspaceCreationPolicy(result), policy) || result.quotaReservationId() != null) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return result;
    }

    /** 只有内容 Owner 创建的精确自带模型策略可绕过托管钱包；普通 JSON 标志不成立。 */
    public WorkspaceCreationPolicyDTO workspaceCreationPolicy(CommandRefDTO command) {
        var tree = command == null ? null : JsonPayloads.parseJson(command.policySnapshotJson());
        if (tree == null || !tree.has("modelSource")) return null;
        if (!workspaceCommandType(command.commandType()))
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        try {
            return OBJECT_MAPPER.readerFor(WorkspaceCreationPolicyDTO.class)
                    .with(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                    .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                    .without(com.fasterxml.jackson.databind.DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                    .readValue(command.policySnapshotJson());
        } catch (Exception exception) { throw new BusinessException(Code.COMMAND_STATUS_INVALID); }
    }

    private boolean workspaceCommandType(String value) {
        return ContentCommandTypeEnum.CREATE_FROM_BRIEF.getValue().equals(value)
                || BudgetedGenerationTypeEnum.ARTICLE_EDIT.getCommandType().equals(value)
                || BudgetedGenerationTypeEnum.IMAGE_EDIT.getCommandType().equals(value)
                || BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getCommandType().equals(value)
                || BudgetedGenerationTypeEnum.ASSISTANT_CHAT.getCommandType().equals(value);
    }

    /**
     * 串行化同空间生成准备请求并回查原 Command，供 Owner 在核对可变基线前重放。
     *
     * @param context 明确空间与原操作者
     * @param requestId 已校验的永久幂等键
     * @return 原创作 Command 或空；不重新确认、预占或运行
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public CommandRefDTO lockCreationRequest(WorkspaceRequestContext context, String requestId) {
        requireWorkspaceMember(context);
        requireActionPermission(context, ContentCommandTypeEnum.CREATE_FROM_BRIEF.getValue());
        if (requestId == null || !requestId.matches(CREATION_IDEMPOTENCY_PATTERN)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        jobMapper.lockHotspotChannelJob(CREATION_LOCK_PREFIX + context.getWorkspaceId() + ":" + requestId);
        return findCreationRequest(context, requestId);
    }

    /**
     * 只读查找本人的原生成意图，不获取生成请求锁、不确认或预占。
     * @param context 当前空间及原操作者，要求创作权限
     * @param requestId 原生成准备键
     * @return 原 Command 引用或空；HTTP 只能使用 Owner 的受限投影
     */
    public CommandRefDTO findCreationRequest(WorkspaceRequestContext context, String requestId) {
        requireWorkspaceMember(context);
        requireActionPermission(context, ContentCommandTypeEnum.CREATE_FROM_BRIEF.getValue());
        if (requestId == null || !requestId.matches(CREATION_IDEMPOTENCY_PATTERN)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var row = findByIdempotencyKey(context.getWorkspaceId(), requestId);
        if (row != null && (!BudgetedGenerationTypeEnum.isCommand(row.getCommandType())
                || !Objects.equals(row.getOperatorUserId(), context.getOperatorUserId()))) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return ExecutionRefs.toCommandRef(row);
    }

    /**
     * 接受用户查看的原创作条件，在 Owner 启动事务内确认；失败会与预算/Job 一起回滚。
     *
     * @param context 原确认操作者
     * @param commandId 原生成意图
     * @param scopeHash 用户查看的原输入与编辑基线摘要
     * @return 原已确认 Command，不授权平台发送
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public CommandRefDTO approveCreation(WorkspaceRequestContext context, Long commandId, String scopeHash) {
        requireWorkspaceMember(context);
        requireActionPermission(context, ContentCommandTypeEnum.CREATE_FROM_BRIEF.getValue());
        var command = requireCommandRef(context.getWorkspaceId(), commandId);
        if (!BudgetedGenerationTypeEnum.isCommand(command.commandType())
                || !Objects.equals(command.operatorUserId(), context.getOperatorUserId())
                || !Objects.equals(workspaceCreationPolicy(command) == null
                    ? creationBudgetPolicy(command.policySnapshotJson()).scopeHash() : workspaceCreationPolicy(command).scopeHash(), scopeHash)) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        if (isAwaitingConfirmation(command)) {
            var form = new CommandConfirmForm();
            form.setCommandId(commandId);
            form.setDecision(CONFIRMATION_CONFIRMED);
            form.setDecisionJson("{}");
            confirmCommand(context, form);
        }
        return requireApprovedCommandRef(context.getWorkspaceId(), commandId);
    }

    /**
     * 原子关联 billing Owner 已创建的预算，不能通过通用 Command 接口更换预算。
     *
     * @param context 当前原始操作者
     * @param commandId 已批准创作意图
     * @param budget 同事务内由 billing.reserve 返回的真实预算
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void attachCreationBudget(WorkspaceRequestContext context, Long commandId, QuotaBudgetSnapshotDTO budget) {
        var command = requireApprovedCommandRef(context.getWorkspaceId(), commandId);
        if (!BudgetedGenerationTypeEnum.isCommand(command.commandType()) || budget == null
                || !Objects.equals(command.operatorUserId(), context.getOperatorUserId())
                || !Objects.equals(budget.workspaceId(), context.getWorkspaceId()) || !Objects.equals(budget.commandId(), commandId)
                || creationBudgetPolicy(command.policySnapshotJson()).maximumUnits().compareTo(budget.maximumUnits()) != 0) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        if (Objects.equals(command.quotaReservationId(), budget.reservationId())) {
            return;
        }
        if (commandRequestMapper.update(null, new LambdaUpdateWrapper<TbCommandRequest>()
                .eq(TbCommandRequest::getWorkspaceId, context.getWorkspaceId()).eq(TbCommandRequest::getId, commandId)
                .eq(TbCommandRequest::getStatus, STATUS_APPROVED)
                .and(query -> query.isNull(TbCommandRequest::getQuotaReservationId).or().eq(TbCommandRequest::getQuotaReservationId, 0L))
                .set(TbCommandRequest::getQuotaReservationId, budget.reservationId())
                .set(TbCommandRequest::getUpdateUserId, context.getOperatorUserId())
                .set(TbCommandRequest::getUpdateTime, LocalDateTime.now())) != 1) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
    }

    /**
     * 完成受控动作；须加入 Owner 事务，状态 CAS 失败时 Owner 写入一起回滚。
     *
     * @param context 当前空间及原始操作者
     * @param commandId 明确已确认动作 ID
     * @param result Owner 白名单结果摘要，不含秘密或完整正文
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void completeConfirmedAction(WorkspaceRequestContext context, Long commandId, JsonNode result) {
        requireWorkspaceMember(context);
        TbCommandRequest command = requireApprovedCommand(context.getWorkspaceId(), commandId);
        requireActionPermission(context, command.getCommandType());
        if (!Objects.equals(command.getOperatorUserId(), context.getOperatorUserId())
                || !Boolean.TRUE.equals(command.getRequiresConfirmation()) || command.getConfirmedTime() == null
                || result == null || !result.isObject()) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        int affected = commandRequestMapper.update(null, new LambdaUpdateWrapper<TbCommandRequest>()
                .eq(TbCommandRequest::getWorkspaceId, context.getWorkspaceId()).eq(TbCommandRequest::getId, commandId)
                .eq(TbCommandRequest::getStatus, STATUS_APPROVED)
                .set(TbCommandRequest::getStatus, STATUS_SUCCEEDED)
                .set(TbCommandRequest::getResultJson, JsonPayloads.toJsonString(result))
                .set(TbCommandRequest::getUpdateUserId, context.getOperatorUserId())
                .set(TbCommandRequest::getUpdateTime, LocalDateTime.now()));
        if (affected != 1) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        recordAudit(context, command, STATUS_APPROVED, STATUS_SUCCEEDED, "command.complete");
    }

    /**
     * 收敛账号参数 Owner 已确定无法执行的原确认，须在写入事务回滚后加入独立收尾事务。
     *
     * @param context 原空间及确认操作者，仍须有账号维护权限
     * @param commandId 原参数保存意图
     * @param accountId Owner 在原账号锁内复核的目标
     * @param reason 仅允许不可恢复的 CAS 或确认过期码，不接受秘密、异常文字或外部响应
     * @return 本次是否成功迁移终态；已成功或已失败返回 false，避免重复 Owner 审计
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public boolean failConfirmedAccountParameters(WorkspaceRequestContext context, Long commandId, Long accountId, Code reason) {
        requireWorkspaceMember(context);
        requireActionPermission(context, AccountCommandTypeEnum.PARAMETERS_SAVE.getValue());
        if (reason != Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT && reason != Code.ACCOUNT_CREDENTIAL_CONFIRMATION_INVALID) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        var command = commandRequestMapper.lockAccountParametersCommand(context.getWorkspaceId(), commandId);
        if (command == null || !Objects.equals(command.getOperatorUserId(), context.getOperatorUserId())
                || !Objects.equals(command.getActivePlatformAccountId(), accountId)
                || !Boolean.TRUE.equals(command.getRequiresConfirmation()) || command.getConfirmedTime() == null
                || command.getVersion() == null) throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        // 原执行或另一实例已收敛时不覆盖终态、不重复记审计。
        if (STATUS_SUCCEEDED.equals(command.getStatus()) || STATUS_FAILED.equals(command.getStatus())) return false;
        if (!STATUS_APPROVED.equals(command.getStatus())) throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        var result = JsonPayloads.objectNode().put("accountId", accountId.toString()).put("errorCode", reason.name());
        int affected = commandRequestMapper.update(null, new LambdaUpdateWrapper<TbCommandRequest>()
                .eq(TbCommandRequest::getWorkspaceId, context.getWorkspaceId()).eq(TbCommandRequest::getId, commandId)
                .eq(TbCommandRequest::getOperatorUserId, context.getOperatorUserId())
                .eq(TbCommandRequest::getActivePlatformAccountId, accountId)
                .eq(TbCommandRequest::getCommandType, AccountCommandTypeEnum.PARAMETERS_SAVE.getValue())
                .eq(TbCommandRequest::getStatus, STATUS_APPROVED).eq(TbCommandRequest::getVersion, command.getVersion())
                .set(TbCommandRequest::getStatus, STATUS_FAILED)
                .set(TbCommandRequest::getResultJson, result.toString()).set(TbCommandRequest::getErrorCode, reason.name())
                .set(TbCommandRequest::getErrorMessage, reason.getMessage())
                .set(TbCommandRequest::getVersion, command.getVersion() + 1)
                .set(TbCommandRequest::getUpdateUserId, context.getOperatorUserId())
                .set(TbCommandRequest::getUpdateTime, LocalDateTime.now()));
        if (affected != 1) throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        recordAudit(context, command, STATUS_APPROVED, STATUS_FAILED, "account.parameters.command.fail");
        return true;
    }

    /**
     * 按发布 Owner 的完整目标摘要结束 Command，与计划状态及审计同事务提交。
     * 仅供内部事实收尾，不发起外部动作；原操作者离开空间后仍可记录已确认动作的结果。
     *
     * @param context 原 Job 空间和原确认操作者
     * @param commandId 原发布计划命令
     * @param summary 持有计划锁的发布 Owner 返回的摘要，不接受 HTTP 表单
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void settleConfirmedPublishPlan(WorkspaceRequestContext context, Long commandId,
            PublishPlanExecutionSummaryDTO summary) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null
                || commandId == null || summary == null || summary.planId() == null
                || !Objects.equals(context.getWorkspaceId(), summary.workspaceId())
                || !summary.executionSettled()) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        TbCommandRequest command = commandRequestMapper.lockPublishPlanCommand(context.getWorkspaceId(), commandId,
                PublishCommandTypeEnum.PLAN_EXECUTE.getValue());
        JsonNode request = command == null ? null : JsonPayloads.parseJson(command.getRequestJson());
        if (command == null || request == null || !request.isObject()
                || !Objects.equals(JsonPayloads.textField(request, "planId"), summary.planId().toString())
                || !Objects.equals(command.getOperatorUserId(), context.getOperatorUserId())
                || !Boolean.TRUE.equals(command.getRequiresConfirmation())
                || command.getConfirmedTime() == null) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        String status = summary.allSucceeded() ? STATUS_SUCCEEDED : STATUS_FAILED;
        // 相同终态重放不再写结果和审计；相反终态必须走专门的核对流程。
        if (status.equals(command.getStatus())) return;
        if (!STATUS_APPROVED.equals(command.getStatus())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        String errorMessage = summary.allSucceeded() ? "" : Code.PUBLISH_PLAN_INVALID.getMessage();
        ObjectNode result = JsonPayloads.objectNode()
                .put("planId", summary.planId().toString())
                .put("planVersion", summary.planVersion().toString())
                .put("planStatus", summary.status().getValue())
                .put("targetCount", summary.targetCount())
                .put("completedCount", summary.completedCount())
                .put("failedCount", summary.failedCount())
                .put("unknownCount", summary.unknownCount())
                .put("pendingCount", summary.pendingCount())
                .put("unresolvedCount", summary.unresolvedCount())
                .put("executionSettled", true);
        int affected = commandRequestMapper.update(null, new LambdaUpdateWrapper<TbCommandRequest>()
                .eq(TbCommandRequest::getWorkspaceId, context.getWorkspaceId())
                .eq(TbCommandRequest::getId, commandId)
                .eq(TbCommandRequest::getStatus, STATUS_APPROVED)
                .eq(TbCommandRequest::getVersion, command.getVersion())
                .set(TbCommandRequest::getStatus, status)
                .set(TbCommandRequest::getResultJson, JsonPayloads.toJsonString(result))
                .set(TbCommandRequest::getErrorCode, errorMessage.isBlank() ? "" : Code.PUBLISH_PLAN_INVALID.name())
                .set(TbCommandRequest::getErrorMessage, errorMessage)
                .set(TbCommandRequest::getVersion, command.getVersion() + 1)
                .set(TbCommandRequest::getUpdateUserId, context.getOperatorUserId())
                .set(TbCommandRequest::getUpdateTime, LocalDateTime.now()));
        if (affected != 1) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        recordAudit(context, command, STATUS_APPROVED, status, "publish.command.settle");
    }

    /**
     * 记录 Worker 已确认动作的固定错误；不修改业务资产，允许操作者已被移除后的任务收尾。
     *
     * @param job 已由 JobService 锁定的任务，允许取消排队任务或收敛过期租约
     * @param reason 固定错误码，不接受原始异常或外部响应
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    void failConfirmedJobAction(TbJob job, Code reason) {
        boolean generation = BudgetedGenerationTypeEnum.isJob(job.getType());
        if ((!AccountJobTypeEnum.isAccountJob(job.getType()) && !generation) || job.getCommandId() == null
                || !Objects.equals(job.getJobKey(), "confirmed:" + job.getCommandId())
                || reason == null || reason == Code.SUCCESS) {
            return;
        }
        TbCommandRequest command = commandRequestMapper.selectOne(new LambdaQueryWrapper<TbCommandRequest>()
                .eq(TbCommandRequest::getWorkspaceId, job.getWorkspaceId()).eq(TbCommandRequest::getId, job.getCommandId()));
        if (command == null || !(generation ? BudgetedGenerationTypeEnum.commandForJob(job.getType())
                    : AccountCommandTypeEnum.CONNECTION.getValue()).equals(command.getCommandType())
                || !Objects.equals(command.getOperatorUserId(), job.getUserId())
                || !Objects.equals(command.getActivePlatformAccountId(), job.getAccountId())
                || !Boolean.TRUE.equals(command.getRequiresConfirmation()) || command.getConfirmedTime() == null
                || !STATUS_APPROVED.equals(command.getStatus())) {
            return;
        }
        var result = JsonPayloads.objectNode().put("jobId", job.getId().toString())
                .put("errorCode", reason.name()).put("errorMessage", reason.getMessage());
        int affected = commandRequestMapper.update(null, new LambdaUpdateWrapper<TbCommandRequest>()
                .eq(TbCommandRequest::getWorkspaceId, job.getWorkspaceId()).eq(TbCommandRequest::getId, job.getCommandId())
                .eq(TbCommandRequest::getStatus, STATUS_APPROVED)
                .set(TbCommandRequest::getStatus, reason == Code.JOB_CANCELED ? STATUS_CANCELED : STATUS_FAILED)
                .set(TbCommandRequest::getResultJson, result.toString())
                .set(TbCommandRequest::getErrorCode, reason.name())
                .set(TbCommandRequest::getErrorMessage, reason.getMessage())
                .set(TbCommandRequest::getUpdateUserId, job.getUserId())
                .set(TbCommandRequest::getUpdateTime, LocalDateTime.now()));
        if (affected != 1) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        var context = WorkspaceRequestContext.builder().workspaceId(job.getWorkspaceId())
                .operatorUserId(job.getUserId()).requestSource("job").traceId(job.getTraceId()).build();
        recordAudit(context, command, STATUS_APPROVED,
                reason == Code.JOB_CANCELED ? STATUS_CANCELED : STATUS_FAILED, "command.fail");
    }

    /** 设备任务根据 Job 终态一次收口。只记任务定位信息，不记录正文或凭据。 */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    void settleAssistantJob(TbJob job, String status) {
        settleInternalJob(job, status, JobService.ASSISTANT_JOB, ASSISTANT_LOCAL, "assistant");
    }

    /** 已预览的运营报表与命令同事务收口。 */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    void settleReportJob(TbJob job, String status) {
        settleInternalJob(job, status, OperationImportJobService.TYPE, OperationImportJobService.COMMAND, "operation");
    }

    private void settleInternalJob(TbJob job, String status, String jobType, String commandType, String source) {
        var command = requireApprovedCommand(job.getWorkspaceId(), job.getCommandId());
        if (!jobType.equals(job.getType()) || !commandType.equals(command.getCommandType())
                || !Objects.equals(command.getOperatorUserId(), job.getUserId())
                || !Objects.equals(command.getIdempotencyKey(), job.getJobKey())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        var next = switch (status) {
            case "completed" -> STATUS_SUCCEEDED;
            case "canceled" -> STATUS_CANCELED;
            default -> STATUS_FAILED;
        };
        var output = JsonPayloads.objectNode().put("jobId", job.getId().toString()).put("status", status);
        if (commandRequestMapper.update(null, new LambdaUpdateWrapper<TbCommandRequest>()
                .eq(TbCommandRequest::getWorkspaceId, job.getWorkspaceId()).eq(TbCommandRequest::getId, job.getCommandId())
                .eq(TbCommandRequest::getStatus, STATUS_APPROVED).set(TbCommandRequest::getStatus, next)
                .set(TbCommandRequest::getResultJson, output.toString())
                .set(TbCommandRequest::getUpdateTime, LocalDateTime.now())) != 1) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        var ctx = WorkspaceRequestContext.builder().workspaceId(job.getWorkspaceId()).operatorUserId(job.getUserId())
                .traceId(job.getTraceId()).requestSource(source).build();
        recordAudit(ctx, command, STATUS_APPROVED, next, "command.complete");
    }

    private void ensureQuotaReservation(WorkspaceRequestContext context, TbCommandRequest command) {
        if (ASSISTANT_ACTIONS.contains(command.getCommandType()) || ASSISTANT_LOCAL.equals(command.getCommandType())
                || OperationImportJobService.COMMAND.equals(command.getCommandType())
                || BudgetedGenerationTypeEnum.isCommand(command.getCommandType())) {
            return;
        }
        if (command.getQuotaReservationId() != null && command.getQuotaReservationId() > 0) {
            return;
        }
        QuotaReservationRefDTO quotaReservation = billingApplicationService.reserveForCommand(context, ExecutionRefs.toCommandRef(command));
        if (quotaReservation != null && quotaReservation.quotaReservationId() != null) {
            command.setQuotaReservationId(quotaReservation.quotaReservationId());
            commandRequestMapper.updateById(command);
        }
    }

    /**
     * 查询 Command 详情。
     *
     * @param workspaceId    工作空间 ID
     * @param commandId      Command ID
     * @param operatorUserId 操作者用户 ID
     * @return Command 详情
     */
    public CommandDetail getCommandDetail(Long workspaceId, Long commandId, Long operatorUserId) {
        requireWorkspaceMember(workspaceId, operatorUserId);
        TbCommandRequest command = requireCommand(workspaceId, commandId);
        if (AccountCommandTypeEnum.isOwnerAction(command.getCommandType())) {
            workspaceApplicationService.requirePermission(workspaceId, operatorUserId, WorkspacePermissionEnum.ACCOUNT_READ);
        }
        if (BudgetedGenerationTypeEnum.isCommand(command.getCommandType())) {
            workspaceApplicationService.requirePermission(workspaceId, operatorUserId, WorkspacePermissionEnum.CONTENT_READ);
        }
        if (PublishCommandTypeEnum.isOwnerAction(command.getCommandType())) {
            workspaceApplicationService.requirePermission(workspaceId, operatorUserId, WorkspacePermissionEnum.PUBLISH_READ);
        }
        List<TbCommandConfirmation> confirmations = commandConfirmationMapper.selectList(new LambdaQueryWrapper<TbCommandConfirmation>()
                .eq(TbCommandConfirmation::getWorkspaceId, workspaceId)
                .eq(TbCommandConfirmation::getCommandId, commandId)
                .orderByAsc(TbCommandConfirmation::getCreateTime)
                .orderByAsc(TbCommandConfirmation::getId));
        List<TbJob> jobs = jobMapper.selectList(new LambdaQueryWrapper<TbJob>()
                .eq(TbJob::getWorkspaceId, workspaceId)
                .eq(TbJob::getCommandId, commandId)
                .orderByDesc(TbJob::getCreateTime)
                .orderByDesc(TbJob::getId));
        return CommandDetail.builder()
                .command(toCommandVO(command))
                .confirmations(confirmations.stream().map(this::toCommandConfirmationVO).toList())
                .jobs(jobs.stream().map(this::toJobVO).toList())
                .build();
    }

    /**
     * 查询 Command 详情并返回 HTTP 展示对象。
     *
     * @param workspaceId    工作空间 ID
     * @param commandId      Command ID
     * @param operatorUserId 操作者用户 ID
     * @return Command 详情响应
     */
    public CommandDetailVO getCommandDetailResponse(Long workspaceId, Long commandId, Long operatorUserId) {
        return toCommandDetailVO(getCommandDetail(workspaceId, commandId, operatorUserId));
    }

    /**
     * 确认或拒绝 Command。
     *
     * @param context 工作空间上下文
     * @param request 确认请求
     * @return 更新后的 Command 详情
     */
    @Transactional(rollbackFor = Exception.class)
    public CommandDetail confirmCommand(WorkspaceRequestContext context, CommandConfirmForm request) {
        requireWorkspaceMember(context);
        TbCommandRequest command = requireCommand(context.getWorkspaceId(), request.getCommandId());
        requireActionPermission(context, command.getCommandType());
        boolean ownerConfirmation = AccountCommandTypeEnum.isOwnerAction(command.getCommandType())
                || BudgetedGenerationTypeEnum.isCommand(command.getCommandType())
                || PublishCommandTypeEnum.isOwnerAction(command.getCommandType());
        if (ownerConfirmation
                && !Objects.equals(command.getOperatorUserId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        if (!isAwaitingConfirmationStatus(command.getStatus())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        String decision = normalizeDecision(request.getDecision());
        String commandStatus = CONFIRMATION_CONFIRMED.equals(decision) ? STATUS_APPROVED : STATUS_CANCELED;
        LocalDateTime now = LocalDateTime.now();
        commandConfirmationMapper.update(null, new LambdaUpdateWrapper<TbCommandConfirmation>()
                .eq(TbCommandConfirmation::getWorkspaceId, context.getWorkspaceId())
                .eq(TbCommandConfirmation::getCommandId, command.getId())
                .eq(TbCommandConfirmation::getStatus, CONFIRMATION_PENDING)
                .set(TbCommandConfirmation::getStatus, decision)
                .set(TbCommandConfirmation::getDecisionJson, ownerConfirmation
                        ? "{}" : normalizeJson(request.getDecisionJson(), "decisionJson"))
                .set(TbCommandConfirmation::getConfirmUserId, context.getOperatorUserId())
                .set(TbCommandConfirmation::getConfirmTime, now)
                .set(TbCommandConfirmation::getUpdateUserId, context.getOperatorUserId())
                .set(TbCommandConfirmation::getUpdateTime, now));
        int updatedCount = commandRequestMapper.update(null, new LambdaUpdateWrapper<TbCommandRequest>()
                .eq(TbCommandRequest::getId, command.getId())
                .eq(TbCommandRequest::getWorkspaceId, context.getWorkspaceId())
                .eq(TbCommandRequest::getStatus, command.getStatus())
                .set(TbCommandRequest::getStatus, commandStatus)
                .set(TbCommandRequest::getConfirmedTime, CONFIRMATION_CONFIRMED.equals(decision) ? now : null)
                .set(TbCommandRequest::getUpdateUserId, context.getOperatorUserId())
                .set(TbCommandRequest::getUpdateTime, now));
        if (updatedCount != 1) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        TbCommandRequest updated = requireCommand(context.getWorkspaceId(), command.getId());
        recordAudit(context, updated, command.getStatus(), updated.getStatus(), "command.confirm");
        return getCommandDetail(context.getWorkspaceId(), command.getId(), context.getOperatorUserId());
    }

    /**
     * 确认或拒绝 Command 并返回 HTTP 展示对象。
     *
     * @param context 工作空间上下文
     * @param request 确认请求
     * @return Command 详情响应
     */
    @Transactional(rollbackFor = Exception.class)
    public CommandDetailVO confirmCommandResponse(WorkspaceRequestContext context, CommandConfirmForm request) {
        return toCommandDetailVO(confirmCommand(context, request));
    }

    /**
     * 校验 Command 是否属于当前工作空间。
     *
     * @param workspaceId 工作空间 ID
     * @param commandId   Command ID
     * @return Command 请求记录
     */
    public TbCommandRequest requireCommand(Long workspaceId, Long commandId) {
        TbCommandRequest command = commandRequestMapper.selectOne(new LambdaQueryWrapper<TbCommandRequest>()
                .eq(TbCommandRequest::getWorkspaceId, workspaceId)
                .eq(TbCommandRequest::getId, commandId)
                .last("limit 1"));
        if (command == null) {
            throw new BusinessException(Code.COMMAND_NOT_FOUND);
        }
        if (com.pip.studio.common.enums.AdminCommandTypeEnum.isOwnerAction(command.getCommandType())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return command;
    }

    /**
     * 校验 Command 属于指定工作空间并返回跨模块引用快照。
     *
     * @param workspaceId 工作空间 ID
     * @param commandId   Command ID
     * @return Command 引用快照
     */
    public CommandRefDTO requireCommandRef(Long workspaceId, Long commandId) {
        return ExecutionRefs.toCommandRef(requireCommand(workspaceId, commandId));
    }

    /**
     * 校验 Command 已经可以执行业务副作用。
     *
     * @param workspaceId 工作空间 ID
     * @param commandId   Command ID
     * @return Command 请求记录
     */
    public TbCommandRequest requireApprovedCommand(Long workspaceId, Long commandId) {
        TbCommandRequest command = requireCommand(workspaceId, commandId);
        if (!STATUS_APPROVED.equals(command.getStatus())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return command;
    }

    /**
     * 校验 Command 已经可以执行业务副作用并返回跨模块引用快照。
     *
     * @param workspaceId 工作空间 ID
     * @param commandId   Command ID
     * @return Command 引用快照
     */
    public CommandRefDTO requireApprovedCommandRef(Long workspaceId, Long commandId) {
        return ExecutionRefs.toCommandRef(requireApprovedCommand(workspaceId, commandId));
    }

    /**
     * 判断 Command 是否处于待确认状态。
     *
     * @param command Command 请求记录
     * @return 待确认时返回 true
     */
    public boolean isAwaitingConfirmation(TbCommandRequest command) {
        return command != null && isAwaitingConfirmationStatus(command.getStatus());
    }

    /**
     * 判断 Command 引用快照是否处于待确认状态。
     *
     * @param command Command 引用快照
     * @return 待确认时返回 true
     */
    public boolean isAwaitingConfirmation(CommandRefDTO command) {
        return command != null && isAwaitingConfirmationStatus(command.status());
    }

    private TbCommandRequest findByIdempotencyKey(Long workspaceId, String idempotencyKey) {
        return commandRequestMapper.selectOne(new LambdaQueryWrapper<TbCommandRequest>()
                .eq(TbCommandRequest::getWorkspaceId, workspaceId)
                .eq(TbCommandRequest::getIdempotencyKey, idempotencyKey)
                .last("limit 1"));
    }

    private CommandDetailVO toCommandDetailVO(CommandDetail detail) {
        return CommandDetailVO.builder()
                .command(detail.getCommand())
                .confirmations(detail.getConfirmations())
                .jobs(detail.getJobs())
                .build();
    }

    private CommandVO toCommandVO(TbCommandRequest command) {
        return CommandVO.builder()
                .commandId(command.getId())
                .workspaceId(command.getWorkspaceId())
                .operatorUserId(command.getOperatorUserId())
                .activePlatformAccountId(command.getActivePlatformAccountId())
                .commandType(command.getCommandType())
                .commandSource(command.getCommandSource())
                .idempotencyKey(command.getIdempotencyKey())
                .status(command.getStatus())
                .riskLevel(command.getRiskLevel())
                .requiresConfirmation(command.getRequiresConfirmation())
                .confirmedTime(command.getConfirmedTime())
                .requestJson(command.getRequestJson())
                .operatingBriefSnapshotId(command.getOperatingBriefSnapshotId())
                .policySnapshotJson(command.getPolicySnapshotJson())
                .quotaReservationId(command.getQuotaReservationId())
                .resultJson(command.getResultJson())
                .errorCode(command.getErrorCode())
                .errorMessage(command.getErrorMessage())
                .traceId(command.getTraceId())
                .createTime(command.getCreateTime())
                .updateTime(command.getUpdateTime())
                .build();
    }

    private CommandConfirmationVO toCommandConfirmationVO(TbCommandConfirmation confirmation) {
        return CommandConfirmationVO.builder()
                .confirmationId(confirmation.getId())
                .commandId(confirmation.getCommandId())
                .confirmationType(confirmation.getConfirmationType())
                .status(confirmation.getStatus())
                .promptJson(confirmation.getPromptJson())
                .decisionJson(confirmation.getDecisionJson())
                .confirmUserId(confirmation.getConfirmUserId())
                .confirmTime(confirmation.getConfirmTime())
                .build();
    }

    private JobVO toJobVO(TbJob job) {
        return JobVO.builder()
                .jobId(job.getId())
                .workspaceId(job.getWorkspaceId())
                .commandId(job.getCommandId())
                .parentJobId(job.getParentJobId())
                .jobKey(job.getJobKey())
                .traceId(job.getTraceId())
                .userId(job.getUserId())
                .accountId(job.getAccountId())
                .articleId(job.getArticleId())
                .jobType(job.getType())
                .status(job.getStatus())
                .inputJson(job.getInputJson())
                .outputJson(job.getOutputJson())
                .message(job.getMessage())
                .attempts(job.getAttempts())
                .maxAttempts(job.getMaxAttempts())
                .timeoutSeconds(job.getTimeoutSeconds())
                .createTime(job.getCreateTime())
                .updateTime(job.getUpdateTime())
                .build();
    }

    private void createPendingConfirmation(WorkspaceRequestContext context, TbCommandRequest command) {
        TbCommandConfirmation confirmation = new TbCommandConfirmation();
        confirmation.setWorkspaceId(context.getWorkspaceId());
        confirmation.setCommandId(command.getId());
        confirmation.setConfirmationType("manual");
        confirmation.setStatus(CONFIRMATION_PENDING);
        confirmation.setPromptJson("{}");
        confirmation.setDecisionJson("{}");
        confirmation.setConfirmUserId(0L);
        confirmation.setRecordStatus("active");
        confirmation.setMetaJson("{}");
        confirmation.setCreateUserId(context.getOperatorUserId());
        confirmation.setUpdateUserId(context.getOperatorUserId());
        commandConfirmationMapper.insert(confirmation);
    }

    private Long resolveOperatingBriefSnapshotId(WorkspaceRequestContext context, CommandCreateForm request) {
        // 统一创作输入由 content Owner 冻结，不再生成隐含账号的旧运营 Brief。
        if (ASSISTANT_ACTIONS.contains(request.getCommandType()) || ASSISTANT_LOCAL.equals(request.getCommandType())
                || BudgetedGenerationTypeEnum.isCommand(request.getCommandType())) {
            return null;
        }
        if (request.getOperatingBriefSnapshotId() != null) {
            operatingBriefApplicationService.requireSnapshot(context.getWorkspaceId(), request.getOperatingBriefSnapshotId());
            return request.getOperatingBriefSnapshotId();
        }
        OperatingBriefSnapshotRefDTO snapshot = operatingBriefApplicationService.createSnapshotRefForContext(context, "command:" + blankDefault(request.getCommandType(), "unknown"));
        return snapshot == null ? null : snapshot.operatingBriefSnapshotId();
    }

    private String resolveRiskLevel(String commandType, String requestedRiskLevel) {
        String requested = blankDefault(requestedRiskLevel, "");
        if (isHighRiskCommand(commandType) && (requested.isBlank() || "normal".equals(requested))) {
            return "high";
        }
        return requested.isBlank() ? "normal" : requested;
    }

    private boolean requiresConfirmationByPolicy(String commandType, String riskLevel, String commandSource) {
        if (isPreAuthorizedScheduleCommand(commandType, commandSource)) {
            return false;
        }
        String risk = blankDefault(riskLevel, "normal");
        return isHighRiskCommand(commandType) || "high".equals(risk) || "critical".equals(risk);
    }

    private boolean isPreAuthorizedScheduleCommand(String commandType, String commandSource) {
        if (!"schedule".equals(blankDefault(commandSource, ""))) {
            return false;
        }
        return switch (blankDefault(commandType, "")) {
            case "content.generate_article", "content.generate_sticker_post" -> true;
            default -> false;
        };
    }

    private boolean isHighRiskCommand(String commandType) {
        return switch (blankDefault(commandType, "")) {
            case "publish.plan.execute", "publish.create_wechat_draft", "publish.create_draft", "publish.execute", "publish.auto_execute",
                 "content.delete_creation_record", "content.delete_draft", "content.delete_all_drafts", "content.delete_sticker_draft",
                 "content.delete_all_sticker_drafts", "publish.delete_record", "publish.delete_records_by_kind",
                 "account.update_credential", "account.credential.maintain", "billing.change_plan", "skill.install" -> true;
            default -> false;
        };
    }

    private boolean isAwaitingConfirmationStatus(String status) {
        return STATUS_AWAITING_CONFIRMATION.equals(status) || LEGACY_STATUS_PENDING_CONFIRMATION.equals(status);
    }

    private void requireWorkspaceMember(WorkspaceRequestContext context) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        requireWorkspaceMember(context.getWorkspaceId(), context.getOperatorUserId());
    }

    private void requireActionPermission(WorkspaceRequestContext context, String commandType) {
        String type = blankDefault(commandType, "");
        WorkspacePermissionEnum permission = null;
        if (ASSISTANT_LOCAL.equals(type) || type.startsWith("content.") || BudgetedGenerationTypeEnum.isCommand(type)) {
            permission = WorkspacePermissionEnum.CONTENT_WRITE;
        } else if (type.startsWith("publish.")) {
            permission = WorkspacePermissionEnum.PUBLISH_WRITE;
        } else if (type.startsWith("account.")) {
            permission = WorkspacePermissionEnum.ACCOUNT_MANAGE;
        } else if (OperationImportJobService.COMMAND.equals(type)) {
            permission = WorkspacePermissionEnum.OPERATION_WRITE;
        } else if (type.startsWith("material.")) {
            permission = WorkspacePermissionEnum.MATERIAL_WRITE;
        }
        if (permission != null) {
            workspaceApplicationService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), permission);
        }
    }

    private void requireWorkspaceMember(Long workspaceId, Long operatorUserId) {
        if (!workspaceApplicationService.isActiveMember(workspaceId, operatorUserId)
                && !workspaceApplicationService.isSystemWorkspaceOperator(workspaceId, operatorUserId)) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
    }

    private String normalizeDecision(String decision) {
        String value = blankDefault(decision, "").trim();
        if (CONFIRMATION_CONFIRMED.equals(value) || CONFIRMATION_REJECTED.equals(value)) {
            return value;
        }
        throw new BusinessException(Code.PARAM_VERIFY_FAILED);
    }

    /** 金额按强类型读取和规范化比较，避免 JSON 浮点节点精度及小数位差异破坏幂等。 */
    private CreationBudgetPolicyDTO creationBudgetPolicy(String value) {
        try {
            return OBJECT_MAPPER.readerFor(CreationBudgetPolicyDTO.class)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(value);
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
    }

    private String normalizeJson(String value, String fieldName) {
        String text = blankDefault(value, "{}");
        try {
            OBJECT_MAPPER.readTree(text);
            return text;
        } catch (Exception ex) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }

    private String blankDefault(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }

    private void recordAudit(WorkspaceRequestContext context, TbCommandRequest command, String beforeStatus, String afterStatus, String action) {
        ObjectNode summary = JsonNodeFactory.instance.objectNode();
        summary.put("commandId", command.getId());
        summary.put("commandType", command.getCommandType());
        summary.put("idempotencyKey", command.getIdempotencyKey());
        auditLogApplicationService.recordWorkspaceAction(
                context,
                "command",
                command.getId(),
                action,
                beforeStatus,
                afterStatus,
                summary
        );
    }
}
