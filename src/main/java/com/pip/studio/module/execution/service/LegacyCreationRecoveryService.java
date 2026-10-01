package com.pip.studio.module.execution.service;

import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.entity.TbCommandRequest;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.mapper.TbCommandRequestMapper;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.execution.model.vo.LegacyCreationRecoveryVO;
import com.pip.studio.module.content.service.LegacyContentMigrationService;
import com.pip.studio.module.billing.service.BillingService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/** 旧创作原键只读核对，不恢复执行、不查询模型或发布原始载荷。 */
@Service
@RequiredArgsConstructor
public class LegacyCreationRecoveryService {

    /** 单次最多展示的关联 Job 数量，超出后只提示人工核对。 */
    private static final int MAX_JOBS = 20;
    /** 旧异步图文 Job 只属于文章创作 Command。 */
    private static final String ARTICLE_COMMAND_TYPE = "content.generate_article";
    /** 旧贴图同步规划 Command；没有关联异步 Job 不等于没有模型和作品。 */
    private static final String STICKER_COMMAND_TYPE = "content.generate_sticker_post";
    /** 旧贴图单张生图复用媒体 Command，须再核对请求类型才能归类。 */
    private static final String STICKER_IMAGE_COMMAND_TYPE = "content.generate_media";

    private final TbCommandRequestMapper commandMapper;
    private final TbJobMapper jobMapper;
    private final WorkspaceService workspaceService;
    private final LegacyContentMigrationService legacyContentMigrationService;
    private final BillingService billingService;

    /**
     * 按原操作者核对旧创作 Command/Job；无 Job 不能解释为尚未产生外部效果。
     *
     * @param context 当前操作者及明确的工作空间
     * @param commandId 旧 Command ID，可空
     * @param jobId 旧 Job ID，可空
     * @return 脱敏状态与关联 ID，不改变任何业务事实
     */
    public LegacyCreationRecoveryVO recover(WorkspaceRequestContext context, Long commandId, Long jobId) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null
                || (commandId == null && jobId == null)
                || commandId != null && commandId <= 0 || jobId != null && jobId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        Long workspaceId = context.getWorkspaceId();
        Long operatorId = context.getOperatorUserId();
        workspaceService.requirePermission(workspaceId, operatorId, WorkspacePermissionEnum.CONTENT_READ);

        TbJob exactJob = jobId == null ? null : jobMapper.findLegacyCreationJob(workspaceId, operatorId, jobId);
        if (jobId != null && exactJob == null) {
            throw new BusinessException(Code.JOB_NOT_FOUND);
        }
        Long resolvedCommandId = commandId != null ? commandId : exactJob == null ? null : exactJob.getCommandId();
        if (commandId != null && exactJob != null && !Objects.equals(commandId, exactJob.getCommandId())) {
            throw new BusinessException(Code.JOB_NOT_FOUND);
        }
        TbCommandRequest command = resolvedCommandId == null ? null
                : commandMapper.findLegacyCreationCommand(workspaceId, operatorId, resolvedCommandId);
        if (resolvedCommandId != null && command == null) {
            throw new BusinessException(Code.COMMAND_NOT_FOUND);
        }
        if (exactJob != null && command != null && !ARTICLE_COMMAND_TYPE.equals(command.getCommandType())) {
            throw new BusinessException(Code.JOB_NOT_FOUND);
        }
        List<TbJob> rows = exactJob != null ? List.of(exactJob)
                : ARTICLE_COMMAND_TYPE.equals(command.getCommandType())
                    ? jobMapper.listLegacyCreationJobs(workspaceId, operatorId, commandId, MAX_JOBS + 1)
                    : List.of();
        boolean hasMore = rows.size() > MAX_JOBS;
        List<LegacyCreationRecoveryVO.JobSummary> jobs = rows.stream().limit(MAX_JOBS)
                .map(job -> new LegacyCreationRecoveryVO.JobSummary(
                        id(job.getId()), job.getStatus(), id(job.getArticleId())))
                .toList();
        LegacyCreationRecoveryVO.StickerPlanSummary stickerPlan = null;
        if (command != null && STICKER_COMMAND_TYPE.equals(command.getCommandType())) {
            var stored = JsonPayloads.parseJson(command.getResultJson());
            String phase = stored == null ? "" : stored.path("legacyStickerPlanPhase").asText("");
            if (!"executing".equals(phase) && !"completed".equals(phase)) phase = "untracked";
            Long completedItemId = null;
            if ("completed".equals(phase) && "succeeded".equals(command.getStatus())) {
                var ref = stored.path("response").path("contentItemId");
                if (ref.canConvertToLong() && ref.asLong() > 0) completedItemId = ref.asLong();
            }
            var content = legacyContentMigrationService.findStickerPlanEvidence(
                    context, resolvedCommandId, command.getActivePlatformAccountId(), completedItemId);
            int usageCount = billingService.legacyStickerPlanUsageCountAtLeast(context, resolvedCommandId);
            stickerPlan = new LegacyCreationRecoveryVO.StickerPlanSummary(
                    id(content.contentItemId()), content.candidateCountAtLeast(), usageCount, phase);
        }
        LegacyCreationRecoveryVO.StickerImageSummary stickerImage = null;
        if (command != null && STICKER_IMAGE_COMMAND_TYPE.equals(command.getCommandType())) {
            var request = JsonPayloads.parseJson(command.getRequestJson());
            if (request != null && ("stickerImage".equals(request.path("mediaType").asText())
                    || "stickerPost".equals(request.path("contentType").asText()))) {
                var stored = JsonPayloads.parseJson(command.getResultJson());
                String phase = stored == null ? "" : stored.path("legacyStickerImagePhase").asText("");
                if (!"executing".equals(phase) && !"completed".equals(phase)) phase = "untracked";
                stickerImage = new LegacyCreationRecoveryVO.StickerImageSummary(
                        billingService.legacyStickerImageUsageCountAtLeast(context, resolvedCommandId), phase);
            }
        }
        return new LegacyCreationRecoveryVO(
                command == null ? null : id(command.getId()),
                command == null ? null : command.getCommandType(),
                command == null ? null : command.getStatus(),
                jobs, hasMore, stickerPlan, stickerImage);
    }

    private String id(Long value) {
        return value == null ? null : value.toString();
    }
}
