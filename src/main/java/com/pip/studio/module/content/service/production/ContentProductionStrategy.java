package com.pip.studio.module.content.service.production;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.*;
import com.pip.studio.module.billing.model.dto.QuotaImageStepRecordDTO;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

/** 类型专有生产边界；公共权限、确认、预算终结和候选事务不进入策略。 */
public interface ContentProductionStrategy {
    ContentProductionDescriptorDTO descriptor();
    Set<String> supportedJobTypes();
    void validateInput(CreativeBriefInputDTO input, CreativeRequirementsDTO requirements);
    ContentProductionStepsDTO prepareSteps(ContentProductionInputContextDTO input);
    void validateFrozen(CreativeFrozenInputDTO input);
    void verifyFrozenControls(WorkspaceRequestContext context, CreativeFrozenInputDTO input);
    ContentProductionJobSpecDTO jobSpec(CreativeFrozenInputDTO input, CreativeGenerationRequestDTO request);
    ContentProductionResultDTO execute(ContentProductionExecutionContextDTO execution);

    /** 历史生产版本可仅供精确回放；不能按注册顺序或最大版本自动成为新输入默认。 */
    default boolean canPrepareNewInputs() { return true; }

    /** 实际来源理解能力，不以灵感来源类型限制长期产物形式。 */
    default boolean supportsMediaReference() { return false; }

    /** 只读取和核对类型专有执行基线；不得产生收费调用或修改作品。 */
    default void verifyExecutionBase(WorkspaceRequestContext context, CreativeBriefVersionDTO version,
            CreativeGenerationRequestDTO request, Long commandId) {
        if (request.retryOfCommandId() != null) throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
    }

    /** 原请求的费用上限，类型专有补生成必须使用新独立预算。 */
    default BigDecimal maximumUnits(CreativeFrozenInputDTO input, CreativeGenerationRequestDTO request) {
        if (request.retryOfCommandId() != null) throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        return input.maximumQuotaUnits();
    }

    /** 有权查询原步骤账本；无该类步骤时明确为空，不触发模型。 */
    default List<QuotaImageStepRecordDTO> imageSteps(WorkspaceRequestContext context, CommandRefDTO command,
            CreativeBriefVersionDTO version, CreativeGenerationRequestDTO request, JobRefDTO job) { return List.of(); }
}
