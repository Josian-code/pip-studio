package com.pip.studio.module.inspiration.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.inspiration.entity.TbInspirationIndustryRelation;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;

/**
 * 灵感分类关系 Mapper。
 */
@Mapper
public interface TbInspirationIndustryRelationMapper extends BaseMapper<TbInspirationIndustryRelation> {

    /** 仅回收已物理删除来源的自动关系，人工分类及其历史记录不在清理范围。 */
    int physicalDeleteAutomaticForTargets(
            @Param("targetType") String targetType,
            @Param("targetIds") Collection<Long> targetIds
    );

    /**
     * 批量写入自动或人工行业关系；相同目标和行业已存在时更新分类证据。
     *
     * @param relations 待写入行业关系
     * @return 受影响行数
     */
    int upsertBatch(@Param("relations") Collection<TbInspirationIndustryRelation> relations);

    /**
     * 批量取消指定目标的自动主行业，人工主行业保持不变。
     */
    int clearAutomaticPrimaryIndustries(
            @Param("targetType") String targetType,
            @Param("targetIds") Collection<Long> targetIds
    );
}
