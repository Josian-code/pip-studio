package com.pip.studio.module.inspiration.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.inspiration.entity.TbInspirationCollectRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 灵感渠道采集记录 Mapper。
 */
@Mapper
public interface TbInspirationCollectRecordMapper extends BaseMapper<TbInspirationCollectRecord> {

    /**
     * 锁定并验证当前运行中的 Job 执行令牌。
     */
    Long lockJobExecution(
            @Param("jobId") Long jobId,
            @Param("executionToken") String executionToken
    );

    /**
     * 同时锁定 Job 和采集记录，验证终态与 checkpoint 提交仍属于当前执行。
     */
    Long lockCollectExecution(
            @Param("recordId") Long recordId,
            @Param("jobId") Long jobId,
            @Param("executionToken") String executionToken
    );

    /**
     * 物理删除过期采集记录，同时保留渠道当前尝试和当前快照指针引用的记录。
     *
     * @param cutoff 截止时间
     * @return 删除记录数
     */
    int physicalDeleteExpired(@Param("cutoff") LocalDateTime cutoff);

    /**
     * 查询已到期的失败证据对象 Key，供保留任务删除对象存储内容。
     *
     * @param cutoff 到期截止时间
     * @param limit  单次最大返回数量
     * @return 失败证据对象 Key
     */
    List<String> selectExpiredFailureEvidenceStorageKeys(
            @Param("cutoff") LocalDateTime cutoff,
            @Param("limit") int limit
    );
}
