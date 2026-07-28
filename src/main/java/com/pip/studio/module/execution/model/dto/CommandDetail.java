package com.pip.studio.module.execution.model.dto;

import com.pip.studio.module.execution.model.vo.CommandConfirmationVO;
import com.pip.studio.module.execution.model.vo.CommandVO;
import com.pip.studio.module.execution.model.vo.JobVO;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * Command 详情内部对象。
 */
@Value
@Builder
public class CommandDetail {

    CommandVO command;

    List<CommandConfirmationVO> confirmations;

    List<JobVO> jobs;
}
