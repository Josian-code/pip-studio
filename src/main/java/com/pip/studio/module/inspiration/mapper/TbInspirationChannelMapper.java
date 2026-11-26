package com.pip.studio.module.inspiration.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelGovernanceRow;
import com.pip.studio.module.inspiration.model.dto.InspirationDiscoveryCategoryRow;
import com.pip.studio.module.inspiration.model.dto.InspirationDiscoveryChannelRow;
import com.pip.studio.module.inspiration.model.dto.InspirationDiscoveryPlatformRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 灵感渠道 Mapper。
 */
@Mapper
public interface TbInspirationChannelMapper extends BaseMapper<TbInspirationChannel> {
    /** 锁定渠道当前事实，避免采集完成与运营编辑相互覆盖；仅在短事务内调用。 */
    Long lockChannelForUpdate(@Param("channelId") Long channelId);

    /**
     * 为当前事务设置 PostgreSQL 语句超时。
     *
     * @param timeoutMillis 超时毫秒数
     * @return PostgreSQL 应用后的配置文本
     */
    String setLocalStatementTimeout(@Param("timeoutMillis") Integer timeoutMillis);

    /**
     * 多实例原子领取到期渠道，并把下次调度时间推进到短期预约截止时间。
     */
    List<Long> claimDueChannelIds(
            @Param("referenceTime") LocalDateTime referenceTime,
            @Param("reservedUntil") LocalDateTime reservedUntil,
            @Param("limit") Integer limit,
            @Param("coreHotlistLimit") Integer coreHotlistLimit,
            @Param("hotlistLimit") Integer hotlistLimit,
            @Param("subscriptionLimit") Integer subscriptionLimit,
            @Param("activationLimit") Integer activationLimit
    );

    /**
     * 首个 Workspace 关注订阅频道时，把频道标记为等待受控首次激活并立即推进到可调度时间。
     */
    int markSubscriptionActivationPending(
            @Param("channelId") Long channelId,
            @Param("nextCollectTime") LocalDateTime nextCollectTime,
            @Param("reasonCode") String reasonCode
    );

    /**
     * 最后一个 Workspace 取消订阅时，取消尚未完成的首次激活状态。
     */
    int markSubscriptionActivationCancelled(
            @Param("channelId") Long channelId,
            @Param("reasonCode") String reasonCode
    );

    /**
     * 为用户正在查看的订阅来源设置短时调度优先级，不改变渠道永久优先级。
     */
    int markViewingPriority(
            @Param("channelId") Long channelId,
            @Param("nextCollectTime") LocalDateTime nextCollectTime,
            @Param("expiresAt") LocalDateTime expiresAt,
            @Param("reasonCode") String reasonCode
    );

    /**
     * 未成功创建 Job 时缩短本次调度预约，允许渠道尽快重试。
     */
    int releaseDueChannelClaim(
            @Param("channelId") Long channelId,
            @Param("reservedUntil") LocalDateTime reservedUntil,
            @Param("retryAt") LocalDateTime retryAt
    );

    /**
     * 物理分页查询后台渠道治理数据。
     *
     * @return 渠道治理查询行
     */
    List<HotspotChannelGovernanceRow> listGovernanceChannels(
            @Param("channelId") Long channelId,
            @Param("channelIds") List<Long> channelIds,
            @Param("platformKey") String platformKey,
            @Param("status") String status,
            @Param("region") String region,
            @Param("collectMode") String collectMode,
            @Param("capability") String capability,
            @Param("sourceScope") String sourceScope,
            @Param("entryType") String entryType,
            @Param("inspirationType") String inspirationType,
            @Param("catalogVisibility") String catalogVisibility,
            @Param("followable") String followable,
            @Param("configStatus") String configStatus,
            @Param("complianceStatus") String complianceStatus,
            @Param("manualRequired") String manualRequired,
            @Param("issueStatus") String issueStatus,
            @Param("keyword") String keyword,
            @Param("limit") Integer limit,
            @Param("offset") Integer offset
    );

    /**
     * 统计后台渠道治理查询结果。
     *
     * @return 渠道数量
     */
    Long countGovernanceChannels(
            @Param("channelId") Long channelId,
            @Param("channelIds") List<Long> channelIds,
            @Param("platformKey") String platformKey,
            @Param("status") String status,
            @Param("region") String region,
            @Param("collectMode") String collectMode,
            @Param("capability") String capability,
            @Param("sourceScope") String sourceScope,
            @Param("entryType") String entryType,
            @Param("inspirationType") String inspirationType,
            @Param("catalogVisibility") String catalogVisibility,
            @Param("followable") String followable,
            @Param("configStatus") String configStatus,
            @Param("complianceStatus") String complianceStatus,
            @Param("manualRequired") String manualRequired,
            @Param("issueStatus") String issueStatus,
            @Param("keyword") String keyword
    );

    /**
     * 对自定义来源 URL 加事务级数据库锁。
     *
     * @param lockKey 锁 key
     * @return 固定值
     */
    Integer lockCustomSourceUrl(@Param("lockKey") String lockKey);

    /**
     * 尝试获取保留数据清理事务锁。
     *
     * @return 是否成功获取锁
     */
    Boolean tryLockRetentionCleanup();

    /**
     * 查询实际存在可发现 RSS 渠道的平台订阅类型。
     *
     * @return 订阅类型及平台数量
     */
    List<InspirationDiscoveryCategoryRow> listDiscoveryCategories();

    /**
     * 分页查询 RSS 发现平台。
     *
     * @return RSS 发现平台
     */
    List<InspirationDiscoveryPlatformRow> listDiscoveryPlatforms(
            @Param("keyword") String keyword,
            @Param("subscriptionTypeKey") String subscriptionTypeKey,
            @Param("inspirationType") String inspirationType,
            @Param("sort") String sort,
            @Param("limit") Integer limit,
            @Param("offset") Integer offset
    );

    /**
     * 统计 RSS 发现平台数量。
     *
     * @return 平台数量
     */
    Long countDiscoveryPlatforms(
            @Param("keyword") String keyword,
            @Param("subscriptionTypeKey") String subscriptionTypeKey,
            @Param("inspirationType") String inspirationType
    );

    /**
     * 分页查询一个平台下的固定 RSS 和参数模板。
     *
     * @return 平台 RSS 渠道
     */
    List<InspirationDiscoveryChannelRow> listDiscoveryChannels(
            @Param("workspaceId") Long workspaceId,
            @Param("userId") Long userId,
            @Param("platformId") Long platformId,
            @Param("keyword") String keyword,
            @Param("subscriptionTypeKey") String subscriptionTypeKey,
            @Param("inspirationType") String inspirationType,
            @Param("sort") String sort,
            @Param("limit") Integer limit,
            @Param("offset") Integer offset
    );

    /**
     * 统计平台下可发现的 RSS 渠道数量。
     *
     * @return 渠道数量
     */
    Long countDiscoveryChannels(
            @Param("platformId") Long platformId,
            @Param("keyword") String keyword,
            @Param("subscriptionTypeKey") String subscriptionTypeKey,
            @Param("inspirationType") String inspirationType
    );
}
