package com.pip.studio.module.inspiration.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.inspiration.entity.TbInspirationItemObservation;
import com.pip.studio.module.inspiration.model.dto.InspirationCollectRecordItemRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 灵感条目观测 Mapper。
 */
@Mapper
public interface TbInspirationItemObservationMapper extends BaseMapper<TbInspirationItemObservation> {

    java.math.BigDecimal historicalBoardPeak(@Param("channelId") Long channelId,
            @Param("metricType") String metricType, @Param("metricUnit") String metricUnit,
            @Param("since") LocalDateTime since, @Param("before") LocalDateTime before);

    /**
     * 批量写入一次采集的条目观测；幂等重放时更新同一业务日期、采集记录和渠道条目的观测。
     *
     * @param observations 待写入观测
     * @return 受影响行数
     */
    int upsertBatch(@Param("observations") Collection<TbInspirationItemObservation> observations);

    /**
     * 确保指定业务日期的 observation 分区存在。
     *
     * @param observationDate 观测日期
     * @return 分区名称
     */
    String ensurePartition(@Param("observationDate") LocalDate observationDate);

    /** 限制当前维护事务中分区 DDL 的等锁时间。 */
    void limitPartitionLockWait();

    /**
     * 删除截止日期之前的 observation 日分区。
     *
     * @param cutoffDate 最早保留日期
     * @return 删除的分区数量
     */
    int dropExpiredPartitions(@Param("cutoffDate") LocalDate cutoffDate);

    /**
     * 批量查询每个渠道条目的最近一次观测。
     */
    List<TbInspirationItemObservation> selectLatestByChannelItemIds(
            @Param("channelItemIds") Collection<Long> channelItemIds
    );

    /**
     * 批量查询指定渠道事实最近两条有效热榜观测。
     *
     * @param capturedBefore 不读取未来观测，并用于分区上界裁剪
     */
    List<TbInspirationItemObservation> listLatestHeatObservations(
            @Param("channelItemIds") Collection<Long> channelItemIds,
            @Param("cutoffDate") LocalDate cutoffDate,
            @Param("capturedBefore") LocalDateTime capturedBefore
    );

    /**
     * 查询最近保留窗口内尚未完成全网排名物化的已关闭采集窗口。
     *
     * @param cutoffTime 最早保留时间
     * @param closedBefore 只处理该时间之前已经关闭的窗口
     * @param windowMinutes 窗口大小，单位分钟
     * @param limit 本轮最多领取的窗口数量
     * @return 待物化窗口开始时间
     */
    List<LocalDateTime> listPendingHeatRankWindows(
            @Param("cutoffTime") LocalDateTime cutoffTime,
            @Param("closedBefore") LocalDateTime closedBefore,
            @Param("windowMinutes") Integer windowMinutes,
            @Param("limit") Integer limit
    );

    /**
     * 获取观测排名物化事务锁；锁只在当前短事务内有效。
     *
     * @return 是否获得锁
     */
    Boolean tryLockHeatRankMaterialization();

    /**
     * 为一个已关闭采集窗口批量补齐全网热度排名。
     *
     * @param windowStart 窗口开始时间
     * @param windowEnd 窗口结束时间
     * @return 更新观测数量
     */
    int materializeHeatRanks(
            @Param("windowStart") LocalDateTime windowStart,
            @Param("windowEnd") LocalDateTime windowEnd
    );

    /**
     * 批量查询每个归一化热点最近一次历史观测，用于计算统一热度变化。
     */
    List<TbInspirationItemObservation> selectLatestByHotspotItemIds(
            @Param("hotspotItemIds") Collection<Long> hotspotItemIds,
            @Param("excludedCollectRecordId") Long excludedCollectRecordId
    );

    /**
     * 查询归一化热点的趋势观测。
     */
    List<TbInspirationItemObservation> listTrendObservations(
            @Param("hotspotItemId") Long hotspotItemId,
            @Param("channelKey") String channelKey,
            @Param("sinceTime") LocalDateTime sinceTime,
            @Param("limit") Integer limit
    );

    /**
     * 查询一次采集记录真实命中的渠道条目，不返回掉榜补点。
     *
     * @param collectRecordId 采集记录 ID
     * @param workspaceId 当前 Workspace ID
     * @return 本批命中条目
     */
    List<InspirationCollectRecordItemRow> listRecordItems(
            @Param("collectRecordId") Long collectRecordId,
            @Param("workspaceId") Long workspaceId
    );
}
