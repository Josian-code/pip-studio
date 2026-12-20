package com.pip.studio.module.execution.mapper;

import com.pip.studio.module.execution.model.dto.TaskFeedQueryDTO;
import com.pip.studio.module.execution.model.dto.TaskFeedRowDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/** 任务中心授权范围内的只读索引和成员偏好写锁。 */
@Mapper
public interface TaskFeedMapper {
    /** 在同一数据库快照内计算完整计数及有界任务组。 */
    List<TaskFeedRowDTO> selectFeed(@Param("q") TaskFeedQueryDTO query);

    /** 仅在写提醒偏好的短事务中使用，避免不同实例同时覆盖同一成员的选择。 */
    Integer lockPreferences(@Param("key") String key);
}
