package com.pip.studio.module.account.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.mapper.TbPlatformAccountMapper;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 平台账号跨模块引用查询服务。
 */
@Service
@RequiredArgsConstructor
public class PlatformAccountReferenceService {

    /**
     * 平台账号 active 状态。
     */
    private static final String STATUS_ACTIVE = "active";

    private final TbPlatformAccountMapper platformAccountMapper;

    /**
     * 查询工作空间当前激活平台账号快照。
     *
     * @param workspaceId 工作空间 ID
     * @return 平台账号快照，不存在时返回 null
     */
    public PlatformAccountShellDTO activeShellByWorkspaceId(Long workspaceId) {
        if (workspaceId == null) {
            return null;
        }
        TbPlatformAccount account = platformAccountMapper.selectOne(new LambdaQueryWrapper<TbPlatformAccount>()
                .eq(TbPlatformAccount::getWorkspaceId, workspaceId)
                .eq(TbPlatformAccount::getStatus, STATUS_ACTIVE)
                .orderByDesc(TbPlatformAccount::getActive)
                .orderByDesc(TbPlatformAccount::getUpdateTime)
                .last("limit 1"));
        return toShell(account);
    }

    /**
     * 查询后台可见平台账号引用快照列表。
     *
     * @return 平台账号快照列表
     */
    public List<PlatformAccountShellDTO> listShellsForAdmin() {
        return platformAccountMapper.selectList(new LambdaQueryWrapper<TbPlatformAccount>()
                        .orderByAsc(TbPlatformAccount::getId))
                .stream()
                .map(this::toShell)
                .filter(account -> account != null)
                .toList();
    }

    private PlatformAccountShellDTO toShell(TbPlatformAccount account) {
        if (account == null) {
            return null;
        }
        return PlatformAccountShellDTO.builder()
                .id(account.getId())
                .workspaceId(account.getWorkspaceId())
                .platformKey(account.getPlatformKey())
                .name(account.getName())
                .active(Boolean.TRUE.equals(account.getActive()))
                .build();
    }
}
