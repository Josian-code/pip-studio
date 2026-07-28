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
