package com.pip.studio.module.inspiration.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.model.dto.HotspotHeatRankRow;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelItemRow;
import com.pip.studio.module.inspiration.model.dto.HotspotSnapshotStateRow;
import com.pip.studio.module.inspiration.model.dto.HotspotHeatSourceLinkRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 跨渠道归一化热点 Mapper。
 */
@Mapper
public interface TbHotspotItemMapper extends BaseMapper<TbHotspotItem> {

    /** 锁定人工纠偏目标，与保留回收共享同一热点行锁。 */
    TbHotspotItem selectForIndustryCorrection(@Param("itemId") Long itemId);

    /** 按主键游标将滚动窗口外热点转为过期并清除脏标记，返回本批实际变更 ID。 */
    List<Long> expireOutsideRetentionWindow(
            @Param("cutoff") LocalDateTime cutoff,
            @Param("now") LocalDateTime now,
            @Param("afterId") Long afterId,
            @Param("limit") int limit
    );

    /** 有界锁定过期热点；人工纠偏与回收按同一目标行锁串行。 */
    List<Long> listExpiredRetentionCandidates(
            @Param("cutoff") LocalDateTime cutoff,
            @Param("now") LocalDateTime now,
            @Param("limit") int limit
    );

    /** 在取得行锁后的新语句快照中复查期限、人工分类和来源，返回实际物理删除 ID。 */
    List<Long> physicalDeleteExpiredRetentionItems(
            @Param("itemIds") Collection<Long> itemIds,
            @Param("cutoff") LocalDateTime cutoff,
            @Param("now") LocalDateTime now
    );

    /**
     * 按稳定顺序批量申请渠道条目稳定身份事务锁。
     */
    Integer lockChannelItemKeys(@Param("channelItemKeys") Collection<String> channelItemKeys);

    /**
     * 按稳定顺序批量申请热点指纹事务锁。
     */
    Integer lockFingerprints(@Param("fingerprints") Collection<String> fingerprints);

    /**
     * 按稳定顺序批量申请渠道条目事务锁。
     */
    Integer lockChannelItems(@Param("channelItemIds") Collection<Long> channelItemIds);

    /**
     * 插入归一化热点；如果同一未删除热点 key 已存在，则保持原记录不变并返回 0。
     *
     * @param item 归一化热点实体
     * @return 新增行数，冲突时为 0
     */
    int insertIgnoreDuplicateHotspotKey(TbHotspotItem item);

    /** 批量刷新内容未变条目的运行字段，返回成功更新的主键与版本。 */
    List<TbHotspotItem> updateRuntimeBatch(@Param("items") Collection<TbHotspotItem> items);

    /**
     * 批量写入归一化热点；相同热点 key 已存在时更新当前聚合事实并返回实际数据库主键。
     *
     * @param items 待写入热点
     * @return 已写入热点，至少包含主键和热点指纹
     */
    List<TbHotspotItem> upsertBatch(@Param("items") Collection<TbHotspotItem> items);

    /**
     * 尝试获取全局热点热度重算事务锁。
     *
     * @return 是否成功获取锁
     */
    Boolean tryLockGlobalHeatRecalculation();

    /**
     * 判断当前重算时间窗是否存在尚未处理的脏热点。
     *
     * @param cutoffTime 活跃热点时间下限
     * @param windowStart 兼容旧路径保留的重算窗口开始时间
     * @param heatVersion 兼容旧路径保留的热度算法版本
     * @return 是否需要执行全局重算
     */
    Boolean hasGlobalHeatRecalculationDue(
            @Param("cutoffTime") LocalDateTime cutoffTime,
            @Param("windowStart") LocalDateTime windowStart,
            @Param("heatVersion") String heatVersion
    );

    /** 按扫描游标选取下一批脏热点，避免反复变动的小 ID 长期占据队首。 */
    List<TbHotspotItem> listHeatRecalculationCandidatesAfter(
            @Param("cutoffTime") LocalDateTime cutoffTime,
            @Param("limit") Integer limit,
            @Param("afterId") Long afterId
    );

    /**
     * 查询本轮需要补偿的有限热点候选，不展开正文和媒体字段。
     */
    List<TbHotspotItem> listHeatRecalculationCandidates(
            @Param("cutoffTime") LocalDateTime cutoffTime,
            @Param("limit") Integer limit
    );

    /**
     * 查询当前最早的热点重算脏标记时间，供积压年龄监控使用。
     */
    LocalDateTime findOldestHeatRecalculationDirtyTime(@Param("cutoffTime") LocalDateTime cutoffTime);

    /**
     * 按主键游标查询全量活跃热点，供人工低频回填复用 Java 热度计算器。
     */
    List<TbHotspotItem> listAllHeatRecalculationCandidates(
            @Param("cutoffTime") LocalDateTime cutoffTime,
            @Param("limit") Integer limit,
            @Param("afterId") Long afterId
    );

    /**
     * 查询候选热点对应的可执行热榜来源关系。
     */
    List<HotspotHeatSourceLinkRow> listHeatSourceLinks(
            @Param("hotspotItemIds") Collection<Long> hotspotItemIds
    );

    /**
     * 将掉榜或陈旧来源达到衰减时间点的热点标记为待重算。
     */
    int markDecayHotspotsDirty(
            @Param("calculatedAt") LocalDateTime calculatedAt,
            @Param("cutoffTime") LocalDateTime cutoffTime
    );

    /**
     * 渠道榜单发生变化时，标记该渠道参与的全部归一化热点。
     */
    int markHotspotsDirtyByChannelIds(@Param("channelIds") Collection<Long> channelIds);

    /**
     * 平台配置变化时，标记该平台所有热榜渠道参与的归一化热点。
     */
    int markHotspotsDirtyByPlatformIds(@Param("platformIds") Collection<Long> platformIds);

    /**
     * 按读取时版本乐观更新一批热点，跳过其他事务锁定的行；常规调度要求脏状态，全量回填可绕过该条件。
     */
    int updateIncrementalHeat(
            @Param("items") Collection<TbHotspotItem> items,
            @Param("calculatedAt") LocalDateTime calculatedAt,
            @Param("requireDirty") boolean requireDirty
    );

    /**
     * 计算结果未发生业务变化时，仅按读取版本清除脏标记；跳过锁定行并保留脏标记供后续重算。
     */
    int clearHeatRecalculationDirty(@Param("items") Collection<TbHotspotItem> items);

    /**
     * 按当前平台、渠道权重、可信度、新鲜度和跨平台共振重算全部活跃热点热度与趋势。
     *
     * @param cutoffTime 活跃热点时间下限
     * @param calculatedAt 本轮计算时间
     * @param heatVersion 热度算法版本
     * @return 更新热点数量
     */
    int recalculateGlobalHeat(
            @Param("cutoffTime") LocalDateTime cutoffTime,
            @Param("calculatedAt") LocalDateTime calculatedAt,
            @Param("heatVersion") String heatVersion
    );

    /**
     * 批量更新最近一次统一热度变化和趋势状态。
     */
    int updateTrendFacts(@Param("items") Collection<TbHotspotItem> items);

    /**
     * 按来源渠道条目 ID 查询最近更新的归一化热点。
     *
     * @param channelItemId 来源渠道条目 ID
     * @return 最近更新的归一化热点，未命中时返回空
     */
    TbHotspotItem selectLatestBySourceChannelItemId(@Param("channelItemId") Long channelItemId);

    /**
     * 批量查询包含任一来源渠道条目的归一化热点。
     */
    List<TbHotspotItem> selectBySourceChannelItemIds(
            @Param("channelItemIds") Collection<Long> channelItemIds
    );

    /**
     * 批量查询热点按持久化的统一热度分形成的全网排名。
     *
     * @param hotspotItemIds 热点 ID 集合
     * @param cutoffTime     活跃热点时间下限
     * @return 热点全网热度排名和统一热度分
     */
    List<HotspotHeatRankRow> listGlobalHeatRanks(
            @Param("hotspotItemIds") Collection<Long> hotspotItemIds,
            @Param("cutoffTime") LocalDateTime cutoffTime
    );

    /**
     * 查询归一化热点在当前平台热榜渠道中的统一热度排名。
     *
     * @param hotspotItemId 热点 ID
     * @param channelKey    当前热榜渠道 key
     * @param cutoffTime    活跃热点时间下限
     * @return 当前平台热榜排名，无有效事实时为空
     */
    Integer findChannelHeatRankNo(
            @Param("hotspotItemId") Long hotspotItemId,
            @Param("channelKey") String channelKey,
            @Param("cutoffTime") LocalDateTime cutoffTime
    );

    /**
     * 按统一热度顺序分页查询全部热榜。
     *
     * <p>查询从热点热度索引正向扫描，并对候选热点逐条校验其主来源仍属于可执行热榜，
     * 避免先展开全部渠道事实再回查热点。</p>
     *
     * @return 归一化热点列表
     */
    List<TbHotspotItem> listGlobalHotspots(
            @Param("industryKey") String industryKey,
            @Param("publishedStart") LocalDateTime publishedStart,
            @Param("publishedEnd") LocalDateTime publishedEnd,
            @Param("cutoffTime") LocalDateTime cutoffTime,
            @Param("limit") Integer limit,
            @Param("offset") Integer offset
    );

    /**
     * 统计全部热榜中仍有可执行主来源的归一化热点数量。
     *
     * @return 热点数量
     */
    Long countGlobalHotspots(
            @Param("industryKey") String industryKey,
            @Param("publishedStart") LocalDateTime publishedStart,
            @Param("publishedEnd") LocalDateTime publishedEnd,
            @Param("cutoffTime") LocalDateTime cutoffTime
    );

    /**
     * 按标题和概述相关度分页搜索归一化热点，相同相关度再按统一热度和时间排序。
     *
     * @return 归一化热点搜索结果
     */
    List<TbHotspotItem> listGlobalSearchHotspots(
            @Param("keyword") String keyword,
            @Param("industryKey") String industryKey,
            @Param("publishedStart") LocalDateTime publishedStart,
            @Param("publishedEnd") LocalDateTime publishedEnd,
            @Param("cutoffTime") LocalDateTime cutoffTime,
            @Param("limit") Integer limit,
            @Param("offset") Integer offset
    );

    /**
     * 统计符合标题和概述搜索条件的归一化热点数量。
     *
     * @return 搜索结果数量
     */
    Long countGlobalSearchHotspots(
            @Param("keyword") String keyword,
            @Param("industryKey") String industryKey,
            @Param("publishedStart") LocalDateTime publishedStart,
            @Param("publishedEnd") LocalDateTime publishedEnd,
            @Param("cutoffTime") LocalDateTime cutoffTime
    );

    /**
     * 从渠道去重事实分页查询平台、具体榜单或用户收藏范围内的热点。
     * 批次观测不参与列表筛选，只为渠道事实补充可选的归一化热点关联。
     *
     * @return 渠道去重热点
     */
    List<HotspotChannelItemRow> listChannelHotspots(
            @Param("platformId") Long platformId,
            @Param("channelId") Long channelId,
            @Param("platformKey") String platformKey,
            @Param("channelKey") String channelKey,
            @Param("keyword") String keyword,
            @Param("industryKey") String industryKey,
            @Param("publishedStart") LocalDateTime publishedStart,
            @Param("publishedEnd") LocalDateTime publishedEnd,
            @Param("cutoffTime") LocalDateTime cutoffTime,
            @Param("followed") boolean followed,
            @Param("workspaceId") Long workspaceId,
            @Param("userId") Long userId,
            @Param("limit") Integer limit,
            @Param("offset") Integer offset
    );

    /**
     * 统计渠道事实范围内去重后的热点数量。
     *
     * @return 热点数量
     */
    Long countChannelHotspots(
            @Param("platformId") Long platformId,
            @Param("channelId") Long channelId,
            @Param("platformKey") String platformKey,
            @Param("channelKey") String channelKey,
            @Param("keyword") String keyword,
            @Param("industryKey") String industryKey,
            @Param("publishedStart") LocalDateTime publishedStart,
            @Param("publishedEnd") LocalDateTime publishedEnd,
            @Param("cutoffTime") LocalDateTime cutoffTime,
            @Param("followed") boolean followed,
            @Param("workspaceId") Long workspaceId,
            @Param("userId") Long userId
    );

    /**
     * 查询平台或渠道最近权威快照的新鲜度。
     *
     * @return 快照状态
     */
    HotspotSnapshotStateRow snapshotState(
            @Param("platformId") Long platformId,
            @Param("channelId") Long channelId,
            @Param("platformKey") String platformKey,
            @Param("channelKey") String channelKey,
            @Param("cutoffTime") LocalDateTime cutoffTime
    );
}
