package com.pip.studio.module.publish.mapper;

import com.pip.studio.module.publish.entity.TbPublishRecommendationFeedback;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/** 推荐反馈的有界读写；所有自定义 SQL 均在同名 XML 中。 */
@Mapper
public interface TbPublishRecommendationFeedbackMapper {
    int mark(@Param("row") TbPublishRecommendationFeedback row);

    int clear(@Param("workspaceId") Long workspaceId, @Param("operatorUserId") Long operatorUserId,
              @Param("contentBodyId") Long contentBodyId);

    int countActive(@Param("workspaceId") Long workspaceId, @Param("operatorUserId") Long operatorUserId,
                    @Param("contentBodyId") Long contentBodyId);

    List<Long> selectActiveAccountIds(@Param("workspaceId") Long workspaceId,
            @Param("operatorUserId") Long operatorUserId, @Param("contentBodyId") Long contentBodyId,
            @Param("accountIds") List<Long> accountIds);
}
