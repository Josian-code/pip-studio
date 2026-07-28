package com.pip.studio.module.workspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.workspace.entity.TbWorkspaceMember;
import org.apache.ibatis.annotations.Mapper;

/**
 * 工作空间成员表 Mapper。
 */
@Mapper
public interface TbWorkspaceMemberMapper extends BaseMapper<TbWorkspaceMember> {
}
