package com.pip.studio.module.admin.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AdminPermissionEnum;
import com.pip.studio.common.enums.AdminCommandTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.admin.entity.TbAdminPermissionGrant;
import com.pip.studio.module.admin.mapper.TbAdminPermissionGrantMapper;
import com.pip.studio.module.admin.model.dto.*;
import com.pip.studio.module.admin.model.form.AdminPermissionDecisionForm;
import com.pip.studio.module.admin.model.form.AdminPermissionPrepareForm;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.execution.model.dto.AdminPermissionCommandDTO;
import com.pip.studio.module.execution.service.AdminPermissionCommandService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.model.dto.UserPermissionSubjectDTO;
import com.pip.studio.module.user.service.UserReferenceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import static com.pip.studio.common.enums.AdminPermissionEnum.PERMISSION_MANAGE;
import static com.pip.studio.module.execution.service.CommandService.*;

/** 全局职责变更 Owner。没有总角色自动提权、自授权、全量授权或任意权限键入口。 */
@Service
@RequiredArgsConstructor
public class AdminPermissionMaintenanceService {
    /** 同步权限维护事务上限，单位秒，包含授权/身份/命令/目标记录锁等待。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;
    /** 当前授权快照格式版本；未来升级不能改写历史含义。 */
    private static final int SNAPSHOT_VERSION = 1;
    /** 线上可维护集合严格排除授权管理自身。 */
    private static final List<AdminPermissionEnum> DUTIES = Arrays.stream(AdminPermissionEnum.values())
            .filter(AdminPermissionEnum::isSocialPlatformDuty).toList();
    /** 有界数据库 IN 条件，不接受任意客户端集合。 */
    private static final List<String> DUTY_KEYS = DUTIES.stream().map(AdminPermissionEnum::getValue).sorted().toList();
    /** 正式权限变更的固定审计动作。 */
    private static final String CHANGE_ACTION = AdminCommandTypeEnum.PERMISSION_CHANGE.getValue();
    private final AdminPermissionService permissions;
    private final UserReferenceService users;
    private final TbAdminPermissionGrantMapper grants;
    private final AdminPermissionCommandService commands;
    private final AuditLogService audit;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    /**
     * 查询一个明确对象的六项社交平台职责；不全量枚举用户或暴露联系方式。
     *
     * @param actor 当前授权管理员
     * @param subjectUserId 明确用户 ID
     * @return 包含缺记录/停用/删除区别的有限快照，不初始化记录
     */
    public AdminPermissionSubjectDTO subject(CurrentUserIdentity actor, Long subjectUserId) {
        permissions.require(actor, PERMISSION_MANAGE);
        var subject = requireSubject(subjectUserId, false);
        var rows = grants.subjectGrants(subjectUserId, DUTY_KEYS).stream()
                .collect(Collectors.toMap(TbAdminPermissionGrant::getPermissionKey, row -> row));
        var items = DUTIES.stream().map(permission -> {
            var row = rows.get(permission.getValue());
            return new AdminPermissionSubjectDTO.GrantDTO(permission, row == null ? null : row.getId(),
                    row == null ? null : row.getVersion(), row != null && Boolean.TRUE.equals(row.getEnabled()),
                    row != null && !Integer.valueOf(0).equals(row.getDeleted()));
        }).toList();
        return new AdminPermissionSubjectDTO(subject.userId(), subject.name(), subject.active(), items);
    }

    /**
     * 将用户查看过的目标、职责、CAS 和原因冻结成需原操作者确认的 Command。
     *
     * @param actor 当前具备显式授权管理职责的操作者
     * @param form 单一对象/职责变更和永久 UUID
     * @return 原准备或原成功/取消结果；不实际授予或撤销
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public AdminPermissionOperationDTO prepare(CurrentUserIdentity actor, AdminPermissionPrepareForm form) {
        permissions.require(actor, PERMISSION_MANAGE);
        requireForm(form);
        requireTarget(actor, form.subjectUserId(), form.permission());
        commands.lockRequest(actor, form.requestId());
        var prior = commands.find(actor, form.requestId());
        if (prior != null) {
            var result = operation(prior);
            var change = result.change();
            if (!Objects.equals(change.subjectUserId(), form.subjectUserId()) || change.permission() != form.permission()
                    || change.enabled() != form.enabled()
                    || !Objects.equals(change.expectedVersion(), form.expectedVersion())
                    || !Objects.equals(change.reason(), form.reason())) {
                throw new BusinessException(Code.ADMIN_PERMISSION_CONFIRMATION_INVALID);
            }
            return result;
        }
        var subject = requireSubject(form.subjectUserId(), true);
        if (form.enabled() && !subject.active()) {
            throw new BusinessException(Code.ADMIN_PERMISSION_SUBJECT_INVALID);
        }
        var row = grants.lockGrant(form.subjectUserId(), form.permission().getValue());
        checkRow(row);
        if (!Objects.equals(form.expectedVersion(), row == null ? null : row.getVersion())) {
            throw new BusinessException(Code.ADMIN_PERMISSION_VERSION_CONFLICT);
        }
        boolean before = row != null && Boolean.TRUE.equals(row.getEnabled());
        if (before == form.enabled()) {
            throw new BusinessException(Code.ADMIN_PERMISSION_NO_CHANGE);
        }
        var change = new AdminPermissionChangeDTO(SNAPSHOT_VERSION, subject.userId(), subject.name(), form.permission(),
                row == null ? null : row.getId(), form.expectedVersion(), before, form.enabled(), form.reason());
        return operation(commands.prepare(actor, form.requestId(), encode(change)));
    }

    /**
     * 确认原快照并同事务写入授权、确认、命令终态和审计；不允许换内容或自授权。
     *
     * @param actor 原授权管理员，执行时重新核实当前职责
     * @param form 原命令及用户查看摘要
     * @return 原不可变成功结果；重放不覆盖后来的职责变更
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public AdminPermissionOperationDTO confirm(CurrentUserIdentity actor, AdminPermissionDecisionForm form) {
        permissions.require(actor, PERMISSION_MANAGE);
        requireForm(form);
        var command = requireDecision(actor, form);
        var original = operation(command);
        if (STATUS_SUCCEEDED.equals(command.status())) {
            return original;
        }
        if (!STATUS_AWAITING_CONFIRMATION.equals(command.status())) {
            throw new BusinessException(Code.ADMIN_PERMISSION_CONFIRMATION_INVALID);
        }
        var change = original.change();
        requireTarget(actor, change.subjectUserId(), change.permission());
        var subject = requireSubject(change.subjectUserId(), true);
        if (change.enabled() && !subject.active()) {
            throw new BusinessException(Code.ADMIN_PERMISSION_SUBJECT_INVALID);
        }
        var row = grants.lockGrant(change.subjectUserId(), change.permission().getValue());
        checkRow(row);
        if (!Objects.equals(change.grantId(), row == null ? null : row.getId())
                || !Objects.equals(change.expectedVersion(), row == null ? null : row.getVersion())
                || change.previousEnabled() != (row != null && Boolean.TRUE.equals(row.getEnabled()))) {
            throw new BusinessException(Code.ADMIN_PERMISSION_VERSION_CONFLICT);
        }
        boolean inserting = row == null;
        if (inserting) {
            row = new TbAdminPermissionGrant();
            row.setId(IdWorker.getId());
            row.setSubjectUserId(change.subjectUserId());
            row.setPermissionKey(change.permission().getValue());
            row.setCreateUserId(actor.userId());
        }
        row.setEnabled(change.enabled());
        row.setReason(change.reason());
        row.setUpdateUserId(actor.userId());
        int affected = inserting ? grants.insertGrant(row) : grants.changeGrant(row, change.expectedVersion());
        if (affected != 1) {
            throw new BusinessException(Code.ADMIN_PERMISSION_VERSION_CONFLICT);
        }
        long version = inserting ? 0L : change.expectedVersion() + 1;
        var result = new AdminPermissionChangeResultDTO(row.getId(), change.subjectUserId(), change.permission(),
                change.enabled(), version);
        // 完成时再次以数据库时钟校验期限；即使刚才已改授权，失败也随外层事务一起回滚。
        var completed = commands.finish(actor, command.commandId(), form.scopeHash(), true, encode(result));
        audit.recordSystemExecutionAction(actor.userId(), "admin_permission_grant", row.getId(), CHANGE_ACTION,
                change.previousEnabled() ? "enabled" : "disabled", change.enabled() ? "enabled" : "disabled",
                "succeeded", String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("subjectUserId", change.subjectUserId().toString())
                        .put("permission", change.permission().getValue()).put("expectedVersion", change.expectedVersion())
                        .put("version", version).put("scopeHash", command.scopeHash()).put("reason", change.reason()),
                command.commandId(), 0L);
        return operation(completed);
    }

    /**
     * 原操作者取消待确认动作，过期也可取消；与成功竞争时不能撤销已经完成的授权。
     *
     * @param actor 原授权管理员
     * @param form 原命令与摘要
     * @return 原取消结果，取消后不能重新确认，须新准备
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public AdminPermissionOperationDTO cancel(CurrentUserIdentity actor, AdminPermissionDecisionForm form) {
        permissions.require(actor, PERMISSION_MANAGE);
        requireForm(form);
        var command = requireDecision(actor, form);
        if (STATUS_CANCELED.equals(command.status())) {
            return operation(command);
        }
        return operation(commands.finish(actor, command.commandId(), form.scopeHash(), false, "{}"));
    }

    /**
     * 按原命令只读查询原请求和结果，不把历史授权结果当成当前权限。
     *
     * @param actor 原授权管理员
     * @param commandId 原命令 ID
     * @return 原操作事实；其他人或不存在拒绝
     */
    public AdminPermissionOperationDTO detail(CurrentUserIdentity actor, Long commandId) {
        return operation(commands.read(actor, commandId, false));
    }

    /**
     * 原 UUID 只读恢复，查不到不自动重新准备或执行。
     *
     * @param actor 原授权管理员
     * @param requestId 原小写 UUID
     * @return 已提交准备/执行结果，未观察到记录为空
     */
    public AdminPermissionOperationDTO recover(CurrentUserIdentity actor, String requestId) {
        var command = commands.find(actor, requestId);
        return command == null ? null : operation(command);
    }

    private AdminPermissionCommandDTO requireDecision(CurrentUserIdentity actor, AdminPermissionDecisionForm form) {
        var command = commands.read(actor, form.commandId(), true);
        if (!Objects.equals(command.scopeHash(), form.scopeHash())) {
            throw new BusinessException(Code.ADMIN_PERMISSION_CONFIRMATION_INVALID);
        }
        return command;
    }

    private AdminPermissionOperationDTO operation(AdminPermissionCommandDTO command) {
        var change = decode(command.requestJson(), AdminPermissionChangeDTO.class);
        if (!change.permission().isSocialPlatformDuty() || change.enabled() == change.previousEnabled()
                || ((change.grantId() == null) != (change.expectedVersion() == null))
                || (change.grantId() == null && change.previousEnabled())) {
            throw new BusinessException(Code.ADMIN_PERMISSION_RECORD_INVALID);
        }
        AdminPermissionChangeResultDTO result = null;
        if (STATUS_SUCCEEDED.equals(command.status())) {
            result = decode(command.resultJson(), AdminPermissionChangeResultDTO.class);
            long expectedResultVersion = change.expectedVersion() == null ? 0L : change.expectedVersion() + 1;
            if (!Objects.equals(result.subjectUserId(), change.subjectUserId()) || result.permission() != change.permission()
                    || result.enabled() != change.enabled() || result.version() != expectedResultVersion
                    || (change.grantId() != null && !change.grantId().equals(result.grantId()))) {
                throw new BusinessException(Code.ADMIN_PERMISSION_RECORD_INVALID);
            }
        } else if (!JsonPayloads.objectNode().equals(JsonPayloads.parseJson(command.resultJson()))) {
            throw new BusinessException(Code.ADMIN_PERMISSION_RECORD_INVALID);
        }
        return new AdminPermissionOperationDTO(command, change, result);
    }

    private void requireTarget(CurrentUserIdentity actor, Long subjectId, AdminPermissionEnum permission) {
        if (!permission.isSocialPlatformDuty()) {
            throw new BusinessException(Code.ADMIN_PERMISSION_DENIED);
        }
        if (Objects.equals(actor.userId(), subjectId)) {
            throw new BusinessException(Code.ADMIN_PERMISSION_SUBJECT_INVALID);
        }
    }

    private UserPermissionSubjectDTO requireSubject(Long userId, boolean lock) {
        var subject = users.permissionSubject(userId, lock);
        if (subject == null) {
            throw new BusinessException(Code.ADMIN_PERMISSION_SUBJECT_INVALID);
        }
        return subject;
    }

    private void checkRow(TbAdminPermissionGrant row) {
        if (row != null && (row.getId() == null || row.getId() <= 0
                || !Integer.valueOf(0).equals(row.getDeleted()) || row.getEnabled() == null
                || row.getVersion() == null || row.getVersion() < 0 || row.getVersion() == Long.MAX_VALUE)) {
            throw new BusinessException(Code.ADMIN_PERMISSION_RECORD_INVALID);
        }
    }

    private void requireForm(Object form) {
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }

    private String encode(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new BusinessException(Code.ADMIN_PERMISSION_RECORD_INVALID);
        }
    }

    private <T> T decode(String json, Class<T> type) {
        try {
            T result = objectMapper.readerFor(type).with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                    .readValue(json);
            if (result == null || !validator.validate(result).isEmpty()) {
                throw new BusinessException(Code.ADMIN_PERMISSION_RECORD_INVALID);
            }
            return result;
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new BusinessException(Code.ADMIN_PERMISSION_RECORD_INVALID);
        }
    }
}
