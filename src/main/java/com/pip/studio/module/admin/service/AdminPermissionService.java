package com.pip.studio.module.admin.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AdminPermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.admin.entity.TbAdminPermissionGrant;
import com.pip.studio.module.admin.mapper.TbAdminPermissionGrantMapper;
import com.pip.studio.module.admin.model.dto.AdminPermissionSnapshotDTO;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserReferenceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** 显式全局职责检查，不从 admin 角色、前端菜单或 Workspace 权限推断授权。 */
@Service
@RequiredArgsConstructor
public class AdminPermissionService {
    /** 枚举是受支持权限的有界白名单，未知表记录不产生能力。 */
    private static final List<String> KNOWN_KEYS = Arrays.stream(AdminPermissionEnum.values())
            .map(AdminPermissionEnum::getValue).sorted().toList();
    private final TbAdminPermissionGrantMapper grants;
    private final UserReferenceService users;

    /**
     * 读取当前操作者显式权限，允许有效普通用户得到空列表；不授予、续期或缓存权限。
     *
     * @param actor 服务端认证身份，只使用其 userId 重新核实有效用户
     * @return 当前启用的受支持权限，不含其他人的授予记录
     */
    public AdminPermissionSnapshotDTO current(CurrentUserIdentity actor) {
        requireActiveActor(actor, false);
        Set<String> enabled = grants.enabledGrants(actor.userId(), KNOWN_KEYS, false).stream()
                .map(TbAdminPermissionGrant::getPermissionKey).collect(Collectors.toSet());
        return new AdminPermissionSnapshotDTO(actor.userId(), Arrays.stream(AdminPermissionEnum.values())
                .filter(permission -> enabled.contains(permission.getValue())).toList());
    }

    /**
     * 重新核实有效用户及全部显式权限；已有写事务中共享锁定身份/授予直到事务结束。
     * 不自动创建事务，避免将配置写入留在权限检查事务之外；只读调用不持有额外长锁。
     *
     * @param actor 服务端认证操作者，不以其 role 或 name 作为权限依据
     * @param required 全部必需的受支持权限，禁止空集合
     */
    public void require(CurrentUserIdentity actor, AdminPermissionEnum... required) {
        if (required == null || required.length == 0 || Arrays.stream(required).anyMatch(value -> value == null)) {
            throw new IllegalArgumentException("管理动作必须声明明确权限");
        }
        boolean lock = TransactionSynchronizationManager.isActualTransactionActive()
                && !TransactionSynchronizationManager.isCurrentTransactionReadOnly();
        requireActiveActor(actor, lock);
        List<String> keys = Arrays.stream(required).map(AdminPermissionEnum::getValue).distinct().sorted().toList();
        Set<String> enabled = grants.enabledGrants(actor.userId(), keys, lock).stream()
                .map(TbAdminPermissionGrant::getPermissionKey).collect(Collectors.toSet());
        if (!enabled.containsAll(keys)) {
            throw new BusinessException(Code.ADMIN_PERMISSION_DENIED);
        }
    }

    private void requireActiveActor(CurrentUserIdentity actor, boolean lock) {
        if (actor == null || users.activeAccessIdentity(actor.userId(), lock) == null) {
            throw new BusinessException(Code.ADMIN_PERMISSION_DENIED);
        }
    }
}
