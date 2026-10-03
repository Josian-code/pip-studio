package com.pip.studio.module.account.service;

import com.pip.studio.common.enums.AdminPermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.mapper.TbSocialPlatformMapper;
import com.pip.studio.module.account.model.dto.SocialPlatformAlertDTO;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/** 平台级告警读取 Owner；只聚合治理事实，不创建第二套状态机。 */
@Service
@RequiredArgsConstructor
public class SocialPlatformAlertQueryService {
    private final TbSocialPlatformMapper platformMapper;
    private final AdminPermissionService permissions;

    public List<SocialPlatformAlertDTO> query(CurrentUserIdentity actor, String platformKey) {
        permissions.require(actor, AdminPermissionEnum.SOCIAL_PLATFORM_READ);
        if (platformKey == null || platformKey.isBlank()) {
            throw new BusinessException(com.pip.studio.common.code.Code.PARAM_VERIFY_FAILED);
        }
        return platformMapper.selectAlertSummary(platformKey);
    }
}
