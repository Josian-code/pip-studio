package com.pip.studio.module.execution.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.enums.AdminCommandTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.execution.entity.TbCommandConfirmation;
import com.pip.studio.module.execution.entity.TbCommandRequest;
import com.pip.studio.module.execution.mapper.TbCommandConfirmationMapper;
import com.pip.studio.module.execution.mapper.TbCommandRequestMapper;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.execution.model.dto.AdminPermissionCommandDTO;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Set;

import static com.pip.studio.common.enums.AdminPermissionEnum.PERMISSION_MANAGE;
import static com.pip.studio.module.execution.service.CommandService.*;

/** 复用执行账本的全局授权确认；不伪造租户成员，不直接操作职责表，不进入 Job/额度。 */
@Service
@RequiredArgsConstructor
public class AdminPermissionCommandService {
    /** 原请求最长确认期限，单位分钟；成功/取消后永久保留幂等键。 */
    public static final int CONFIRMATION_MINUTES = 15;
    /** 本 Owner 专用命令类型，通用 Command 入口一律拒绝。 */
    private static final String TYPE = AdminCommandTypeEnum.PERMISSION_CHANGE.getValue();
    /** 区分旧人工确认记录，不复用其他业务的 pending 确认。 */
    private static final String CONFIRMATION_TYPE = "adminPermission";
    /** 全局幂等键包含真实操作者，避免不同授权人串用请求。 */
    private static final String KEY_PREFIX = "admin-permission:";
    /** 数据库事务锁前缀，仅串行同一操作者的同一原请求，不替代永久唯一索引。 */
    private static final String REQUEST_LOCK_PREFIX = "admin-permission-request:";
    /** 冻结请求及结果的最大 UTF-8 字节数，不保存名单全集或秘密。 */
    private static final int MAX_PAYLOAD_BYTES = 8192;
    /** 成功或取消是本同步动作的终态，没有可后台重排的 approved 中间状态。 */
    private static final Set<String> STATES = Set.of(STATUS_AWAITING_CONFIRMATION, STATUS_SUCCEEDED, STATUS_CANCELED);
    private final TbCommandRequestMapper commands;
    private final TbJobMapper databaseLocks;
    private final TbCommandConfirmationMapper confirmations;
    private final AdminPermissionService permissions;
    private final AuditLogService audit;

    /**
     * 复用 execution 已有 PostgreSQL 事务锁，统一原请求的准备/确认/取消锁序。
     *
     * @param actor 原授权管理员
     * @param requestId 原请求键
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void lockRequest(CurrentUserIdentity actor, String requestId) {
        permissions.require(actor, PERMISSION_MANAGE);
        databaseLocks.lockHotspotChannelJob(REQUEST_LOCK_PREFIX + key(actor.userId(), requestId));
    }

    /**
     * 原操作者按原请求只读恢复；未观察到提交返回空，不证明在途事务失败。
     *
     * @param actor 当前认证身份，重新校验显式授权管理职责
     * @param requestId 小写 UUID
     * @return 原命令，不创建、不续期或执行授权
     */
    public AdminPermissionCommandDTO find(CurrentUserIdentity actor, String requestId) {
        permissions.require(actor, PERMISSION_MANAGE);
        return ref(commands.findPermissionCommand(BasicConstant.SYSTEM_WORKSPACE_ID, actor.userId(), TYPE,
                null, key(actor.userId(), requestId), false));
    }

    /**
     * 冻结授权 Owner 已核验的请求；加入其事务，同键仅保留一份命令和确认。
     *
     * @param actor 原操作者
     * @param requestId 原小写 UUID
     * @param requestJson Owner 的有限结构化授权快照
     * @return 原始待确认命令；并发请求不一致时拒绝，由外层回滚
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public AdminPermissionCommandDTO prepare(CurrentUserIdentity actor, String requestId, String requestJson) {
        permissions.require(actor, PERMISSION_MANAGE);
        lockRequest(actor, requestId);
        requirePayload(requestJson);
        var row = new TbCommandRequest();
        row.setId(IdWorker.getId());
        row.setWorkspaceId(BasicConstant.SYSTEM_WORKSPACE_ID);
        row.setOperatorUserId(actor.userId());
        row.setCommandType(TYPE);
        row.setCommandSource("web");
        row.setIdempotencyKey(key(actor.userId(), requestId));
        row.setStatus(STATUS_AWAITING_CONFIRMATION);
        row.setRiskLevel("high");
        row.setRequestJson(requestJson);
        row.setPolicySnapshotJson(JsonPayloads.objectNode().put("scopeHash", DigestUtil.sha256Hex(requestJson)).toString());
        row.setTraceId(requestId);
        boolean inserted = commands.reservePermissionCommand(row) == 1;
        var persisted = commands.findPermissionCommand(BasicConstant.SYSTEM_WORKSPACE_ID, actor.userId(), TYPE,
                null, row.getIdempotencyKey(), true);
        var result = ref(persisted);
        if (result == null || !Objects.equals(result.requestJson(), requestJson)) {
            throw new BusinessException(Code.ADMIN_PERMISSION_CONFIRMATION_INVALID);
        }
        if (inserted) {
            var confirmation = new TbCommandConfirmation();
            confirmation.setWorkspaceId(BasicConstant.SYSTEM_WORKSPACE_ID);
            confirmation.setCommandId(result.commandId());
            confirmation.setConfirmationType(CONFIRMATION_TYPE);
            confirmation.setStatus(CONFIRMATION_PENDING);
            confirmation.setPromptJson(row.getPolicySnapshotJson());
            confirmation.setDecisionJson("{}");
            confirmation.setConfirmUserId(0L);
            confirmation.setRecordStatus("active");
            confirmation.setMetaJson("{}");
            confirmation.setCreateUserId(actor.userId());
            confirmation.setUpdateUserId(actor.userId());
            if (confirmations.insert(confirmation) != 1) {
                throw new BusinessException(Code.DB_EXCEPTION);
            }
            record(actor, result, "command.adminPermission.prepare", "missing", STATUS_AWAITING_CONFIRMATION);
        }
        return result;
    }

    /**
     * 查询精确命令；确认事务持有行锁，查询与终态重放不改变授权。
     *
     * @param actor 原操作者且仍具备授权管理职责
     * @param commandId 原命令 ID
     * @param lock 是否加入调用方写事务独占命令行
     * @return 只属于原操作者的原冻结命令
     */
    public AdminPermissionCommandDTO read(CurrentUserIdentity actor, Long commandId, boolean lock) {
        permissions.require(actor, PERMISSION_MANAGE);
        if (commandId == null || commandId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (lock && (!TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly())) {
            throw new IllegalStateException("授权命令锁须处于 Owner 写事务");
        }
        var result = ref(commands.findPermissionCommand(BasicConstant.SYSTEM_WORKSPACE_ID, actor.userId(), TYPE,
                commandId, null, false));
        if (result == null) {
            throw new BusinessException(Code.COMMAND_NOT_FOUND);
        }
        if (lock) {
            lockRequest(actor, result.requestId());
            result = ref(commands.findPermissionCommand(BasicConstant.SYSTEM_WORKSPACE_ID, actor.userId(), TYPE,
                    commandId, null, true));
            if (result == null) {
                throw new BusinessException(Code.COMMAND_NOT_FOUND);
            }
        }
        return result;
    }

    /**
     * 与授权事实同事务确认完成或取消，不留下可被通用执行器消费的批准状态。
     *
     * @param actor 原操作者
     * @param commandId 原命令
     * @param scopeHash 用户查看的精确摘要
     * @param confirmed true 为授权成功，false 为明确取消
     * @param resultJson Owner 的无秘密原结果，取消为 {}
     * @return 原终态；不单独提交授权之外的成功状态
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public AdminPermissionCommandDTO finish(CurrentUserIdentity actor, Long commandId, String scopeHash,
            boolean confirmed, String resultJson) {
        permissions.require(actor, PERMISSION_MANAGE);
        requirePayload(resultJson);
        read(actor, commandId, true);
        var row = commands.findPermissionCommand(BasicConstant.SYSTEM_WORKSPACE_ID, actor.userId(), TYPE,
                commandId, null, true);
        var current = ref(row);
        if (current == null || !Objects.equals(current.scopeHash(), scopeHash)
                || !STATUS_AWAITING_CONFIRMATION.equals(current.status())) {
            throw new BusinessException(Code.ADMIN_PERMISSION_CONFIRMATION_INVALID);
        }
        String next = confirmed ? STATUS_SUCCEEDED : STATUS_CANCELED;
        if (commands.finishPermissionCommand(row, STATUS_AWAITING_CONFIRMATION, next, confirmed,
                resultJson, CONFIRMATION_MINUTES) != 1) {
            throw new BusinessException(Code.ADMIN_PERMISSION_CONFIRMATION_INVALID);
        }
        var completed = read(actor, commandId, false);
        int count = confirmations.finishPermissionConfirmation(BasicConstant.SYSTEM_WORKSPACE_ID, commandId,
                actor.userId(), CONFIRMATION_TYPE, CONFIRMATION_PENDING,
                confirmed ? CONFIRMATION_CONFIRMED : CONFIRMATION_REJECTED,
                JsonPayloads.objectNode().put("scopeHash", scopeHash).toString());
        if (count != 1) {
            throw new BusinessException(Code.ADMIN_PERMISSION_RECORD_INVALID);
        }
        record(actor, completed, confirmed ? "command.adminPermission.confirm" : "command.adminPermission.cancel",
                STATUS_AWAITING_CONFIRMATION, next);
        return completed;
    }

    private AdminPermissionCommandDTO ref(TbCommandRequest row) {
        if (row == null) {
            return null;
        }
        var policy = JsonPayloads.parseJson(row.getPolicySnapshotJson());
        if (!Integer.valueOf(0).equals(row.getDeleted()) || row.getCreateTime() == null
                || row.getVersion() == null || row.getVersion() < 0
                || !Boolean.TRUE.equals(row.getRequiresConfirmation()) || !STATES.contains(row.getStatus())
                || !Long.valueOf(0).equals(row.getActivePlatformAccountId())
                || !Long.valueOf(0).equals(row.getOperatingBriefSnapshotId())
                || !Long.valueOf(0).equals(row.getQuotaReservationId())
                || policy == null || !policy.isObject() || policy.size() != 1
                || !policy.path("scopeHash").isTextual()) {
            throw new BusinessException(Code.ADMIN_PERMISSION_RECORD_INVALID);
        }
        requirePayload(row.getRequestJson());
        requirePayload(row.getResultJson());
        String scopeHash = policy.path("scopeHash").asText();
        if (!DigestUtil.sha256Hex(row.getRequestJson()).equals(scopeHash)
                || !Objects.equals(row.getIdempotencyKey(), key(row.getOperatorUserId(), row.getTraceId()))
                || (STATUS_SUCCEEDED.equals(row.getStatus()) != (row.getConfirmedTime() != null))) {
            throw new BusinessException(Code.ADMIN_PERMISSION_RECORD_INVALID);
        }
        return new AdminPermissionCommandDTO(row.getId(), row.getTraceId(), row.getStatus(), scopeHash,
                row.getRequestJson(), row.getResultJson(), row.getCreateTime(), row.getConfirmedTime(),
                row.getCreateTime().plusMinutes(CONFIRMATION_MINUTES));
    }

    private String key(Long actorId, String requestId) {
        if (requestId == null || !requestId.matches(
                "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return KEY_PREFIX + actorId + ":" + requestId;
    }

    private void requirePayload(String json) {
        if (json == null || json.getBytes(StandardCharsets.UTF_8).length > MAX_PAYLOAD_BYTES) {
            throw new BusinessException(Code.ADMIN_PERMISSION_RECORD_INVALID);
        }
        var node = JsonPayloads.parseJson(json);
        if (node == null || !node.isObject()) {
            throw new BusinessException(Code.ADMIN_PERMISSION_RECORD_INVALID);
        }
    }

    private void record(CurrentUserIdentity actor, AdminPermissionCommandDTO command, String action,
            String before, String after) {
        audit.recordSystemExecutionAction(actor.userId(), "command_request", command.commandId(), action, before,
                after, "succeeded", String.valueOf(Code.SUCCESS.getCode()),
                JsonPayloads.objectNode().put("scopeHash", command.scopeHash()).put("requestId", command.requestId()),
                command.commandId(), 0L);
    }
}
