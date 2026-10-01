package com.pip.studio.module.ai.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.mapper.TbWorkspaceModelProfileMapper;
import com.pip.studio.module.ai.model.dto.ModelGenerationReadinessDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** AI Owner 的只读能力投影，不通过含秘密的设置 payload 判断可用性。 */
@Service
@RequiredArgsConstructor
public class ModelCapabilityService {
    /** 与现有模型配置表一致的文本配置类型。 */
    private static final String PROFILE_TYPE_LLM = "llm";
    /** 与现有模型配置表一致的图片配置类型。 */
    private static final String PROFILE_TYPE_IMAGE = "image";
    /** 只参与现有模型运行时选择的有效配置状态。 */
    private static final String STATUS_ACTIVE = "active";
    private final TbWorkspaceModelProfileMapper modelProfileMapper;
    private final WorkspaceService workspaceService;

    /**
     * 查询明确空间的本地生成配置条件，不读取秘密、不请求模型或自动创建默认空间。
     *
     * @param context 明确空间和当前成员；至少有作品读取权限
     * @return 现有策略、执笔和图片配置元数据，不代表预算或在线可调用保证
     */
    public ModelGenerationReadinessDTO generationReadiness(WorkspaceRequestContext context) {
        if (context == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.CONTENT_READ);
        return new ModelGenerationReadinessDTO(
                modelProfileMapper.selectConfigurationReadiness(context.getWorkspaceId(), PROFILE_TYPE_LLM,
                        TextModelRuntimeService.ROLE_EXECUTOR, STATUS_ACTIVE),
                modelProfileMapper.selectConfigurationReadiness(context.getWorkspaceId(), PROFILE_TYPE_LLM,
                        TextModelRuntimeService.ROLE_STRATEGY, STATUS_ACTIVE),
                modelProfileMapper.selectConfigurationReadiness(context.getWorkspaceId(), PROFILE_TYPE_IMAGE,
                        TextModelRuntimeService.ROLE_ACTIVE, STATUS_ACTIVE));
    }
}
