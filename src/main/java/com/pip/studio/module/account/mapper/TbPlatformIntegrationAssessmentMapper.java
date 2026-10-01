package com.pip.studio.module.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.account.entity.TbPlatformIntegrationAssessment;
import com.pip.studio.module.account.model.dto.PlatformIntegrationOpinionCountDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/** 独立联调材料核对记录的追加式持久化。 */
@Mapper
public interface TbPlatformIntegrationAssessmentMapper extends BaseMapper<TbPlatformIntegrationAssessment> {
    List<PlatformIntegrationOpinionCountDTO> countCurrentOpinions(
            @Param("workspaceId") Long workspaceId,
            @Param("sceneKey") String sceneKey,
            @Param("ruleBundleId") Long ruleBundleId,
            @Param("ruleHash") String ruleHash,
            @Param("ruleVersion") Long ruleVersion,
            @Param("sceneVersion") Long sceneVersion);
}
