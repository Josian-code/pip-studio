package com.pip.studio.module.admin.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.code.BaseCode;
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
        requireAdmin(user, Code.ACCESS_DENIED);
    }

    /**
     * 使用业务模块给定的错误码校验系统管理员身份。
     *
     * @param user      当前用户身份
     * @param errorCode 权限拒绝时的稳定业务错误码
     */
    public void requireAdmin(CurrentUserIdentity user, BaseCode errorCode) {
        if (user == null || !"admin".equalsIgnoreCase(user.role())) {
            throw new BusinessException(errorCode == null ? Code.ACCESS_DENIED : errorCode);
        }
    }
}
