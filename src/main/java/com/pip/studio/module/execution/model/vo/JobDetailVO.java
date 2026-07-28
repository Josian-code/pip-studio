package com.pip.studio.module.execution.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * Job 详情响应。
 */
@Value
@Builder
@Schema(name = "JobDetailVO", description = "Job 详情响应")
public class JobDetailVO {

    @Schema(description = "Job")
    JobVO job;

    @Schema(description = "事件列表")
    List<JobEventVO> events;

    @Schema(description = "产物列表")
    List<JobArtifactVO> artifacts;
}
