package com.pip.studio.module.user.service;

import com.pip.studio.module.user.entity.TbUser;
import com.pip.studio.module.user.mapper.TbUserMapper;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 用户跨模块引用查询服务。
 */
@Service
@RequiredArgsConstructor
public class UserReferenceService {

    private final TbUserMapper userMapper;

    /**
     * 查询管理授权对象的最小身份，保留停用/删除对象以便撤销残留权限。
     *
     * @param userId 明确目标用户 ID
     * @param lock 是否加入调用方写事务共享锁定身份状态
     * @return 最小身份；不存在为空，不授予任何职责
     */
    public com.pip.studio.module.user.model.dto.UserPermissionSubjectDTO permissionSubject(Long userId, boolean lock) {
        if (userId == null || userId <= 0) {
            return null;
        }
        if (lock && (!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
                || org.springframework.transaction.support.TransactionSynchronizationManager.isCurrentTransactionReadOnly())) {
            throw new IllegalStateException("授权对象身份锁必须处于调用方写事务内");
        }
        var row = userMapper.selectPermissionSubject(userId, lock);
        return row == null ? null : new com.pip.studio.module.user.model.dto.UserPermissionSubjectDTO(row.getId(),
                Integer.valueOf(0).equals(row.getDeleted()) ? text(row.getName()) : "",
                Integer.valueOf(0).equals(row.getDeleted()) && "active".equals(row.getStatus()));
    }

    /**
     * 重新读取有效用户身份，供显式管理授权使用；不信任旧会话中的角色/状态。
     *
     * @param userId 已认证操作者 ID
     * @param lock 是否随当前写事务共享锁定用户状态，不能在无事务或只读事务中要求锁
     * @return 最小有效身份，停用/删除/不存在为空；不读取密码或联系方式
     */
    public UserRefDTO activeAccessIdentity(Long userId, boolean lock) {
        if (userId == null || userId <= 0) {
            return null;
        }
        if (lock && (!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
                || org.springframework.transaction.support.TransactionSynchronizationManager.isCurrentTransactionReadOnly())) {
            throw new IllegalStateException("身份锁必须处于调用方写事务内");
        }
        return toUserRef(userMapper.selectActiveAccessIdentity(userId, lock));
    }

    /**
     * 查询用户引用快照。
     *
     * @param userId 用户 ID
     * @return 用户引用快照，不存在时返回 null
     */
    public UserRefDTO userRef(Long userId) {
        if (userId == null) {
            return null;
        }
        return toUserRef(userMapper.selectById(userId));
    }

    /**
     * 批量查询用户引用快照。
     *
     * @param userIds 用户 ID 集合
     * @return 用户 ID 到引用快照的映射
     */
    public Map<Long, UserRefDTO> userRefs(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, UserRefDTO> result = new HashMap<>();
        for (Long userId : userIds) {
            UserRefDTO user = userRef(userId);
            if (user != null) {
                result.put(user.userId(), user);
            }
        }
        return result;
    }

    /**
     * 查询后台可见用户引用快照列表。
     *
     * @return 用户引用快照列表
     */
    public List<UserRefDTO> listUserRefsForAdmin() {
        return userMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<TbUser>()
                        .orderByAsc(TbUser::getId))
                .stream()
                .map(this::toUserRef)
                .filter(user -> user != null)
                .sorted(Comparator.comparing(UserRefDTO::userId))
                .toList();
    }

    private UserRefDTO toUserRef(TbUser user) {
        if (user == null || user.getId() == null) {
            return null;
        }
        return new UserRefDTO(
                user.getId(),
                text(user.getName()),
                text(user.getRole()),
                user.getCreateTime()
        );
    }

    private String text(String value) {
        return value == null ? "" : value.trim();
    }
}
