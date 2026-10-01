package com.pip.studio.module.content.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.content.entity.TbContentImageRetryClaim;
import org.apache.ibatis.annotations.Mapper;

/** 图片重试父子 Command 占用，只访问 content 自有事实。 */
@Mapper
public interface TbContentImageRetryClaimMapper extends BaseMapper<TbContentImageRetryClaim> {
}
