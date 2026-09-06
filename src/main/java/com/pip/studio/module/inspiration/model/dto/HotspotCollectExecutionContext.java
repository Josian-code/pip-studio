package com.pip.studio.module.inspiration.model.dto;

import com.pip.studio.common.enums.HotspotCollectTriggerTypeEnum;

/**
 * 单渠道采集领域执行上下文。
 *
 * @param jobId          已领取的 Job ID
 * @param executionToken 本次 Job 领取生成的执行令牌
 * @param workspaceId    当前 Workspace ID
 * @param operatorUserId 操作用户 ID
 * @param triggerType    采集触发方式
 */
public record HotspotCollectExecutionContext(
        Long jobId,
        String executionToken,
        Long workspaceId,
        Long operatorUserId,
        String triggerType,
        Long channelId
) {
    public HotspotCollectExecutionContext(Long jobId, String executionToken, Long workspaceId,
                                         Long operatorUserId, String triggerType) {
        this(jobId, executionToken, workspaceId, operatorUserId, triggerType, null);
    }

    /**
     * 兼容不经过真实队列领取的领域测试和受控调用。
     */
    public HotspotCollectExecutionContext(
            Long jobId,
            Long workspaceId,
            Long operatorUserId,
            String triggerType
    ) {
        this(jobId, "legacy:" + jobId, workspaceId, operatorUserId, triggerType);
    }

    /**
     * 返回规范化后的触发方式。
     *
     * @return 规范触发方式
     */
    public String normalizedTriggerType() {
        return HotspotCollectTriggerTypeEnum.normalizeOrDefault(triggerType);
    }
}
