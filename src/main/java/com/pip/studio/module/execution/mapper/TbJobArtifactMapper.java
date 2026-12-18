package com.pip.studio.module.execution.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.execution.entity.TbJobArtifact;
import com.pip.studio.module.execution.model.dto.JobBatchRecoveryProgressDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

/**
 * Job 产物表 Mapper。
 */
@Mapper
public interface TbJobArtifactMapper extends BaseMapper<TbJobArtifact> {

    JobBatchRecoveryProgressDTO selectRecoveryProgress(@Param("workspaceId") Long workspaceId,
            @Param("jobId") Long jobId, @Param("batchType") String batchType,
            @Param("childType") String childType);

    /** 有界读回原交接产物；包含逻辑删除行，不能借删除释放原身份。 */
    List<TbJobArtifact> selectHandoffArtifacts(@Param("workspaceId") Long workspaceId,
            @Param("jobId") Long jobId, @Param("artifactType") String artifactType);

    /**
     * 批量写入 Job 对象级结果产物。
     */
    int insertBatch(@Param("artifacts") Collection<TbJobArtifact> artifacts);
}
