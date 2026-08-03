package com.pip.studio.module.execution.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.execution.entity.TbJobArtifact;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;

/**
 * Job 产物表 Mapper。
 */
@Mapper
public interface TbJobArtifactMapper extends BaseMapper<TbJobArtifact> {

    /**
     * 批量写入 Job 对象级结果产物。
     */
    int insertBatch(@Param("artifacts") Collection<TbJobArtifact> artifacts);
}
