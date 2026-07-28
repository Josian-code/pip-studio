package com.pip.studio.module.execution.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * Job 任务执行事实响应。
 */
@Value
@Builder
@Schema(name = "JobTaskFactsVO", description = "Job 任务执行事实响应")
public class JobTaskFactsVO {

    @Schema(description = "Job ID")
    Long jobId;

    @Schema(description = "工作空间 ID")
    Long workspaceId;

    @Schema(description = "事件列表")
    List<JobTaskEventVO> events;

    @Schema(description = "产物列表")
    List<JobTaskArtifactVO> artifacts;

    @Schema(description = "事件数量")
    Integer eventCount;

    @Schema(description = "产物数量")
    Integer artifactCount;

    @Schema(description = "最新事件序号")
    Long lastEventSeq;

    @Schema(description = "最新事件")
    JobTaskEventVO latestEvent;

    @Schema(description = "是否有新事件")
    Boolean hasNewEvents;
}
