package com.pip.studio.module.content.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.content.entity.TbCreativeBriefVersion;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 不可变输入事实；不暴露更新业务接口。 */
@Mapper
public interface TbCreativeBriefVersionMapper extends BaseMapper<TbCreativeBriefVersion> {
    /** 请求键冲突不覆盖旧记录，Owner 在原事务中比较请求摘要。 */
    int insertIfAbsent(@Param("row") TbCreativeBriefVersion row);
}
