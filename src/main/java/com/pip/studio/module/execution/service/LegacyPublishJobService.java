package com.pip.studio.module.execution.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.LegacyPublishJobTypeEnum;
import com.pip.studio.common.enums.PublishCommandTypeEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.execution.model.dto.LegacyPublishJobSnapshotDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** execution Owner 盘点旧任务并停用未开始的原任务，不证明外部无效果、不重开任务。 */
@Service
@RequiredArgsConstructor
public class LegacyPublishJobService {
    /** 分页硬上限，单位条。 */
    private static final int MAX_LIMIT = 100;
    /** 旧任务停用标记字段，通用重试不能复制该任务。 */
    private static final String RETIREMENT_COMMAND = "legacyRetirementCommandId";
    private final TbJobMapper mapper;
    private final JobService jobs;
    private final CommandService commands;
    private final WorkspaceService workspaces;

    /** 物理分页读取空间内旧任务，包含软删除；只返回必要关联和执行线索。 */
    public List<LegacyPublishJobSnapshotDTO> page(WorkspaceRequestContext context, Long afterId, int limit) {
        requireRead(context);
        if (limit < 1 || limit > MAX_LIMIT || afterId != null && afterId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return mapper.listLegacyPublishJobs(context.getWorkspaceId(), afterId, limit).stream()
                .map(this::snapshot).toList();
    }

    /** 只读一条原任务；身份缺失、非法载荷与软删除仍作为核对线索，不生成新任务。 */
    public LegacyPublishJobSnapshotDTO detail(WorkspaceRequestContext context, Long jobId) {
        requireRead(context);
        if (jobId == null || jobId <= 0) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        var row = mapper.findLegacyPublishJob(context.getWorkspaceId(), jobId);
        if (row == null) throw new BusinessException(Code.TASK_NOT_FOUND);
        return snapshot(row);
    }

    /** 发布核对在同一短事务内锁原任务，禁止与 Worker 认领或任务停用交错。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public LegacyPublishJobSnapshotDTO lockForReconciliation(WorkspaceRequestContext context, Long jobId) {
        requireRead(context);
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.PUBLISH_WRITE);
        if (jobId == null || jobId <= 0) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        var row = mapper.lockExecutionJob(context.getWorkspaceId(), jobId);
        if (row == null || !LegacyPublishJobTypeEnum.contains(row.getType())) throw new BusinessException(Code.TASK_NOT_FOUND);
        return snapshot(row);
    }

    /** 为停用确认回算执行事实摘要，不包含完整原输入/输出。 */
    public String digest(LegacyPublishJobSnapshotDTO snapshot) {
        return DigestUtil.sha256Hex(JsonPayloads.toJsonString(snapshot));
    }

    /**
     * 在原任务行锁内复核确认时的摘要，停用尚未开始且没有结果线索的本人旧任务。
     * 与调用方的确认命令和审计同事务提交；不触碰旧发布包、外部回执或发送资格。
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public LegacyPublishJobSnapshotDTO retire(WorkspaceRequestContext context, Long jobId,
            String expectedDigest, Long commandId) {
        requireRead(context);
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.PUBLISH_WRITE);
        var command = commands.requireApprovedCommandRef(context.getWorkspaceId(), commandId);
        var row = mapper.lockExecutionJob(context.getWorkspaceId(), jobId);
        if (row == null || !LegacyPublishJobTypeEnum.contains(row.getType())) throw new BusinessException(Code.TASK_NOT_FOUND);
        var snapshot = snapshot(row);
        if (!PublishCommandTypeEnum.LEGACY_JOB_RETIRE.getValue().equals(command.commandType())
                || !Boolean.TRUE.equals(command.requiresConfirmation()) || command.confirmedTime() == null
                || !Objects.equals(command.operatorUserId(), context.getOperatorUserId())
                || !Objects.equals(row.getUserId(), context.getOperatorUserId())
                || !Objects.equals(command.activePlatformAccountId(), row.getAccountId())
                || !Objects.equals(expectedDigest, digest(snapshot)) || !canRetire(snapshot)) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED, "原任务已开始、已有结果或核对事实已变化");
        }
        row.setStatus("canceled");
        row.setCancelRequested(true);
        row.setCancelRequestedAt(Instant.now().toString());
        row.setFinishedAt(row.getCancelRequestedAt());
        row.setMessage("历史任务已停用，请审阅作品后使用统一发布流程");
        row.setOutputJson(JsonPayloads.objectNode().put(RETIREMENT_COMMAND, commandId.toString())
                .put("externalEffectVerified", false).toString());
        if (mapper.updateById(row) != 1) throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        jobs.appendJobEvent(row, "job.legacy.retired", "retirement", row.getMessage(),
                JsonPayloads.objectNode().put(RETIREMENT_COMMAND, commandId.toString())
                        .put("externalEffectVerified", false), "user", "canceled");
        return snapshot(row);
    }

    /** 是否可以停止这条尚未开始的任务；这不是无外部效果或分发资格释放判定。 */
    public boolean canRetire(LegacyPublishJobSnapshotDTO row) {
        return row != null && row.operatorUserId() != null && row.accountId() != null && row.accountId() > 0
                && Objects.equals(row.deleted(), 0) && Objects.equals(row.attempts(), 0)
                && "queued".equals(row.status()) && blank(row.startedAt()) && !row.leasePresent()
                && !row.resultPresent() && row.referenceValid();
    }

    private LegacyPublishJobSnapshotDTO snapshot(TbJob row) {
        var input = blank(row.getInputJson()) ? null : JsonPayloads.parseJson(row.getInputJson());
        var output = blank(row.getOutputJson()) ? null : JsonPayloads.parseJson(row.getOutputJson());
        boolean valid = input != null && input.isObject();
        Long packageId = null;
        Long contentItemId = null;
        try {
            packageId = reference(input, "publishPackageId", "publish_package_id");
            contentItemId = reference(input, "contentItemId", "content_item_id");
        } catch (BusinessException invalid) {
            valid = false;
        }
        return new LegacyPublishJobSnapshotDTO(row.getId(), row.getWorkspaceId(), row.getUserId(), row.getAccountId(),
                row.getCommandId(), row.getArticleId(), row.getType(), row.getStatus(), row.getVersion(), row.getDeleted(),
                row.getAttempts(), row.getStartedAt(), !blank(row.getWorkerId()) || !blank(row.getExecutionToken())
                    || !blank(row.getLeaseOwner()) || !blank(row.getLeaseExpireTime()) || !blank(row.getLeaseExpiresAt()),
                output == null || !output.isObject() || !output.isEmpty(), valid, packageId, contentItemId,
                output == null ? "" : output.path(RETIREMENT_COMMAND).asText(""));
    }

    private Long reference(JsonNode input, String key, String alias) {
        if (input == null) return null;
        Long first = positive(input.get(key));
        Long second = positive(input.get(alias));
        if (first != null && second != null && !first.equals(second)) throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        return first == null ? second : first;
    }

    private Long positive(JsonNode node) {
        if (node == null || node.isNull()) return null;
        String text = node.asText();
        if (!text.matches("[1-9][0-9]{0,18}")) throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        try {
            return Long.valueOf(text);
        } catch (NumberFormatException invalid) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
    }

    private void requireRead(WorkspaceRequestContext context) {
        if (context == null) throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.PUBLISH_READ);
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
