package com.pip.studio.module.publish.model.dto;

import lombok.Data;

import java.time.LocalDateTime;

/** 管理统计的数据库分组投影；只含定位及计数，不含账号私密配置或发布载荷。 */
@Data
public class PublishManagementStatisticsRowDTO {
    /** 平台批量统计的分组键。 */
    private String platformKey;
    /** 账号批量统计的明确工作空间。 */
    private Long workspaceId;
    /** 账号批量统计的明确账号。 */
    private Long accountId;
    /** 当前发布包数量，单位：个。 */
    private long packageCount;
    /** 实际尝试数量，单位：次。 */
    private long attemptCount;
    /** 草稿已保存包数量，单位：个。 */
    private long draftSavedCount;
    /** 平台仅受理包数量，单位：个。 */
    private long acceptedCount;
    /** 审核中包数量，单位：个。 */
    private long underReviewCount;
    /** 平台正式回执已公开包数量，单位：个。 */
    private long publicCount;
    /** 最新尝试失败包数量，单位：个。 */
    private long failedCount;
    /** 最新结果未知包数量，单位：个。 */
    private long unknownCount;
    /** 最新真实尝试的开始时间，无尝试为空。 */
    private LocalDateTime lastAttemptTime;
}
