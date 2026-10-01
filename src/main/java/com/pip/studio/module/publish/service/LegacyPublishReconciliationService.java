package com.pip.studio.module.publish.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PublishCommandTypeEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.ConfirmedActionIntentDTO;
import com.pip.studio.module.execution.model.dto.LegacyPublishJobSnapshotDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.execution.service.LegacyPublishJobService;
import com.pip.studio.module.publish.mapper.TbPublishPackageMapper;
import com.pip.studio.module.publish.model.dto.LegacyPublishJobBindingDTO;
import com.pip.studio.module.publish.model.form.LegacyPublishRetirePrepareForm;
import com.pip.studio.module.publish.model.vo.LegacyPublishJobVO;
import com.pip.studio.module.publish.model.vo.LegacyPublishPageVO;
import com.pip.studio.module.publish.model.vo.LegacyPublishRecordVO;
import com.pip.studio.module.publish.model.vo.LegacyPublishRetireConfirmationVO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 历史核对入口：显式目录、关联质量和停止旧任务，不自动推定或释放平台效果。 */
@Service
@RequiredArgsConstructor
public class LegacyPublishReconciliationService {
    /** 每页最多五十条，另读一条判断是否有下一页。 */
    private static final int MAX_PAGE_SIZE = 50;
    /** 原停用意图的确认有效期，单位分钟。 */
    private static final int CONFIRMATION_MINUTES = 15;
    /** 停用审计动作，不携带原正文或隐私材料。 */
    private static final String AUDIT_ACTION = "publish.legacy.job.retire";
    private final TbPublishPackageMapper packages;
    private final LegacyPublishJobService legacyJobs;
    private final CommandService commands;
    private final JobService jobs;
    private final WorkspaceService workspaces;
    private final AuditLogService audit;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    /** 分别分页查看旧包、草稿与回执，包括软删除；旧 published 只作为原始状态显示。 */
    public LegacyPublishPageVO<LegacyPublishRecordVO> records(WorkspaceRequestContext context,
            String kind, Long afterId, int limit) {
        requirePermission(context, false);
        pageArguments(afterId, limit);
        if (kind == null || !List.of("package", "draft", "receipt").contains(kind)) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        var rows = packages.listLegacyRecords(context.getWorkspaceId(), kind, afterId, limit + 1);
        boolean more = rows.size() > limit;
        if (more) rows.removeLast();
        var items = rows.stream().map(row -> new LegacyPublishRecordVO(id(row.getId()), kind,
                id(row.getPackageId()), id(row.getContentItemId()), id(row.getAccountId()), id(row.getCommandId()),
                id(row.getJobId()), row.getPlatformKey(), row.getTitle(), row.getStatus(),
                !Objects.equals(row.getDeleted(), 0), row.getUpdatedAt(), row.getDispatchStartedAt(),
                bounded(row.getExternalRefId()), row.isAttemptPresent(), row.isDraftPresent(), row.isReceiptPresent())).toList();
        return new LegacyPublishPageVO<>(items, more, rows.isEmpty() ? null : id(rows.getLast().getId()));
    }

    /** 一页旧 Job 与真实反向包关联；缺包和冲突保留为线索，不伪造 Package/Claim。 */
    public LegacyPublishPageVO<LegacyPublishJobVO> tasks(WorkspaceRequestContext context, Long afterId, int limit) {
        requirePermission(context, false);
        pageArguments(afterId, limit);
        var rows = new java.util.ArrayList<>(legacyJobs.page(context, afterId, limit + 1));
        boolean more = rows.size() > limit;
        if (more) rows.removeLast();
        var bindings = bindings(context, rows);
        var items = rows.stream().map(row -> view(context, row, bindings.get(row.jobId()))).toList();
        return new LegacyPublishPageVO<>(items, more, rows.isEmpty() ? null : id(rows.getLast().jobId()));
    }

    /** 只读核对单条原任务和当前关联，可在确认前或网络结果不明时回查。 */
    public LegacyPublishJobVO detail(WorkspaceRequestContext context, Long jobId) {
        var row = legacyJobs.detail(context, jobId);
        return view(context, row, bindings(context, List.of(row)).get(jobId));
    }

    /** 原请求先重放；准备必须人工确认的停用意图，不取消任务、不释放历史屏障。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public LegacyPublishRetireConfirmationVO prepare(WorkspaceRequestContext context, LegacyPublishRetirePrepareForm form) {
        requirePermission(context, true);
        if (form == null || !validator.validate(form).isEmpty()
                || !Objects.equals(form.workspaceId(), context.getWorkspaceId())) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        var existing = commands.lockConfirmedActionRequest(context,
                PublishCommandTypeEnum.LEGACY_JOB_RETIRE.getValue(), form.requestId());
        if (existing != null) {
            var original = input(existing);
            if (!Objects.equals(original.jobId(), form.jobId())
                    || !Objects.equals(original.inspectionHash(), form.expectedInspectionHash())
                    || !Objects.equals(original.note(), clean(form.note()))) throw new BusinessException(Code.COMMAND_STATUS_INVALID);
            return confirmation(existing, original);
        }
        var row = legacyJobs.detail(context, form.jobId());
        if (!legacyJobs.canRetire(row) || !Objects.equals(row.operatorUserId(), context.getOperatorUserId())
                || !Objects.equals(legacyJobs.digest(row), form.expectedInspectionHash())) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED, "请重新核对原任务，已执行或结果未知的任务不能在此停用");
        }
        var original = new RetirementInput(row.jobId(), row.accountId(), form.expectedInspectionHash(), clean(form.note()));
        var command = commands.createConfirmedActionRef(context, new ConfirmedActionIntentDTO(
                PublishCommandTypeEnum.LEGACY_JOB_RETIRE.getValue(), row.accountId(), form.requestId(),
                JsonPayloads.toJsonString(original)));
        return confirmation(command, original);
    }

    /** 永久请求只读恢复；不存在不自动创建新意图或停止另一任务。 */
    public LegacyPublishRetireConfirmationVO recover(WorkspaceRequestContext context, String requestId) {
        requirePermission(context, true);
        var command = commands.findConfirmedActionRequest(context, PublishCommandTypeEnum.LEGACY_JOB_RETIRE.getValue(), requestId);
        return command == null ? null : confirmation(command, input(command));
    }

    /** 执行本人已确认的停用，与原 Job、确认命令和审计原子提交，不调用平台。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public LegacyPublishJobVO execute(WorkspaceRequestContext context, Long commandId) {
        requirePermission(context, true);
        jobs.lockJobCreation("legacy-retirement-command", context.getWorkspaceId() + ":" + commandId);
        var command = commands.requireCommandRef(context.getWorkspaceId(), commandId);
        var original = input(command);
        if (!Objects.equals(command.operatorUserId(), context.getOperatorUserId())
                || !Boolean.TRUE.equals(command.requiresConfirmation()) || command.confirmedTime() == null) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        if (CommandService.STATUS_SUCCEEDED.equals(command.status())) {
            var row = legacyJobs.detail(context, original.jobId());
            if (!Objects.equals(row.retirementCommandId(), id(commandId)) || !"canceled".equals(row.status())) {
                throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
            }
            return view(context, row, bindings(context, List.of(row)).get(row.jobId()));
        }
        if (!CommandService.STATUS_APPROVED.equals(command.status()) || command.createTime() == null
                || command.createTime().plusMinutes(CONFIRMATION_MINUTES).isBefore(LocalDateTime.now())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        var row = legacyJobs.retire(context, original.jobId(), original.inspectionHash(), commandId);
        commands.completeConfirmedAction(context, commandId, JsonPayloads.objectNode()
                .put("jobId", id(row.jobId())).put("jobStatus", row.status())
                .put("externalEffectVerified", false).put("distributionReleased", false));
        audit.recordWorkspaceExecutionAction(context, "legacyPublishJob", row.jobId(), AUDIT_ACTION,
                "queued", "canceled", JsonPayloads.objectNode().put("externalEffectVerified", false)
                        .put("distributionReleased", false), commandId, row.jobId());
        return view(context, row, bindings(context, List.of(row)).get(row.jobId()));
    }

    private Map<Long, LegacyPublishJobBindingDTO> bindings(WorkspaceRequestContext context,
            List<LegacyPublishJobSnapshotDTO> rows) {
        if (rows.isEmpty()) return Map.of();
        return packages.findLegacyByJobIds(context.getWorkspaceId(), rows.stream().map(LegacyPublishJobSnapshotDTO::jobId).toList())
                .stream().collect(Collectors.toMap(LegacyPublishJobBindingDTO::jobId, Function.identity()));
    }

    private LegacyPublishJobVO view(WorkspaceRequestContext context, LegacyPublishJobSnapshotDTO row,
            LegacyPublishJobBindingDTO binding) {
        String linkage = !row.referenceValid() ? "invalidReferences" : binding == null ? "noPackageBinding"
                : binding.bindingCount() != 1 ? "multipleBindings"
                : !Objects.equals(row.packageId(), binding.packageId()) ? "referenceMismatch"
                : !Objects.equals(row.accountId(), binding.accountId()) || !Objects.equals(row.commandId(), binding.commandId())
                    || row.contentItemId() != null && !Objects.equals(row.contentItemId(), binding.contentItemId())
                    ? "identityMismatch" : !Objects.equals(binding.deleted(), 0) ? "deletedPackageBinding" : "linked";
        return new LegacyPublishJobVO(id(row.jobId()), id(row.accountId()), id(row.operatorUserId()),
                id(row.commandId()), id(row.articleId()), id(row.contentItemId()), id(row.packageId()),
                row.jobType(), row.status(), id(row.version()), !Objects.equals(row.deleted(), 0), row.attempts(),
                row.startedAt(), row.leasePresent(), row.resultPresent(), linkage, legacyJobs.digest(row),
                legacyJobs.canRetire(row) && Objects.equals(row.operatorUserId(), context.getOperatorUserId()),
                row.retirementCommandId());
    }

    private RetirementInput input(CommandRefDTO command) {
        if (!PublishCommandTypeEnum.LEGACY_JOB_RETIRE.getValue().equals(command.commandType())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        try {
            var input = objectMapper.readValue(command.requestJson(), RetirementInput.class);
            if (input == null || input.jobId() == null || input.jobId() <= 0 || input.accountId() == null
                    || !Objects.equals(input.accountId(), command.activePlatformAccountId())
                    || input.inspectionHash() == null || !input.inspectionHash().matches("[a-f0-9]{64}")) {
                throw new BusinessException(Code.COMMAND_STATUS_INVALID);
            }
            return input;
        } catch (JsonProcessingException | IllegalArgumentException invalid) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
    }

    private LegacyPublishRetireConfirmationVO confirmation(CommandRefDTO command, RetirementInput input) {
        if (command.createTime() == null) throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        return new LegacyPublishRetireConfirmationVO(id(command.commandId()), id(input.jobId()), id(input.accountId()),
                command.status(), input.inspectionHash(), input.note(), command.createTime().plusMinutes(CONFIRMATION_MINUTES));
    }

    private void pageArguments(Long afterId, int limit) {
        if (limit < 1 || limit > MAX_PAGE_SIZE || afterId != null && afterId <= 0) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
    }

    private void requirePermission(WorkspaceRequestContext context, boolean write) {
        if (context == null) throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.PUBLISH_READ);
        if (write) workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.PUBLISH_WRITE);
    }

    private String clean(String value) { return value == null ? "" : value.strip(); }
    private String bounded(String value) { return value == null ? null : value.substring(0, Math.min(value.length(), 256)); }
    private String id(Long value) { return value == null ? null : value.toString(); }
    /** 停用确认持久化摘要；原任务载荷和平台凭据不进入此意图。 */
    private record RetirementInput(Long jobId, Long accountId, String inspectionHash, String note) { }
}
