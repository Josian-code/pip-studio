package com.pip.studio.module.workspace.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.enums.WorkspaceRoleEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserReferenceService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.model.dto.WorkspaceMemberDetail;
import com.pip.studio.module.workspace.model.dto.WorkspaceMemberRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceShellDTO;
import com.pip.studio.module.workspace.entity.TbWorkspace;
import com.pip.studio.module.workspace.mapper.TbWorkspaceMapper;
import com.pip.studio.module.workspace.entity.TbWorkspaceMember;
import com.pip.studio.module.workspace.mapper.TbWorkspaceMemberMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 工作空间用例服务，负责默认工作空间和成员关系骨架。
 */
@Service
@RequiredArgsConstructor
public class WorkspaceService {

    /** 可用空间及成员状态。 */
    public static final String STATUS_ACTIVE = "active";
    /** 已移除成员状态。 */
    public static final String STATUS_REMOVED = "removed";
    /** 空间所有者角色码。 */
    public static final String ROLE_OWNER = WorkspaceRoleEnum.OWNER.getValue();
    /** 空间管理员角色码，不代表系统管理员。 */
    public static final String ROLE_ADMIN = WorkspaceRoleEnum.ADMIN.getValue();

    private final TbWorkspaceMapper workspaceMapper;
    private final TbWorkspaceMemberMapper memberMapper;
    private final UserReferenceService userReferenceService;
    private final AuditLogService auditLogApplicationService;

    /** 已由调用方核实读取权限的有界空间引用查询，只返回名称，不授予成员权限。 */
    public Map<Long, String> names(List<Long> workspaceIds) {
        if (workspaceIds == null || workspaceIds.size() > 100
                || workspaceIds.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (workspaceIds.isEmpty()) return Map.of();
        return workspaceMapper.selectList(new LambdaQueryWrapper<TbWorkspace>()
                        .select(TbWorkspace::getId, TbWorkspace::getName).in(TbWorkspace::getId, workspaceIds))
                .stream().collect(java.util.stream.Collectors.toMap(TbWorkspace::getId,
                        row -> row.getName() == null ? "" : row.getName()));
    }

    /**
     * 确保用户拥有可用的默认工作空间，并成为 owner。
     *
     * @param userId   用户 ID
     * @param userName 用户名，可为空
     * @return 默认工作空间
     */
    @Transactional(rollbackFor = Exception.class)
    TbWorkspace ensureDefaultWorkspace(Long userId, String userName) {
        if (userId == null) {
            throw new BusinessException(Code.USER_NOT_FOUND);
        }
        TbWorkspace existing = findFirstActiveWorkspace(userId);
        if (existing != null) {
            return existing;
        }

        TbWorkspace workspace = new TbWorkspace();
        workspace.setName(defaultWorkspaceName(userName));
        workspace.setOwnerUserId(userId);
        workspace.setDefaultTimezone("Asia/Shanghai");
        workspace.setStatus(STATUS_ACTIVE);
        workspace.setMetaJson("{}");
        workspace.setCreateUserId(userId);
        workspace.setUpdateUserId(userId);
        workspaceMapper.insert(workspace);
        ensureOwnerMember(workspace.getId(), userId, userId);
        return workspace;
    }

    /**
     * 确保用户拥有默认工作空间并返回工作空间 ID。
     *
     * @param userId   用户 ID
     * @param userName 用户名，可为空
     * @return 默认工作空间 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public Long ensureDefaultWorkspaceId(Long userId, String userName) {
        TbWorkspace workspace = ensureDefaultWorkspace(userId, userName);
        return workspace == null ? null : workspace.getId();
    }

    /**
     * 确保用户拥有默认工作空间并返回 Shell 快照。
     *
     * @param userId   用户 ID
     * @param userName 用户名，可为空
     * @return 工作空间 Shell 快照
     */
    @Transactional(rollbackFor = Exception.class)
    public WorkspaceShellDTO ensureDefaultWorkspaceShell(Long userId, String userName) {
        return toShell(ensureDefaultWorkspace(userId, userName));
    }

    /**
     * 只读查询用户最早加入且仍可用的空间，不创建空间或修复成员关系。
     *
     * @param userId 真实操作者 ID
     * @return 已有空间；不存在时返回 null
     */
    public WorkspaceShellDTO findDefaultWorkspaceShell(Long userId) {
        return userId == null ? null : toShell(findFirstActiveWorkspace(userId));
    }

    /**
     * 只读解析指定空间及其有效成员，无成员或停用空间统一拒绝。
     *
     * @param workspaceId 目标空间 ID，不能从其他空间继承角色
     * @param operatorUserId 真实操作者 ID
     * @return 数据库中的当前有效成员，不产生任何写入
     */
    public WorkspaceMemberRefDTO requireWorkspaceMember(Long workspaceId, Long operatorUserId) {
        if (workspaceId == null || operatorUserId == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        TbWorkspace workspace = workspaceMapper.selectById(workspaceId);
        WorkspaceMemberRefDTO member = activeMemberRef(workspaceId, operatorUserId);
        if (workspace == null || !STATUS_ACTIVE.equals(workspace.getStatus()) || member == null
                || WorkspaceRoleEnum.fromValue(member.role()).isEmpty()) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        return member;
    }

    /**
     * 按当前数据库成员关系复核业务权限，不信任请求或历史任务中的角色快照。
     *
     * @param workspaceId 目标空间 ID
     * @param operatorUserId 真实操作者 ID
     * @param permission 所需业务权限
     * @return 当前成员引用，供审计与上下文使用；无权限时抛出业务异常
     */
    public WorkspaceMemberRefDTO requirePermission(Long workspaceId, Long operatorUserId,
                                                    WorkspacePermissionEnum permission) {
        WorkspaceMemberRefDTO member = requireWorkspaceMember(workspaceId, operatorUserId);
        WorkspaceRoleEnum role = WorkspaceRoleEnum.fromValue(member.role()).orElseThrow();
        if (permission == null || !role.getPermissions().contains(permission)) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        return member;
    }

    /**
     * 查询用户可访问的 active 工作空间列表。
     *
     * @param userId 用户 ID
     * @return 工作空间列表
     */
    private List<TbWorkspace> listActiveWorkspaces(Long userId) {
        if (userId == null) {
            return List.of();
        }
        List<TbWorkspaceMember> memberships = memberMapper.selectList(new LambdaQueryWrapper<TbWorkspaceMember>()
                .eq(TbWorkspaceMember::getUserId, userId)
                .eq(TbWorkspaceMember::getStatus, STATUS_ACTIVE)
                .orderByAsc(TbWorkspaceMember::getCreateTime)
                .orderByAsc(TbWorkspaceMember::getId));
        List<TbWorkspace> result = new ArrayList<>();
        for (TbWorkspaceMember membership : memberships) {
            TbWorkspace workspace = workspaceMapper.selectById(membership.getWorkspaceId());
            if (workspace != null && STATUS_ACTIVE.equals(workspace.getStatus())) {
                result.add(workspace);
            }
        }
        return result;
    }

    /**
     * 查询用户可访问的 active 工作空间 Shell 快照列表。
     *
     * @param userId 用户 ID
     * @return 工作空间 Shell 快照列表
     */
    public List<WorkspaceShellDTO> listActiveWorkspaceShells(Long userId) {
        return listActiveWorkspaces(userId).stream()
                .map(this::toShell)
                .toList();
    }

    /**
     * 查询用户在工作空间内的成员关系。
     *
     * @param workspaceId 工作空间 ID
     * @param userId      用户 ID
     * @return 成员关系
     */
    private TbWorkspaceMember getActiveMember(Long workspaceId, Long userId) {
        if (workspaceId == null || userId == null) {
            return null;
        }
        return memberMapper.selectOne(new LambdaQueryWrapper<TbWorkspaceMember>()
                .eq(TbWorkspaceMember::getWorkspaceId, workspaceId)
                .eq(TbWorkspaceMember::getUserId, userId)
                .eq(TbWorkspaceMember::getStatus, STATUS_ACTIVE)
                .last("limit 1"));
    }

    /**
     * 查询用户在工作空间内的成员引用快照，供跨模块权限和租户边界校验使用。
     *
     * @param workspaceId 工作空间 ID
     * @param userId      用户 ID
     * @return 成员引用快照；无 active 成员关系时返回 null
     */
    public WorkspaceMemberRefDTO activeMemberRef(Long workspaceId, Long userId) {
        return toMemberRef(getActiveMember(workspaceId, userId));
    }

    /**
     * 判断用户是否为工作空间 active 成员。
     *
     * @param workspaceId 工作空间 ID
     * @param userId      用户 ID
     * @return true 表示用户是该工作空间 active 成员
     */
    public boolean isActiveMember(Long workspaceId, Long userId) {
        return getActiveMember(workspaceId, userId) != null;
    }

    /**
     * 校验系统任务空间的管理员操作资格，不创建成员关系，也不授予其他租户访问权。
     *
     * @param workspaceId 任务归属空间
     * @param userId 真实操作者 ID
     * @return 仅系统任务空间内、数据库中的现任系统管理员返回 true
     */
    public boolean isSystemWorkspaceOperator(Long workspaceId, Long userId) {
        if (!Long.valueOf(BasicConstant.SYSTEM_WORKSPACE_ID).equals(workspaceId) || userId == null) {
            return false;
        }
        UserRefDTO user = userReferenceService.userRef(userId);
        return user != null && ROLE_ADMIN.equalsIgnoreCase(user.role());
    }

    /**
     * 查询用户在工作空间内的成员角色。
     *
     * @param workspaceId  工作空间 ID
     * @param userId       用户 ID
     * @param defaultValue 无成员关系时返回的默认值
     * @return 成员角色
     */
    public String activeMemberRole(Long workspaceId, Long userId, String defaultValue) {
        TbWorkspaceMember member = getActiveMember(workspaceId, userId);
        return member == null ? defaultValue : member.getRole();
    }

    /**
     * 查询工作空间成员。
     *
     * @param workspaceId 工作空间 ID
     * @return 成员列表
     */
    private List<TbWorkspaceMember> listMembers(Long workspaceId) {
        if (workspaceId == null) {
            return List.of();
        }
        return memberMapper.selectList(new LambdaQueryWrapper<TbWorkspaceMember>()
                .eq(TbWorkspaceMember::getWorkspaceId, workspaceId)
                .eq(TbWorkspaceMember::getStatus, STATUS_ACTIVE)
                .orderByAsc(TbWorkspaceMember::getCreateTime)
                .orderByAsc(TbWorkspaceMember::getId));
    }

    /**
     * 查询工作空间成员详情，要求操作者是当前工作空间成员。
     *
     * @param workspaceId     工作空间 ID
     * @param operatorUserId  操作者用户 ID
     * @return 成员详情列表
     */
    public List<WorkspaceMemberDetail> listMemberDetails(Long workspaceId, Long operatorUserId) {
        requireActiveMember(workspaceId, operatorUserId);
        List<WorkspaceMemberDetail> result = new ArrayList<>();
        List<TbWorkspaceMember> members = listMembers(workspaceId);
        Map<Long, UserRefDTO> users = userReferenceService.userRefs(members.stream()
                .map(TbWorkspaceMember::getUserId)
                .toList());
        for (TbWorkspaceMember member : members) {
            result.add(toDetail(member, users.get(member.getUserId())));
        }
        return result;
    }

    /**
     * 添加或重新激活工作空间成员，要求操作者具备成员管理权限。
     *
     * @param context      工作空间上下文
     * @param memberUserId 成员用户 ID
     * @param role         成员角色
     * @return 成员详情
     */
    @Transactional(rollbackFor = Exception.class)
    public WorkspaceMemberDetail addMember(WorkspaceRequestContext context, Long memberUserId, String role) {
        requireManagePermission(context);
        UserRefDTO user = userReferenceService.userRef(memberUserId);
        if (user == null) {
            throw new BusinessException(Code.USER_NOT_FOUND);
        }
        String safeRole = normalizeRole(role);
        TbWorkspaceMember existing = memberMapper.selectOne(new LambdaQueryWrapper<TbWorkspaceMember>()
                .eq(TbWorkspaceMember::getWorkspaceId, context.getWorkspaceId())
                .eq(TbWorkspaceMember::getUserId, memberUserId)
                .last("limit 1"));
        TbWorkspaceMember member;
        String beforeStatus = existing == null ? null : existing.getStatus();
        if (existing == null) {
            member = new TbWorkspaceMember();
            member.setWorkspaceId(context.getWorkspaceId());
            member.setUserId(memberUserId);
            member.setRole(safeRole);
            member.setStatus(STATUS_ACTIVE);
            member.setInvitedByUserId(context.getOperatorUserId() == null ? 0L : context.getOperatorUserId());
            member.setJoinedTime(LocalDateTime.now());
            member.setMetaJson("{}");
            member.setCreateUserId(context.getOperatorUserId() == null ? 0L : context.getOperatorUserId());
            member.setUpdateUserId(context.getOperatorUserId() == null ? 0L : context.getOperatorUserId());
            memberMapper.insert(member);
        } else {
            memberMapper.update(null, new LambdaUpdateWrapper<TbWorkspaceMember>()
                    .eq(TbWorkspaceMember::getId, existing.getId())
                    .set(TbWorkspaceMember::getRole, safeRole)
                    .set(TbWorkspaceMember::getStatus, STATUS_ACTIVE)
                    .set(TbWorkspaceMember::getInvitedByUserId, context.getOperatorUserId() == null ? 0L : context.getOperatorUserId())
                    .set(TbWorkspaceMember::getJoinedTime, existing.getJoinedTime() == null ? LocalDateTime.now() : existing.getJoinedTime())
                    .set(TbWorkspaceMember::getUpdateUserId, context.getOperatorUserId() == null ? 0L : context.getOperatorUserId())
                    .set(TbWorkspaceMember::getUpdateTime, LocalDateTime.now()));
            member = memberMapper.selectById(existing.getId());
        }
        auditLogApplicationService.recordWorkspaceAction(
                context,
                "workspaceMember",
                member.getId(),
                "workspace.member.add",
                beforeStatus,
                STATUS_ACTIVE,
                memberAuditSummary(memberUserId, safeRole)
        );
        return toDetail(member, user);
    }

    /**
     * 更新成员角色，禁止降级最后一个 owner。
     *
     * @param workspaceId    工作空间 ID
     * @param memberUserId   成员用户 ID
     * @param role           新角色
     * @param operatorUserId 操作者用户 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void updateMemberRole(Long workspaceId, Long memberUserId, String role, Long operatorUserId) {
        String safeRole = normalizeRole(role);
        TbWorkspaceMember member = requireActiveMember(workspaceId, memberUserId);
        if (ROLE_OWNER.equals(member.getRole()) && !ROLE_OWNER.equals(safeRole)) {
            ensureNotLastOwner(workspaceId, memberUserId);
        }
        memberMapper.update(null, new LambdaUpdateWrapper<TbWorkspaceMember>()
                .eq(TbWorkspaceMember::getWorkspaceId, workspaceId)
                .eq(TbWorkspaceMember::getUserId, memberUserId)
                .set(TbWorkspaceMember::getRole, safeRole)
                .set(TbWorkspaceMember::getUpdateUserId, operatorUserId == null ? 0L : operatorUserId)
                .set(TbWorkspaceMember::getUpdateTime, LocalDateTime.now()));
    }

    /**
     * 更新成员角色，要求操作者具备成员管理权限并写审计。
     *
     * @param context      工作空间上下文
     * @param memberUserId 成员用户 ID
     * @param role         新角色
     * @return 成员详情
     */
    @Transactional(rollbackFor = Exception.class)
    public WorkspaceMemberDetail updateMemberRole(WorkspaceRequestContext context, Long memberUserId, String role) {
        requireManagePermission(context);
        String safeRole = normalizeRole(role);
        TbWorkspaceMember before = requireActiveMember(context.getWorkspaceId(), memberUserId);
        updateMemberRole(context.getWorkspaceId(), memberUserId, safeRole, context.getOperatorUserId());
        TbWorkspaceMember after = requireActiveMember(context.getWorkspaceId(), memberUserId);
        auditLogApplicationService.recordWorkspaceAction(
                context,
                "workspaceMember",
                after.getId(),
                "workspace.member.updateRole",
                before.getRole(),
                after.getRole(),
                memberAuditSummary(memberUserId, safeRole)
        );
        return toDetail(after, userReferenceService.userRef(memberUserId));
    }

    /**
     * 移除成员，禁止移除最后一个 owner。
     *
     * @param workspaceId    工作空间 ID
     * @param memberUserId   成员用户 ID
     * @param operatorUserId 操作者用户 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void removeMember(Long workspaceId, Long memberUserId, Long operatorUserId) {
        TbWorkspaceMember member = requireActiveMember(workspaceId, memberUserId);
        if (ROLE_OWNER.equals(member.getRole())) {
            ensureNotLastOwner(workspaceId, memberUserId);
        }
        memberMapper.update(null, new LambdaUpdateWrapper<TbWorkspaceMember>()
                .eq(TbWorkspaceMember::getWorkspaceId, workspaceId)
                .eq(TbWorkspaceMember::getUserId, memberUserId)
                .set(TbWorkspaceMember::getStatus, STATUS_REMOVED)
                .set(TbWorkspaceMember::getUpdateUserId, operatorUserId == null ? 0L : operatorUserId)
                .set(TbWorkspaceMember::getUpdateTime, LocalDateTime.now()));
    }

    /**
     * 移除成员，要求操作者具备成员管理权限并写审计。
     *
     * @param context      工作空间上下文
     * @param memberUserId 成员用户 ID
     * @return 成员详情
     */
    @Transactional(rollbackFor = Exception.class)
    public WorkspaceMemberDetail removeMember(WorkspaceRequestContext context, Long memberUserId) {
        requireManagePermission(context);
        TbWorkspaceMember before = requireActiveMember(context.getWorkspaceId(), memberUserId);
        removeMember(context.getWorkspaceId(), memberUserId, context.getOperatorUserId());
        TbWorkspaceMember after = memberMapper.selectById(before.getId());
        auditLogApplicationService.recordWorkspaceAction(
                context,
                "workspaceMember",
                before.getId(),
                "workspace.member.remove",
                before.getStatus(),
                after == null ? STATUS_REMOVED : after.getStatus(),
                memberAuditSummary(memberUserId, before.getRole())
        );
        return toDetail(after == null ? before : after, userReferenceService.userRef(memberUserId));
    }

    private TbWorkspace findFirstActiveWorkspace(Long userId) {
        return workspaceMapper.findFirstActiveForMember(userId);
    }

    private void ensureOwnerMember(Long workspaceId, Long userId, Long operatorUserId) {
        TbWorkspaceMember existing = memberMapper.selectOne(new LambdaQueryWrapper<TbWorkspaceMember>()
                .eq(TbWorkspaceMember::getWorkspaceId, workspaceId)
                .eq(TbWorkspaceMember::getUserId, userId)
                .last("limit 1"));
        if (existing != null) {
            if (!STATUS_ACTIVE.equals(existing.getStatus()) || !ROLE_OWNER.equals(existing.getRole())) {
                memberMapper.update(null, new LambdaUpdateWrapper<TbWorkspaceMember>()
                        .eq(TbWorkspaceMember::getId, existing.getId())
                        .set(TbWorkspaceMember::getRole, ROLE_OWNER)
                        .set(TbWorkspaceMember::getStatus, STATUS_ACTIVE)
                        .set(TbWorkspaceMember::getUpdateUserId, operatorUserId)
                        .set(TbWorkspaceMember::getUpdateTime, LocalDateTime.now()));
            }
            return;
        }
        TbWorkspaceMember member = new TbWorkspaceMember();
        member.setWorkspaceId(workspaceId);
        member.setUserId(userId);
        member.setRole(ROLE_OWNER);
        member.setStatus(STATUS_ACTIVE);
        member.setInvitedByUserId(operatorUserId == null ? 0L : operatorUserId);
        member.setJoinedTime(LocalDateTime.now());
        member.setMetaJson("{}");
        member.setCreateUserId(operatorUserId == null ? 0L : operatorUserId);
        member.setUpdateUserId(operatorUserId == null ? 0L : operatorUserId);
        memberMapper.insert(member);
    }

    private TbWorkspaceMember requireActiveMember(Long workspaceId, Long userId) {
        TbWorkspaceMember member = getActiveMember(workspaceId, userId);
        if (member == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return member;
    }

    private WorkspaceMemberRefDTO toMemberRef(TbWorkspaceMember member) {
        if (member == null || member.getId() == null) {
            return null;
        }
        return new WorkspaceMemberRefDTO(
                member.getId(),
                member.getWorkspaceId(),
                member.getUserId(),
                member.getRole(),
                member.getStatus(),
                member.getJoinedTime()
        );
    }

    private void requireManagePermission(WorkspaceRequestContext context) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        TbWorkspaceMember operator = requireActiveMember(context.getWorkspaceId(), context.getOperatorUserId());
        if (!ROLE_OWNER.equals(operator.getRole()) && !ROLE_ADMIN.equals(operator.getRole())) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
    }

    private void ensureNotLastOwner(Long workspaceId, Long memberUserId) {
        long ownerCount = memberMapper.selectCount(new LambdaQueryWrapper<TbWorkspaceMember>()
                .eq(TbWorkspaceMember::getWorkspaceId, workspaceId)
                .eq(TbWorkspaceMember::getRole, ROLE_OWNER)
                .eq(TbWorkspaceMember::getStatus, STATUS_ACTIVE));
        if (ownerCount <= 1) {
            throw new BusinessException(Code.STATUS_ERROR);
        }
    }

    private String normalizeRole(String role) {
        if (ROLE_OWNER.equals(role) || ROLE_ADMIN.equals(role) || "editor".equals(role) || "operator".equals(role) || "viewer".equals(role)) {
            return role;
        }
        return "viewer";
    }

    private String defaultWorkspaceName(String userName) {
        String safeName = userName == null ? "" : userName.trim();
        return safeName.isBlank() ? "default-workspace" : safeName + "-workspace";
    }

    private WorkspaceMemberDetail toDetail(TbWorkspaceMember member, UserRefDTO user) {
        if (member == null) {
            return null;
        }
        return WorkspaceMemberDetail.builder()
                .memberId(member.getId())
                .workspaceId(member.getWorkspaceId())
                .userId(member.getUserId())
                .userName(user == null ? "" : user.name())
                .role(member.getRole())
                .status(member.getStatus())
                .joinedTime(member.getJoinedTime())
                .createTime(member.getCreateTime())
                .updateTime(member.getUpdateTime())
                .build();
    }

    private WorkspaceShellDTO toShell(TbWorkspace workspace) {
        if (workspace == null || workspace.getId() == null) {
            return null;
        }
        return new WorkspaceShellDTO(
                workspace.getId(),
                text(workspace.getName()),
                text(workspace.getStatus()),
                text(workspace.getDefaultTimezone())
        );
    }

    private String text(String value) {
        return value == null ? "" : value.trim();
    }

    private JsonNode memberAuditSummary(Long memberUserId, String role) {
        ObjectNode summary = JsonNodeFactory.instance.objectNode();
        summary.put("memberUserId", memberUserId);
        summary.put("role", role);
        return summary;
    }
}
