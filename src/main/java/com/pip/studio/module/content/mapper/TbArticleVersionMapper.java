package com.pip.studio.module.content.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.content.entity.TbArticleVersion;
import org.apache.ibatis.annotations.Mapper;

/**
 * 文章版本快照表 Mapper，提供文章版本数据访问能力。
 */
@Mapper
public interface TbArticleVersionMapper extends BaseMapper<TbArticleVersion> {
}
