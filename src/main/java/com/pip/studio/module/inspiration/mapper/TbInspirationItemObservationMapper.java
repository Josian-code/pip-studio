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
