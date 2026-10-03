package com.pip.studio.module.publish.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.publish.mapper.PlatformDisableImpactMapper;
import com.pip.studio.module.publish.model.dto.PlatformDisableImpactDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 平台级停用影响查询 Owner；只返回脱敏聚合，不读取租户正文。 */
@Service
@RequiredArgsConstructor
public class PlatformDisableImpactQueryService {
    private final PlatformDisableImpactMapper mapper;

    /** 统计指定平台当前仍可能受停用影响的账号、发布包和执行尝试。 */
    public PlatformDisableImpactDTO query(String platformKey) {
        if (platformKey == null || platformKey.isBlank()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var row = mapper.selectImpact(platformKey);
        if (row == null) {
            throw new BusinessException(Code.DB_EXCEPTION, "无法读取平台停用影响，请稍后重试");
        }
        return new PlatformDisableImpactDTO(row.recordedAccountCount(), row.activeConnectionCount(),
                row.pendingPackageCount(), row.pendingExecutionCount(), row.runningAttemptCount(),
                row.unknownAttemptCount());
    }
}
