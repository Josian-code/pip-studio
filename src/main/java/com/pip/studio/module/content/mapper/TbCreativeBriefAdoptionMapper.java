package com.pip.studio.module.content.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.content.entity.TbCreativeBriefAdoption;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 采用请求先占唯一键，同事务完成 Brief 与证据回执。 */
@Mapper
public interface TbCreativeBriefAdoptionMapper extends BaseMapper<TbCreativeBriefAdoption> {
    /** 唯一请求冲突返回 0；等待并发原事务后读取其永久结果。 */
    int reserve(@Param("row") TbCreativeBriefAdoption row);

    /** 只补全原占用行，不更换原请求或原操作者。 */
    int complete(@Param("row") TbCreativeBriefAdoption row);
}
