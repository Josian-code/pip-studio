package com.pip.studio.module.inspiration.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.inspiration.model.form.InspirationSavedItemForm;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.model.dto.HotspotHeatChannelCapacityRow;
import com.pip.studio.module.inspiration.model.dto.HotspotSourceContext;
import com.pip.studio.module.inspiration.model.dto.InspirationLatestCursorRow;
import com.pip.studio.module.inspiration.model.dto.InspirationSubscriptionDetailRow;
import com.pip.studio.module.inspiration.model.dto.InspirationSubscriptionItemRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 灵感渠道内容事实 Mapper。
 */
@Mapper
public interface TbInspirationChannelItemMapper extends BaseMapper<TbInspirationChannelItem> {

    /** 批量刷新内容未变条目的运行字段，返回成功更新的主键与版本。 */
    List<TbInspirationChannelItem> updateRuntimeBatch(@Param("items") Collection<TbInspirationChannelItem> items);

    /**
     * 批量写入渠道内容事实；同一渠道稳定条目已存在时更新当前事实并返回实际数据库主键。
     *
     * @param items 待写入渠道事实
     * @return 已写入事实，至少包含主键和渠道条目 key
     */
    List<TbInspirationChannelItem> upsertBatch(
            @Param("items") Collection<TbInspirationChannelItem> items
    );

    /**
     * 查询同渠道在榜上下文及候选引用的掉榜来源，避免加载无关历史条目。
     *
     * @param candidateItemIds 本批候选实际引用的来源条目 ID
     */
    List<TbInspirationChannelItem> listHeatRecalculationItems(
            @Param("channelIds") Collection<Long> channelIds,
            @Param("candidateItemIds") Collection<Long> candidateItemIds,
            @Param("cutoffTime") LocalDateTime cutoffTime,
            @Param("calculatedAt") LocalDateTime calculatedAt
    );

    /**
     * 聚合原有效来源范围内每渠道的榜单容量标量，保留历史掉榜来源对 sourceTopN 的影响。
     */
    List<HotspotHeatChannelCapacityRow> listHeatRecalculationCapacities(
            @Param("channelIds") Collection<Long> channelIds,
            @Param("cutoffTime") LocalDateTime cutoffTime,
            @Param("calculatedAt") LocalDateTime calculatedAt
    );

    /**
     * 按来源明确删除或撤回信号中的稳定身份查询已有渠道事实。
     * 空身份集合不会命中任何记录，调用方不得据此创建占位事实。
     */
    List<TbInspirationChannelItem> selectRemovalCandidates(
            @Param("channelId") Long channelId,
            @Param("channelItemKeys") Collection<String> channelItemKeys,
            @Param("externalIds") Collection<String> externalIds,
            @Param("canonicalUrlHashes") Collection<String> canonicalUrlHashes
    );

    /**
     * 按渠道内容事实 ID 查询热点来源上下文。
     *
     * @param channelItemId 渠道内容事实 ID
     * @return 来源渠道、平台和展示字段快照
     */
    HotspotSourceContext selectHotspotSourceContext(@Param("channelItemId") Long channelItemId);

    /**
     * 查询当前用户已关注订阅频道的混合时间流。
     *
     * @return 订阅时间流
     */
    List<InspirationSubscriptionItemRow> listSubscriptionTimeline(
            @Param("workspaceId") Long workspaceId,
            @Param("userId") Long userId,
            @Param("channelId") Long channelId,
            @Param("platformId") Long platformId,
            @Param("inspirationType") String inspirationType,
            @Param("keyword") String keyword,
            @Param("cursorFeedTime") LocalDateTime cursorFeedTime,
            @Param("cursorItemId") Long cursorItemId,
            @Param("limit") Integer limit,
            @Param("unreadOnly") boolean unreadOnly
    );

    List<InspirationSubscriptionItemRow> listSavedItems(
            @Param("workspaceId") Long workspaceId,
            @Param("userId") Long userId,
            @Param("savedView") String savedView,
            @Param("keyword") String keyword,
            @Param("cursorFeedTime") LocalDateTime cursorFeedTime,
            @Param("cursorItemId") Long cursorItemId,
            @Param("limit") int limit,
            @Param("unreadOnly") boolean unreadOnly
    );

    int setReadState(@Param("workspaceId") Long workspaceId, @Param("userId") Long userId,
                     @Param("channelId") Long channelId, @Param("itemIds") List<Long> itemIds,
                     @Param("unread") boolean unread);

    int clearReadOverrides(@Param("workspaceId") Long workspaceId, @Param("userId") Long userId,
                           @Param("channelId") Long channelId);

    int saveItem(@Param("workspaceId") Long workspaceId, @Param("userId") Long userId,
                 @Param("form") InspirationSavedItemForm form);

    int updateSavedItem(@Param("workspaceId") Long workspaceId, @Param("userId") Long userId,
                        @Param("form") InspirationSavedItemForm form);

    /**
     * 查询系统订阅目录频道最近的公开内容，用于订阅前预览。
     *
     * @return 最近公开内容
     */
    List<InspirationSubscriptionItemRow> listDiscoveryChannelPreview(
            @Param("channelId") Long channelId,
            @Param("limit") Integer limit
    );

    /**
     * 按条目 ID 查询当前用户可阅读的订阅详情。
     *
     * @return 订阅详情
     */
    InspirationSubscriptionDetailRow selectReadableSubscriptionDetail(
            @Param("workspaceId") Long workspaceId,
            @Param("userId") Long userId,
            @Param("itemId") Long itemId
    );

    /**
     * 查询归一化热点下可公开阅读的来源详情。
     *
     * @return 热点来源详情
     */
    InspirationSubscriptionDetailRow selectHotspotSourceDetail(
            @Param("hotspotItemId") Long hotspotItemId,
            @Param("itemId") Long itemId
    );

    /**
     * 查询每个 active 订阅频道的最新稳定游标。
     *
     * @return 频道最新游标
     */
    List<InspirationLatestCursorRow> listLatestSubscriptionCursors(
            @Param("workspaceId") Long workspaceId,
            @Param("userId") Long userId,
            @Param("channelId") Long channelId
    );
    /** 锁定一批已过期事实；保留人工分类及已隐藏的大正文补偿凭据。 */
    List<TbInspirationChannelItem> listExpiredRetentionCandidates(
            @Param("now") LocalDateTime now,
            @Param("afterId") Long afterId,
            @Param("limit") int limit
    );

    /** 只隐藏仍已到期的选中事实，返回实际从可见状态转为过期的 ID。 */
    List<Long> markExpiredRetentionCandidates(
            @Param("itemIds") Collection<Long> itemIds,
            @Param("now") LocalDateTime now
    );

    /** 物理回收已隐藏、无正文对象且未被人工分类保护的过期事实。 */
    List<Long> physicalDeleteExpiredRetentionItems(
            @Param("itemIds") Collection<Long> itemIds,
            @Param("now") LocalDateTime now
    );
}
