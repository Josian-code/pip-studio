package com.pip.studio.module.admin.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import org.springframework.stereotype.Service;

/**
 * 后台访问校验服务。
 */
@Service
public class AdminAccessService {

    /**
     * 校验当前身份是否为系统管理员。
     *
     * @param user 当前用户身份
     */
    public void requireAdmin(CurrentUserIdentity user) {
        if (user == null || !"admin".equalsIgnoreCase(user.role())) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
    }
}
