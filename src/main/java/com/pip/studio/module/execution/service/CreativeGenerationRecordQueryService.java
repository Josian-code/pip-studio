package com.pip.studio.module.execution.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ContentJobTypeEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.execution.model.dto.CreativeGenerationRecordRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 生成历史只依赖执行数据和空间权限，避免读取内容目录时引入任务编排依赖。 */
@Service
@RequiredArgsConstructor
public class CreativeGenerationRecordQueryService {
    private final TbJobMapper jobMapper;
    private final WorkspaceService workspaceApplicationService;

    /** 按生成任务事实返回同空间的有界作品引用；只读，不恢复或启动任务。 */
    public List<CreativeGenerationRecordRefDTO> listCreativeGenerationRecords(
            WorkspaceRequestContext context, LocalDateTime beforeCreatedAt, Long beforeRecordId, int limit) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null)
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        if (!workspaceApplicationService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())
                && !workspaceApplicationService.isSystemWorkspaceOperator(context.getWorkspaceId(), context.getOperatorUserId()))
            throw new BusinessException(Code.ACCESS_DENIED);
        workspaceApplicationService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_READ);
        if (limit < 1 || limit > 51 || (beforeCreatedAt == null) != (beforeRecordId == null)
                || beforeRecordId != null && beforeRecordId <= 0) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        return jobMapper.listCreativeGenerationRecords(context.getWorkspaceId(), context.getOperatorUserId(),
                List.of(ContentJobTypeEnum.ARTICLE_GENERATE.getValue(), ContentJobTypeEnum.IMAGE_GENERATE.getValue()),
                beforeCreatedAt, beforeRecordId, limit);
    }

}
