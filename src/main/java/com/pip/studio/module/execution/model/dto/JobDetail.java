package com.pip.studio.module.execution.model.dto;

import com.pip.studio.module.execution.model.vo.JobArtifactVO;
import com.pip.studio.module.execution.model.vo.JobEventVO;
import com.pip.studio.module.execution.model.vo.JobVO;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * Job 详情内部对象。
 */
@Value
@Builder
public class JobDetail {

    JobVO job;

    List<JobEventVO> events;

    List<JobArtifactVO> artifacts;
}
