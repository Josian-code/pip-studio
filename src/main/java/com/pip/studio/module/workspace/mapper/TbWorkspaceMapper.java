package com.pip.studio.module.workspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.workspace.entity.TbWorkspace;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 工作空间表 Mapper。
 */
@Mapper
public interface TbWorkspaceMapper extends BaseMapper<TbWorkspace> {

    /**
     * 只读查找当前有效成员可访问的第一个可用空间，由数据库限制一条。
     *
     * @param userId 用户 ID
     * @return 空间实体，不存在时为 null
     */
    TbWorkspace findFirstActiveForMember(@Param("userId") Long userId);
}
