package com.pip.studio.module.ai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.pip.studio.module.ai.entity.TbWorkspaceModelProfile;
import com.pip.studio.module.ai.model.dto.ModelConfigurationReadinessDTO;
import com.pip.studio.module.ai.model.dto.WorkspaceModelSelectionRefDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * Workspace 模型配置 Mapper。
 */
@Mapper
public interface TbWorkspaceModelProfileMapper extends BaseMapper<TbWorkspaceModelProfile> {
    /** 新创作必须显式指定 Profile 和空间，不读取密钥、不回退其他配置。 */
    WorkspaceModelSelectionRefDTO selectForCreation(@Param("workspaceId") Long workspaceId, @Param("profileId") Long profileId);

    /** 新创作可显式选择的空间配置，物理分页且不返回秘密；不采用激活或角色默认。 */
    IPage<WorkspaceModelSelectionRefDTO> selectCreationPage(IPage<WorkspaceModelSelectionRefDTO> page,
            @Param("workspaceId") Long workspaceId, @Param("profileType") String profileType);

    /** 按现有角色优先级读取单条配置元数据，SQL 不返回秘密列。 */
    ModelConfigurationReadinessDTO selectConfigurationReadiness(@Param("workspaceId") Long workspaceId,
            @Param("profileType") String profileType, @Param("role") String role,
            @Param("status") String status);
}
