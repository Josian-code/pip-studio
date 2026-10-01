package com.pip.studio.module.content.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pip.studio.module.content.entity.TbContentSourceSnapshot;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 来源证据只提供插入幂等写入，不提供编辑更新动作。 */
@Mapper
public interface TbContentSourceSnapshotMapper extends BaseMapper<TbContentSourceSnapshot> {
    /** 相同任务最多插入一份快照，不覆盖已经提交的证据。 */
    int insertIfAbsent(@Param("row") TbContentSourceSnapshot row);
}
