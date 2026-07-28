package com.pip.studio.module.execution.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import com.pip.studio.module.execution.model.vo.JobVO;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * Command 详情响应。
 */
@Value
@Builder
@Schema(name = "CommandDetailVO", description = "Command 详情响应")
public class CommandDetailVO {

    @Schema(description = "Command")
    CommandVO command;

    @Schema(description = "确认记录")
    List<CommandConfirmationVO> confirmations;

    @Schema(description = "关联 Job/Task")
    List<JobVO> jobs;
}
