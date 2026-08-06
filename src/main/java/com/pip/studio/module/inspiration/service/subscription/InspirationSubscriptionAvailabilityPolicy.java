package com.pip.studio.module.inspiration.service.subscription;

import com.pip.studio.module.inspiration.entity.TbInspirationChannel;

/**
 * 订阅渠道可用性规则，统一发现目录、直接订阅和参数模板订阅的状态判断。
 */
public final class InspirationSubscriptionAvailabilityPolicy {

    public static final String STATUS_AVAILABLE = "available";
    public static final String STATUS_MAINTENANCE = "maintenance";
    public static final String MAINTENANCE_MESSAGE = "该订阅渠道正在维护中，暂时无法订阅";

    private InspirationSubscriptionAvailabilityPolicy() {
    }

    /**
     * 判断持久化渠道当前是否可以创建订阅。
     *
     * @param channel 渠道实体
     * @return 订阅可用性
     */
    public static Availability evaluate(TbInspirationChannel channel) {
        if (channel == null) {
            return maintenance();
        }
        return evaluate(
                channel.getEntryType(),
                channel.getCollectMode(),
                channel.getSubscriptionEnabled(),
                channel.getFollowable(),
                channel.getLifecycleStatus(),
                channel.getConfigStatus(),
                channel.getComplianceStatus(),
                channel.getManualRequired()
        );
    }

    /**
     * 判断目录查询行当前是否可以创建订阅。
     *
     * @param entryType          目录入口类型
     * @param subscriptionEnabled 是否具备订阅能力
     * @param followable         是否允许直接关注
     * @param lifecycleStatus    生命周期状态
     * @param configStatus       配置状态
     * @param complianceStatus   合规状态
     * @param manualRequired     是否需要人工维护
     * @return 订阅可用性
     */
    public static Availability evaluate(
            String entryType,
            Boolean subscriptionEnabled,
            Boolean followable,
            String lifecycleStatus,
            String configStatus,
            String complianceStatus,
            Boolean manualRequired
    ) {
        return evaluate(
                entryType,
                "rss",
                subscriptionEnabled,
                followable,
                lifecycleStatus,
                configStatus,
                complianceStatus,
                manualRequired
        );
    }

    public static Availability evaluate(
            String entryType,
            String collectMode,
            Boolean subscriptionEnabled,
            Boolean followable,
            String lifecycleStatus,
            String configStatus,
            String complianceStatus,
            Boolean manualRequired
    ) {
        InspirationChannelStatePolicy.State state = InspirationChannelStatePolicy.evaluate(
                entryType,
                collectMode,
                false,
                subscriptionEnabled,
                false,
                true,
                followable,
                lifecycleStatus,
                configStatus,
                complianceStatus,
                manualRequired,
                "manual_required"
        );
        return state.followable() ? available() : maintenance();
    }

    private static Availability available() {
        return new Availability(true, STATUS_AVAILABLE);
    }

    private static Availability maintenance() {
        return new Availability(false, STATUS_MAINTENANCE);
    }

    /**
     * 订阅可用性结果。
     *
     * @param available 当前是否允许订阅
     * @param status    available 或 maintenance
     */
    public record Availability(boolean available, String status) {
    }
}
