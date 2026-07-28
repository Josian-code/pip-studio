package com.pip.studio.module.content.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.content.entity.TbArticle;
import org.apache.ibatis.annotations.Mapper;

/**
 * 文章内容表 Mapper，提供草稿和发布记录数据访问能力。
 */
@Mapper
public interface TbArticleMapper extends BaseMapper<TbArticle> {
}
