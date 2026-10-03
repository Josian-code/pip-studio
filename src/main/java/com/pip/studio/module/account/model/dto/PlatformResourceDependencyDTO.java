package com.pip.studio.module.account.model.dto;

import com.pip.studio.common.enums.PublishCapabilityReasonEnum;

import java.util.List;

/** 后台平台资源对明确规则版本的只读依赖结论，不读取租户素材或凭据。 */
public record PlatformResourceDependencyDTO(List<PublishCapabilityReasonEnum> blockers) {
    public PlatformResourceDependencyDTO {
        blockers = blockers == null ? List.of() : List.copyOf(blockers);
    }
}
