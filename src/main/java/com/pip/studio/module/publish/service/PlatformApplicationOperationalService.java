package com.pip.studio.module.publish.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformApplicationRuntimeDTO;
import com.pip.studio.module.account.service.PlatformApplicationRuntimeService;
import com.pip.studio.module.external.publish.client.PlatformApplicationProbeRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 发布侧平台应用运行资格 Owner；配置存在不等于对应授权协议已经部署。 */
@Service
@RequiredArgsConstructor
public class PlatformApplicationOperationalService {
    private static final String SERVER_API = "serverApi";

    private final PlatformApplicationRuntimeService applications;
    private final PlatformApplicationProbeRegistry probes;

    /**
     * 校验平台应用是否具备当前交付方式所需的真实协议实现。
     *
     * @param platformKey 平台稳定键
     * @param applicationKey 平台应用稳定键
     * @param deliveryMode 当前场景交付方式
     * @return 无秘密应用运行时摘要
     */
    public PlatformApplicationRuntimeDTO requireOperational(String platformKey, String applicationKey,
            String deliveryMode) {
        PlatformApplicationRuntimeDTO application = applications.resolveActive(platformKey, applicationKey);
        if (!SERVER_API.equals(deliveryMode)) {
            return application;
        }
        if (application.authType() == null || application.authType().isBlank()
                || !probes.supports(platformKey, application.authType())) {
            throw new BusinessException(Code.PLATFORM_APPLICATION_UNAVAILABLE);
        }
        return application;
    }
}
