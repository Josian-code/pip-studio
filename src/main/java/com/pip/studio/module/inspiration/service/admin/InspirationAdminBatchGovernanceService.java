package com.pip.studio.module.inspiration.service.admin;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.execution.service.JobArtifactQueryService;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.mapper.InspirationNewsAdminMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelAdminQuery;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelGovernanceRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminBatchTarget;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminBatchPolicyDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminChangePreviewSnapshot;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminBatchImpactRow;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminBatchJobForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminBatchPreviewForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelListForm;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminBatchJobVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminBatchPreviewVO;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 灵感资讯后台批量治理用例服务。
 *
 * <p>预览阶段只读取渠道主数据并冻结服务端目标快照；执行阶段只创建一个 Command/Job，
 * 具体对象变更由队列处理器逐对象校验版本后提交。</p>
 */
@Service
@RequiredArgsConstructor
public class InspirationAdminBatchGovernanceService {

    public static final String ACTION_SET_CATALOG_VISIBLE = "set_catalog_visible";
    public static final String ACTION_SET_FOLLOWABLE = "set_followable";
    public static final String ACTION_PAUSE_COLLECT = "pause_collect";
    public static final String ACTION_RESUME_COLLECT = "resume_collect";
    public static final String ACTION_RECOVER_CHANNELS = "recover_channels";
    public static final String ACTION_CHANGE_PLATFORM = "change_platform";
    public static final String ACTION_CHANGE_CAPABILITY = "change_capability";

    private static final Set<String> ACTIONS = Set.of(
            ACTION_SET_CATALOG_VISIBLE,
            ACTION_SET_FOLLOWABLE,
            ACTION_PAUSE_COLLECT,
            ACTION_RESUME_COLLECT,
            ACTION_RECOVER_CHANNELS,
            ACTION_CHANGE_PLATFORM,
            ACTION_CHANGE_CAPABILITY
    );

    private final TbInspirationChannelMapper channelMapper;
    private final TbInspirationPlatformMapper platformMapper;
    private final InspirationNewsAdminMapper adminMapper;
    private final InspirationAdminChangePreviewCacheService previewCacheService;
    private final HotspotCacheService hotspotCacheService;
    private final CommandService commandService;
    private final JobService jobService;
    private final AuditLogService auditLogService;
    private final InspirationNewsConfigService configService;
    private final JobArtifactQueryService artifactQueryService;

    /**
     * 生成批量治理影响预览。
     */
    public InspirationAdminBatchPreviewVO preview(
            InspirationAdminBatchPreviewForm form,
            Long operatorUserId
    ) {
        requireOperator(operatorUserId);
        if (form == null) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
        String action = clean(form.getAction());
        validateActionInput(action, form);
        boolean recovery = ACTION_RECOVER_CHANNELS.equals(action);
        if (recovery) {
            // 恢复是全局入口，不沿用列表分页、平台、用途或搜索条件。
            var filter = new InspirationAdminChannelListForm();
            filter.setEntryType("executable_channel");
            filter.setStatus("active");
            filter.setIssueStatus("display_abnormal");
            form.setFilter(filter);
            form.setChannelIds(List.of());
        }
        InspirationAdminBatchPolicyDTO policy = configService.currentAdminBatchPolicy();
        int maxTargets = policy.maxTargets();
        List<HotspotChannelGovernanceRow> rows = selectRows(form.getFilter(), form.getChannelIds(), maxTargets + 1);
        if (rows.size() > maxTargets) {
            throw new BusinessException(Code.INSP_BATCH_LIMIT_EXCEEDED);
        }

        List<HotspotChannelGovernanceRow> executableRows = rows.stream()
                .filter(row -> targetBlockReason(action, form, row).isBlank())
                .toList();
        List<InspirationAdminBatchTarget> targets = executableRows.stream()
                .map(row -> new InspirationAdminBatchTarget(row.getChannelId(), row.getChannelKey(), row.getVersion(),
                        recovery ? recoveryAction(row.getRecoveryStatus(), row.getManualRequired()) : null))
                .toList();
        int blockedCount = 0;
        LinkedHashSet<String> blockingReasons = new LinkedHashSet<>();
        for (HotspotChannelGovernanceRow row : rows) {
            String reason = targetBlockReason(action, form, row);
            if (!reason.isBlank()) {
                blockedCount++;
                blockingReasons.add(reason);
            }
        }

        Map<String, Object> requestHashPayload = requestHashPayload(form, action);
        String snapshotHash = hotspotCacheService.queryHash(requestHashPayload);
        String filterJson = JsonPayloads.toJsonString(form.getFilter());
        String targetJson = JsonPayloads.toJsonString(targets);
        String mutationJson = JsonPayloads.toJsonString(requestHashPayload);
        boolean reasonRequired = reasonRequired(action);
        InspirationAdminBatchImpactRow impact = executableRows.isEmpty()
                ? null
                : adminMapper.selectBatchImpact(executableRows.stream().map(HotspotChannelGovernanceRow::getChannelId).toList());
        long affectedSubscriptionCount = impact == null || impact.getAffectedSubscriptionCount() == null
                ? 0L
                : impact.getAffectedSubscriptionCount();
        long affectedWorkspaceCount = impact == null || impact.getAffectedWorkspaceCount() == null
                ? 0L
                : impact.getAffectedWorkspaceCount();
        InspirationAdminChangePreviewSnapshot snapshot = InspirationAdminChangePreviewSnapshot.builder()
                .objectType("batch")
                .objectId(0L)
                .objectVersion(0L)
                .payloadHash("batch")
                .riskLevel(blockedCount > 0 || reasonRequired ? "high" : "normal")
                .affectedChannelCount(executableRows.size())
                .affectedSubscriptionCount(affectedSubscriptionCount)
                .affectedWorkspaceCount(affectedWorkspaceCount)
                .rebuildRequired(action.equals(ACTION_CHANGE_PLATFORM) || action.equals(ACTION_CHANGE_CAPABILITY))
                .reasonRequired(reasonRequired)
                .changesJson(mutationJson)
                .batchAction(action)
                .batchFilterJson(filterJson)
                .batchTargetJson(targetJson)
                .snapshotHash(snapshotHash)
                .matchedCount(rows.size())
                .blockedCount(blockedCount)
                .batchConfigVersion(policy.configVersion())
                .batchPolicyJson(JsonPayloads.toJsonString(policy))
                .build();
        String token = previewCacheService.save(snapshot, Duration.ofSeconds(policy.previewTtlSeconds()));
        return InspirationAdminBatchPreviewVO.builder()
                .previewToken(token)
                .action(action)
                .snapshotHash(snapshotHash)
                .matchedCount(rows.size())
                .eligibleCount(executableRows.size())
                .pendingItCount(recovery ? (int) rows.stream().filter(row -> "pending_it".equals(row.getRecoveryStatus())).count() : null)
                .blockedCount(blockedCount)
                .affectedSubscriptionCount(affectedSubscriptionCount)
                .affectedWorkspaceCount(affectedWorkspaceCount)
                .riskLevel(snapshot.getRiskLevel())
                .reasonRequired(reasonRequired)
                .blockingReasonCodes(List.copyOf(blockingReasons))
                .impactSummary("命中 " + rows.size() + " 个渠道，其中 " + blockedCount + " 个将在执行时跳过或重新校验")
                .asOfTime(snapshot.getAsOfTime())
                .expiresTime(snapshot.getExpiresTime())
                .build();
    }

    /**
     * 受理批量治理任务。
     */
    @Transactional(rollbackFor = Exception.class)
    public InspirationAdminBatchJobVO submit(
            InspirationAdminBatchJobForm form,
            Long operatorUserId
    ) {
        requireOperator(operatorUserId);
        if (form == null || clean(form.getPreviewToken()).isBlank() || clean(form.getIdempotencyKey()).isBlank()) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
        InspirationAdminChangePreviewSnapshot snapshot = previewCacheService.requireBatch(form.getPreviewToken());
        String action = clean(snapshot.getBatchAction());
        if (!ACTIONS.contains(action) || snapshot.getBatchTargetJson() == null) {
            throw new BusinessException(Code.INSP_PREVIEW_EXPIRED);
        }
        var targets = JsonPayloads.parseJson(snapshot.getBatchTargetJson());
        if (ACTION_RECOVER_CHANNELS.equals(action) && (targets == null || !targets.isArray() || targets.isEmpty())) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "当前没有可恢复的渠道");
        }
        if (Boolean.TRUE.equals(snapshot.getReasonRequired()) && clean(form.getReason()).isBlank()) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "批量治理必须填写处理原因");
        }

        if (ACTION_RECOVER_CHANNELS.equals(action)) {
            // 串行受理，直到最后一个已派发的渠道任务结束都复用原批次。
            jobService.lockJobCreation("inspiration-admin-batch", action);
            var existing = artifactQueryService.recoveryProgress(null);
            if (existing != null && Boolean.TRUE.equals(existing.getActive())) {
                return InspirationAdminBatchJobVO.builder().action(action).accepted(true).alreadyActive(true)
                        .jobId(existing.getJobId()).matchedCount(existing.getTotal()).message("正在恢复渠道").build();
            }
        }

        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(BasicConstant.SYSTEM_WORKSPACE_ID)
                .operatorUserId(operatorUserId)
                .memberRole(WorkspaceService.ROLE_OWNER)
                .requestSource("admin.inspiration.news.batch." + action)
                .traceId("admin-inspiration-batch:" + form.getIdempotencyKey())
                .build();
        String idempotencyKey = clean(form.getIdempotencyKey());
        String jobKey = "inspiration-admin-batch:" + idempotencyKey;
        boolean alreadyActive = jobService.hasActiveJob(BasicConstant.SYSTEM_WORKSPACE_ID, jobKey);

        var input = JsonPayloads.objectNode();
        input.put("action", action);
        input.put("operator_user_id", operatorUserId);
        input.put("reason", clean(form.getReason()));
        input.put("snapshot_hash", clean(snapshot.getSnapshotHash()));
        input.set("targets", targets);
        input.set("parameters", JsonPayloads.parseJson(snapshot.getChangesJson()));
        input.put("config_version", clean(snapshot.getBatchConfigVersion()));
        input.set("governance_policy", JsonPayloads.parseJson(snapshot.getBatchPolicyJson()));

        InspirationAdminBatchPolicyDTO policy = batchPolicy(snapshot);

        CommandCreateForm commandForm = new CommandCreateForm();
        commandForm.setWorkspaceId(BasicConstant.SYSTEM_WORKSPACE_ID);
        commandForm.setCommandType("inspiration.adminBatchGovernance");
        commandForm.setCommandSource("admin.inspiration.news.batch");
        commandForm.setIdempotencyKey("inspiration-admin-batch:command:" + idempotencyKey);
        commandForm.setRiskLevel(snapshot.getRiskLevel());
        commandForm.setRequiresConfirmation(false);
        commandForm.setRequestJson(input.toString());
        commandForm.setMetaJson("{}");
        CommandRefDTO command = commandService.createCommandRef(context, commandForm);

        JobCreateForm jobForm = new JobCreateForm();
        jobForm.setWorkspaceId(BasicConstant.SYSTEM_WORKSPACE_ID);
        jobForm.setCommandId(command == null ? null : command.commandId());
        jobForm.setJobKey(jobKey);
        jobForm.setJobType(HotspotJobTypeEnum.ADMIN_BATCH_GOVERNANCE.getValue());
        jobForm.setInputJson(input.toString());
        jobForm.setMessage("灵感渠道批量治理任务已提交");
        jobForm.setTimeoutSeconds(policy.jobTimeoutSeconds());
        jobForm.setMaxAttempts(policy.maxRetries());
        JobRefDTO job = jobService.createJobRef(context, jobForm);

        auditLogService.recordSystemExecutionAction(
                operatorUserId,
                "inspiration_batch",
                job == null ? null : job.jobId(),
                "inspiration.batch." + action,
                "missing",
                "accepted",
                alreadyActive ? "accepted_existing" : "accepted",
                String.valueOf(Code.SUCCESS.getCode()),
                JsonPayloads.toJsonNode(Map.of(
                        "action", action,
                        "matchedCount", snapshot.getMatchedCount() == null ? 0 : snapshot.getMatchedCount(),
                        "configVersion", policy.configVersion(),
                        "previewToken", form.getPreviewToken(),
                        "reason", clean(form.getReason())
                )),
                command == null ? null : command.commandId(),
                job == null ? null : job.jobId()
        );
        return InspirationAdminBatchJobVO.builder()
                .action(action)
                .accepted(job != null && job.jobId() != null)
                .alreadyActive(alreadyActive)
                .matchedCount(snapshot.getAffectedChannelCount())
                .blockedCount(snapshot.getBlockedCount())
                .commandId(command == null ? null : command.commandId())
                .commandStatus(command == null ? "" : command.status())
                .jobId(job == null ? null : job.jobId())
                .jobStatus(job == null ? "" : job.status())
                .traceId(job == null ? context.getTraceId() : job.traceId())
                .message(alreadyActive ? "批量治理任务已在执行中" : "批量治理任务已提交")
                .build();
    }

    public int maxTargets() {
        return configService.currentAdminBatchPolicy().maxTargets();
    }

    private InspirationAdminBatchPolicyDTO batchPolicy(InspirationAdminChangePreviewSnapshot snapshot) {
        try {
            var node = JsonPayloads.parseJson(snapshot == null ? "" : snapshot.getBatchPolicyJson());
            if (node != null && node.isObject()) {
                return new InspirationAdminBatchPolicyDTO(
                        clean(node.path("configVersion").asText(snapshot.getBatchConfigVersion())),
                        node.path("maxTargets").asInt(500),
                        node.path("previewTtlSeconds").asInt(600),
                        node.path("chunkSize").asInt(50),
                        node.path("maxConcurrency").asInt(1),
                        node.path("objectTimeoutSeconds").asInt(30),
                        node.path("jobTimeoutSeconds").asInt(3600),
                        node.path("maxRetries").asInt(2)
                );
            }
        } catch (Exception ignored) {
            // 旧预览快照没有策略字段时使用当前已发布策略，保证升级过程可继续提交。
        }
        return configService.currentAdminBatchPolicy();
    }

    public String targetBlockReason(String action, InspirationAdminBatchPreviewForm form, HotspotChannelGovernanceRow row) {
        if (row == null || row.getChannelId() == null) {
            return "channel_missing";
        }
        String entryType = clean(row.getEntryType());
        String sourceScope = clean(row.getSourceScope());
        if (ACTION_RECOVER_CHANNELS.equals(action)) {
            if (!validRecoveryScope(sourceScope, row.getWorkspaceId())) return "scope_protected";
            if (!"executable_channel".equals(entryType)) return "entry_not_executable";
            if (!"active".equals(row.getLifecycleStatus())) return "lifecycle_not_active";
            if (!"ready".equals(row.getConfigStatus())) return "config_not_ready";
            if (!"allowed".equals(row.getComplianceStatus())) return "compliance_blocked";
            String repair = recoveryAction(row.getRecoveryStatus(), row.getManualRequired());
            if (repair.isEmpty()) return "not_recoverable";
            if ("verify_recovery".equals(repair) && (form == null || !form.isVerifyIt())) return "it_record_required";
            if (missingCredential(row.getAuthMode(), row.getCredentialProfileKey())) return "credential_missing";
        }
        if (ACTION_CHANGE_PLATFORM.equals(action) && !"system".equals(sourceScope)) {
            return "scope_protected";
        }
        if (ACTION_CHANGE_CAPABILITY.equals(action) && !"system".equals(sourceScope)) {
            return "scope_protected";
        }
        if ((ACTION_CHANGE_PLATFORM.equals(action) || ACTION_CHANGE_CAPABILITY.equals(action))
                && !"executable_channel".equals(entryType)) {
            return "entry_not_executable";
        }
        if (ACTION_SET_FOLLOWABLE.equals(action)
                && (!Boolean.TRUE.equals(row.getSubscriptionEnabled()) || !"executable_channel".equals(entryType))) {
            return "entry_not_subscribable";
        }
        if (ACTION_SET_CATALOG_VISIBLE.equals(action)) {
            String catalog = normalizeCatalog(form == null ? "" : form.getCatalog());
            if (("hotlist".equals(catalog) || "both".equals(catalog))
                    && !Boolean.TRUE.equals(row.getHotlistEnabled())
                    && Boolean.TRUE.equals(form == null ? null : form.getVisible())) {
                return "hotlist_capability_disabled";
            }
            if (("subscription".equals(catalog) || "both".equals(catalog))
                    && !Boolean.TRUE.equals(row.getSubscriptionEnabled())
                    && Boolean.TRUE.equals(form == null ? null : form.getVisible())) {
                return "subscription_capability_disabled";
            }
        }
        if (ACTION_PAUSE_COLLECT.equals(action) && "disabled".equals(clean(row.getLifecycleStatus()))) {
            return "lifecycle_disabled";
        }
        if (ACTION_PAUSE_COLLECT.equals(action) && !"executable_channel".equals(entryType)) {
            return "entry_not_executable";
        }
        if (ACTION_RESUME_COLLECT.equals(action)) {
            if (!"paused".equals(clean(row.getLifecycleStatus()))) {
                return "lifecycle_not_paused";
            }
            if (!"executable_channel".equals(entryType)) {
                return "entry_not_executable";
            }
            if (!"ready".equals(clean(row.getConfigStatus()))) {
                return "config_not_ready";
            }
            if (!"allowed".equals(clean(row.getComplianceStatus()))) {
                return "compliance_blocked";
            }
            if (Boolean.TRUE.equals(row.getManualRequired())) {
                return "manual_required";
            }
        }
        return "";
    }

    static boolean validRecoveryScope(String scope, Long workspaceId) {
        return "system".equals(scope) || "workspace".equals(scope) && workspaceId != null && workspaceId > 0;
    }

    static String recoveryAction(String status, Boolean manualRequired) {
        if (Boolean.TRUE.equals(manualRequired)) {
            if ("pending_operator".equals(status)) return "recover";
            if ("pending_it".equals(status)) return "verify_recovery";
        } else if ("self_healing".equals(status)) {
            return "check";
        }
        return "";
    }

    static boolean missingCredential(String mode, String profile) {
        return mode != null && !mode.isBlank() && !"none".equalsIgnoreCase(mode.trim())
                && (profile == null || profile.isBlank() || "none".equalsIgnoreCase(profile.trim()));
    }

    private List<HotspotChannelGovernanceRow> selectRows(
            InspirationAdminChannelListForm filter,
            List<Long> channelIds,
            int limit
    ) {
        InspirationAdminChannelListForm safe = filter == null ? new InspirationAdminChannelListForm() : filter;
        return safeList(channelMapper.listGovernanceChannels(
                null,
                channelIds == null ? List.of() : channelIds,
                clean(safe.getPlatformKey()),
                clean(safe.getStatus()),
                clean(safe.getRegion()),
                clean(safe.getCollectMode()),
                clean(safe.getCapability()),
                clean(safe.getSourceScope()),
                clean(safe.getEntryType()),
                clean(safe.getInspirationType()),
                clean(safe.getCatalogVisibility()),
                clean(safe.getFollowable()),
                clean(safe.getConfigStatus()),
                clean(safe.getComplianceStatus()),
                clean(safe.getManualRequired()),
                clean(safe.getIssueStatus()),
                clean(safe.getKeyword()),
                limit,
                0
        ));
    }

    private Map<String, Object> requestHashPayload(InspirationAdminBatchPreviewForm form, String action) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("action", action);
        if (ACTION_RECOVER_CHANNELS.equals(action)) payload.put("verifyIt", form.isVerifyIt());
        payload.put("filter", form.getFilter() == null ? new InspirationAdminChannelListForm() : form.getFilter());
        payload.put("channelIds", form.getChannelIds() == null ? List.of() : form.getChannelIds());
        payload.put("catalog", normalizeCatalog(form.getCatalog()));
        payload.put("visible", form.getVisible());
        payload.put("followable", form.getFollowable());
        payload.put("platformId", form.getPlatformId());
        payload.put("hotlistEnabled", form.getHotlistEnabled());
        payload.put("subscriptionEnabled", form.getSubscriptionEnabled());
        return payload;
    }

    private void validateActionInput(String action, InspirationAdminBatchPreviewForm form) {
        if (!ACTIONS.contains(action)) {
            throw new BusinessException(Code.INSP_ACTION_NOT_SUPPORTED);
        }
        if (ACTION_SET_CATALOG_VISIBLE.equals(action)) {
            if (form.getVisible() == null || !Set.of("hotlist", "subscription", "both").contains(normalizeCatalog(form.getCatalog()))) {
                throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
            }
        }
        if (ACTION_SET_FOLLOWABLE.equals(action) && form.getFollowable() == null) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
        if (ACTION_CHANGE_PLATFORM.equals(action)) {
            if (form.getPlatformId() == null || form.getPlatformId() <= 0 || platformMapper.selectById(form.getPlatformId()) == null) {
                throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
            }
        }
        if (ACTION_CHANGE_CAPABILITY.equals(action)
                && !Boolean.TRUE.equals(form.getHotlistEnabled())
                && !Boolean.TRUE.equals(form.getSubscriptionEnabled())) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
    }

    private boolean reasonRequired(String action) {
        return !action.isBlank();
    }

    private String normalizeCatalog(String value) {
        String catalog = clean(value).toLowerCase();
        return Set.of("hotlist", "subscription", "both").contains(catalog) ? catalog : "both";
    }

    private void requireOperator(Long operatorUserId) {
        if (operatorUserId == null || operatorUserId <= 0) {
            throw new BusinessException(Code.INSP_ADMIN_FORBIDDEN);
        }
    }

    private List<HotspotChannelGovernanceRow> safeList(List<HotspotChannelGovernanceRow> rows) {
        return rows == null ? List.of() : rows;
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
