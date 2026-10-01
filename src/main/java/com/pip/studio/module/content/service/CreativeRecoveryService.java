package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.CreativeRecoveryDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 六类原请求的有界索引定位，不读取所有历史，不根据最新状态重建原写入。 */
@Service
@RequiredArgsConstructor
public class CreativeRecoveryService {
    /** 与创建端一致的永久请求键格式，不允许无界字符串查询。 */
    static final String REQUEST_KEY_PATTERN = "[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}";

    private final CreativeBriefService briefService;
    private final ContentRevisionService revisionService;
    private final CreativeBriefVersionService versionService;
    private final CommandService commandService;
    private final JobService jobService;
    private final WorkspaceService workspaceService;
    private final CreativeLegacySourceAdoptionService legacySources;

    /**
     * 响应丢失或刷新后只读找回原操作者已提交的定位，不创建、确认、排队或收费。
     * @param context 明确空间和当前操作者
     * @param briefRequestId 原草稿创建键，可空
     * @param itemRequestId 原作品创建键，可空
     * @param inputRequestId 原输入冻结键，可空
     * @param sourceRequestId 原来源读取键，可空
     * @param generationRequestId 原生成准备键，可空
     * @param copyRequestId 原复制键，可空
     * @return 对应已提交 ID；没有找到时由前台提示核实，不自动重试写入
     */
    public CreativeRecoveryDTO recover(WorkspaceRequestContext context, String briefRequestId, String itemRequestId,
            String inputRequestId, String sourceRequestId, String generationRequestId, String copyRequestId) {
        return recover(context, briefRequestId, itemRequestId, inputRequestId, sourceRequestId,
                generationRequestId, copyRequestId, null);
    }

    /** 用相同只读恢复入口核验专用旧来源原键，不换键或补造缺失的 Job。 */
    public CreativeRecoveryDTO recover(WorkspaceRequestContext context, String briefRequestId, String itemRequestId,
            String inputRequestId, String sourceRequestId, String generationRequestId, String copyRequestId,
            String legacySourceRequestId) {
        if (context == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_READ);
        for (String key : new String[]{briefRequestId, itemRequestId, inputRequestId, sourceRequestId,
                generationRequestId, copyRequestId, legacySourceRequestId}) {
            if (key != null && !key.matches(REQUEST_KEY_PATTERN)) {
                throw new BusinessException(Code.PARAM_VERIFY_FAILED);
            }
        }
        var job = sourceRequestId == null ? null : jobService.findSourceResolutionJobRefForRead(context, sourceRequestId);
        var command = generationRequestId == null ? null : commandService.findCreationRequest(context, generationRequestId);
        var legacy = legacySourceRequestId == null ? null : legacySources.recover(context, legacySourceRequestId);
        return new CreativeRecoveryDTO(
                briefRequestId == null ? null : briefService.findCreatedId(context, briefRequestId),
                itemRequestId == null ? null : revisionService.findCreatedId(context, itemRequestId),
                inputRequestId == null ? null : versionService.findFrozenId(context, inputRequestId),
                job == null ? null : job.jobId(), command == null ? null : command.commandId(),
                copyRequestId == null ? null : revisionService.findCreatedId(context, copyRequestId),
                legacy == null ? null : legacy.brief().briefId(),
                legacy == null ? null : legacy.sourceResolution().jobId());
    }
}
