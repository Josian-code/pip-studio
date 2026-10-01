package com.pip.studio.module.content.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.content.entity.TbCreativeReplicaAnalysisInput;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 不可变分析输入，只在请求键未使用时插入。 */
@Mapper
public interface TbCreativeReplicaAnalysisInputMapper extends BaseMapper<TbCreativeReplicaAnalysisInput> {
    /** 原请求键冲突不覆盖另一份冻结输入。 */
    int insertIfAbsent(@Param("row") TbCreativeReplicaAnalysisInput row);
}
