package com.pip.studio.module.inspiration.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformSummaryRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 灵感平台 Mapper。
 */
@Mapper
public interface TbInspirationPlatformMapper extends BaseMapper<TbInspirationPlatform> {

    /**
     * 物理分页查询资讯选题后台平台聚合数据。
     *
     * @return 平台聚合查询行
     */
    List<InspirationNewsPlatformSummaryRow> listAdminPlatformSummaries(
            @Param("platformKey") String platformKey,
            @Param("accessRegion") String accessRegion,
            @Param("nsfw") Boolean nsfw,
            @Param("platformType") String platformType,
            @Param("catalogVisibility") String catalogVisibility,
            @Param("healthStatus") String healthStatus,
            @Param("keyword") String keyword,
            @Param("now") LocalDateTime now,
            @Param("runSince") LocalDateTime runSince,
            @Param("itemSince") LocalDateTime itemSince,
            @Param("followSince") LocalDateTime followSince,
            @Param("limit") Integer limit,
            @Param("offset") Integer offset
    );

    /**
     * 统计资讯选题后台平台聚合查询结果。
     *
     * @return 平台数量
     */
    Long countAdminPlatformSummaries(
            @Param("platformKey") String platformKey,
            @Param("accessRegion") String accessRegion,
            @Param("nsfw") Boolean nsfw,
            @Param("platformType") String platformType,
            @Param("catalogVisibility") String catalogVisibility,
            @Param("healthStatus") String healthStatus,
            @Param("keyword") String keyword,
            @Param("now") LocalDateTime now,
            @Param("runSince") LocalDateTime runSince,
            @Param("itemSince") LocalDateTime itemSince,
            @Param("followSince") LocalDateTime followSince
    );
}
