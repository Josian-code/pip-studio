package com.pip.studio.module.inspiration.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.inspiration.entity.TbInspirationWebSubSubscription;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * WebSub 订阅技术状态 Mapper。
 */
@Mapper
public interface TbInspirationWebSubSubscriptionMapper
        extends BaseMapper<TbInspirationWebSubSubscription> {

    /**
     * 把停用、失效或已无订阅用户的渠道对应订阅推进到取消动作。
     */
    int markIneligibleSubscriptionsDue(
            @Param("referenceTime") LocalDateTime referenceTime,
            @Param("limit") Integer limit
    );

    /**
     * 多实例原子领取到期的订阅、续期、验证重试或取消动作。
     */
    List<Long> claimDueSubscriptionIds(
            @Param("referenceTime") LocalDateTime referenceTime,
            @Param("reservedUntil") LocalDateTime reservedUntil,
            @Param("limit") Integer limit
    );

    /**
     * hub 验证订阅后原子写入有效租约。
     */
    int confirmSubscription(
            @Param("id") Long id,
            @Param("topicUrl") String topicUrl,
            @Param("leaseSeconds") Integer leaseSeconds,
            @Param("verifiedAt") LocalDateTime verifiedAt,
            @Param("leaseExpiresAt") LocalDateTime leaseExpiresAt,
            @Param("renewAt") LocalDateTime renewAt,
            @Param("diagnosticJson") String diagnosticJson
    );

    /**
     * hub 验证取消后关闭有效订阅。
     */
    int confirmUnsubscribe(
            @Param("id") Long id,
            @Param("topicUrl") String topicUrl,
            @Param("verifiedAt") LocalDateTime verifiedAt,
            @Param("diagnosticJson") String diagnosticJson
    );

    /**
     * 只在仍处于指定协议动作状态时写入请求结果，避免覆盖同步到达的验证回调。
     */
    int markRequestAccepted(
            @Param("id") Long id,
            @Param("expectedStatus") String expectedStatus,
            @Param("requestedAt") LocalDateTime requestedAt,
            @Param("nextActionTime") LocalDateTime nextActionTime,
            @Param("diagnosticJson") String diagnosticJson
    );

    /**
     * 记录通过安全校验的通知并更新时间。
     */
    int markCallbackAccepted(
            @Param("id") Long id,
            @Param("callbackAt") LocalDateTime callbackAt,
            @Param("diagnosticJson") String diagnosticJson
    );
}
