package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.incrementer.IdentifierGenerator;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ContentJobTypeEnum;
import com.pip.studio.common.enums.CreationSourceKindEnum;
import com.pip.studio.common.enums.CreativeSourceScopeEnum;
import com.pip.studio.common.enums.JobCompletionStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.content.entity.TbContentSourceSnapshot;
import com.pip.studio.module.content.mapper.TbContentSourceSnapshotMapper;
import com.pip.studio.module.content.model.dto.CreativeSourceEvidenceDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import com.pip.studio.module.content.model.dto.CreativeFactDecisionDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceFactDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceConflictDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceInputDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceResolutionDTO;
import com.pip.studio.module.content.model.dto.CreativeSourceSnapshotDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefSnapshotDTO;
import com.pip.studio.module.content.model.form.CreativeSourceAdoptForm;
import com.pip.studio.module.content.model.form.CreativeReplicaMethodAdoptForm;
import com.pip.studio.module.content.model.form.CreativeSourceResolveForm;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.dto.SourceResolutionJobIntentDTO;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** 来源业务事实 Owner：引用 Job 执行，证据与 Job 终态在同一短事务落存。 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CreativeSourceSnapshotService {
    /** 带已采用方向的来源快照格式版本。 */
    private static final int SCHEMA_VERSION = 2;
    /** 新 legacy 来源的快照格式，与原 v1/v2 身份分开。 */
    private static final int LEGACY_CONTENT_SCHEMA_VERSION = 3;
    /** 实际文本偏移的来源格式，可包含已审阅历史正文，不重写旧快照。 */
    private static final int LOCATED_SCHEMA_VERSION = 4;
    /** 带确定性事实候选和冲突的来源格式。 */
    private static final int FACT_SCHEMA_VERSION = 5;
    /** 未带采用方向字段的历史来源快照版本，读取时保持原摘要。 */
    private static final int LEGACY_SCHEMA_VERSION = 1;
    /** 单批来源/文字条数上限。 */
    private static final int MAX_SOURCES = 20;
    /** 与来源读取器一致的单条解析文本上限，单位 UTF-16 字符。 */
    private static final int MAX_SOURCE_TEXT_CHARS = 20_000;
    /** 单批成功素材证据的累计字节上限；失败读取仍受单文件与最多二十条引用限制。 */
    private static final long MAX_MATERIAL_BYTES = 40_000_000;
    /** 来源证据 JSON 序列化后硬上限，单位字符。 */
    private static final int MAX_SNAPSHOT_CHARS = 2_000_000;
    /** Job 输入只有引用，设置独立的小体量上限。 */
    private static final int MAX_JOB_INPUT_CHARS = 2048;
    /** 来源操作审计资源，不记录原文、图片 Key 或用户方向。 */
    private static final String AUDIT_RESOURCE = "content_source_snapshot";
    /** 提交来源读取的审计动作。 */
    private static final String SUBMIT_ACTION = "content.source.resolve";
    /** 不可变来源证据落存的审计动作。 */
    private static final String CAPTURE_ACTION = "content.source.capture";
    private final CreativeBriefService briefService;
    private final CreativeSourceReferenceService referenceService;
    private final CreativeSourceReaderService readerService;
    private final CreativeSourceFactService factService;
    private final CreativeAdoptedDirectionService adoptedDirectionService;
    private final TbContentSourceSnapshotMapper snapshotMapper;
    private final JobService jobService;
    private final WorkspaceService workspaceService;
    private final WorkspaceContextService contextService;
    private final AuditLogService auditService;
    private final IdentifierGenerator identifierGenerator;
    private final ObjectMapper objectMapper;
    private final Validator validator;
    private final PlatformTransactionManager transactionManager;

    /**
     * 为已保存 Brief 的精确头版本提交来源读取，来源为零时也可保存空证据。
     *
     * @param context 当前明确空间和操作者，重新校验 content.write/read
     * @param form 只含 Brief 版本和幂等键，不接受任意用户 Job 输入
     * @return 原或新 Job；请求线程不读取文件/网页、不调用 AI、不扣费
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public CreativeSourceResolutionDTO resolve(WorkspaceRequestContext context, CreativeSourceResolveForm form) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        if (form == null || !validator.validate(form).isEmpty()
                || !Objects.equals(context.getWorkspaceId(), form.workspaceId())) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
        }
        // 重放不依赖当前草稿仍是旧版本；同一个请求不能换 Brief 或原版本。
        var previous = jobService.findSourceResolutionJobRef(context, form.requestId());
        if (previous != null) {
            var intent = intent(previous);
            if (!Objects.equals(intent.briefId(), form.briefId()) || !Objects.equals(intent.briefVersion(), form.briefVersion())) {
                throw new BusinessException(Code.CREATIVE_BRIEF_REQUEST_CONFLICT);
            }
            return resolution(context, previous);
        }
        var brief = briefService.lockForSourceResolution(context, form.briefId(), form.briefVersion());
        var sources = brief.preview().input().sources();
        referenceService.validateReferences(context, sources);
        String readerVersion = readerVersion(sources);
        var job = jobService.createSourceResolutionJobRef(context, new SourceResolutionJobIntentDTO(
                brief.briefId(), brief.version(), sourceHash(sources, readerVersion), readerVersion, form.requestId()));
        auditService.recordWorkspaceAction(context, AUDIT_RESOURCE, brief.briefId(), SUBMIT_ACTION, "", job.status(),
                JsonPayloads.objectNode().put("jobId", job.jobId().toString()).put("sourceCount", sources.size()));
        return resolution(context, job);
    }

    /**
     * 读取本人 Job 的结果定位；GET 不触发抓取或重试。
     *
     * @param context 当前空间和操作者，要求 content.read
     * @param jobId 原来源任务 ID
     * @return 当前状态和快照引用，错误只返回固定代码及说明
     */
    public CreativeSourceResolutionDTO status(WorkspaceRequestContext context, Long jobId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        return resolution(context, jobService.findJobRef(jobId));
    }

    /**
     * 读取已保存来源证据，同时复查原来源当前权限；不自动刷新内容。
     *
     * @param context 当前明确空间和成员，要求 content.read 和各来源读权限
     * @param snapshotId 来源快照 ID
     * @return 原证据及摘要，不代表生成冻结完成或可以发送
     */
    public CreativeSourceSnapshotDTO detail(WorkspaceRequestContext context, Long snapshotId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        var row = snapshotId == null ? null : snapshotMapper.selectOne(Wrappers.<TbContentSourceSnapshot>lambdaQuery()
                .eq(TbContentSourceSnapshot::getWorkspaceId, context.getWorkspaceId()).eq(TbContentSourceSnapshot::getId, snapshotId));
        return snapshot(context, row);
    }

    /**
     * 把用户选中的原证据采用到原 Brief；不自动选择最新读取结果、不调用模型。
     *
     * @param context 当前明确空间和操作者，复查内容/来源权限
     * @param form 精确证据引用、已查看摘要及草稿 CAS；不接受读取成功或版权授权标记
     * @return 已更新草稿；后续来源变化会清除采用引用，外部发送仍需独立确认
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public CreativeBriefSnapshotDTO adopt(WorkspaceRequestContext context, CreativeSourceAdoptForm form) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        if (form == null || !validator.validate(form).isEmpty()
                || !Objects.equals(context.getWorkspaceId(), form.workspaceId())) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
        }
        var evidence = detail(context, form.snapshotId());
        if (!Objects.equals(evidence.briefId(), form.briefId())
                || !Objects.equals(evidence.snapshotHash(), form.snapshotHash())) {
            throw new BusinessException(Code.CREATIVE_SOURCE_ADOPTION_CONFLICT);
        }
        return briefService.adoptSourceSnapshot(context, evidence, form.expectedVersion());
    }

    /**
     * 以已采用的原来源证据提交用户方法或跳过决定；不调用模型和收费。
     * @param context 当前成员
     * @param form 用户查看的证据摘要和原 Brief CAS
     * @return 已更新的 Brief，方法事实由 content Owner 保存
     */
    public CreativeBriefSnapshotDTO adoptReplicaMethod(WorkspaceRequestContext context, CreativeReplicaMethodAdoptForm form) {
        if (form == null || !validator.validate(form).isEmpty()
                || !Objects.equals(context.getWorkspaceId(), form.workspaceId())) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        return briefService.adoptReplicaMethod(context, form, detail(context, form.sourceSnapshotId()));
    }

    /**
     * 在冻结事务中回查明确采用的来源事实，不因当前草稿相似而自动选一份历史快照。
     *
     * @param context 当前空间及操作者，要求 content.write/read 与各来源读权限
     * @param briefId 已保存草稿 ID
     * @param expectedVersion 精确头版本；本方法锁头但不写入或开始生成
     * @return 原已采用证据，复查原 Brief、当前有序来源和摘要；图片字节和使用权仍待消费者核实
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public CreativeSourceSnapshotDTO requireAdoptedSnapshot(WorkspaceRequestContext context, Long briefId, Long expectedVersion) {
        var brief = briefService.lockForSourceResolution(context, briefId, expectedVersion);
        if (brief.sourceSnapshotId() == null) {
            throw new BusinessException(Code.CREATIVE_SOURCE_ADOPTION_REQUIRED);
        }
        var evidence = detail(context, brief.sourceSnapshotId());
        if (!Objects.equals(evidence.briefId(), briefId) || evidence.briefVersion() == null
                || evidence.briefVersion() < 0 || evidence.briefVersion() > expectedVersion
                || !Objects.equals(brief.preview().input().sources(),
                    evidence.sources().stream().map(CreativeSourceEvidenceDTO::input).toList())) {
            throw new BusinessException(Code.CREATIVE_SOURCE_ADOPTION_CONFLICT);
        }
        return evidence;
    }

    /**
     * 在冻结/生成前核对资料事实冲突的明确处理。
     * 决策必须绑定当前不可变来源快照、快照摘要和当时的 Brief 头 CAS，不能只提交一个冲突键。
     */
    public void requireFactDecisions(CreativeBriefInputDTO input, CreativeSourceSnapshotDTO snapshot,
                                     Long briefVersion) {
        if (snapshot == null || snapshot.conflicts().isEmpty()) {
            if (input != null && input.factDecisions() != null && !input.factDecisions().isEmpty()) {
                throw new BusinessException(Code.CREATIVE_SOURCE_ADOPTION_CONFLICT);
            }
            return;
        }
        if (input == null || input.factDecisions() == null
                || input.factDecisions().size() != snapshot.conflicts().size()) {
            throw new BusinessException(Code.CREATIVE_FACT_CONFLICT_UNRESOLVED);
        }
        var conflicts = snapshot.conflicts().stream().collect(java.util.stream.Collectors.toMap(
                CreativeSourceConflictDTO::conflictKey, value -> value, (left, right) -> left));
        var seen = new java.util.HashSet<String>();
        for (CreativeFactDecisionDTO decision : input.factDecisions()) {
            if (decision == null || decision.conflictKey() == null || !seen.add(decision.conflictKey())
                    || !conflicts.containsKey(decision.conflictKey())
                    || !Objects.equals(decision.sourceSnapshotId(), snapshot.snapshotId())
                    || !Objects.equals(decision.sourceSnapshotHash(), snapshot.snapshotHash())
                    || !Objects.equals(decision.briefVersion(), briefVersion)
                    || (decision.selectedSourceOrdinal() == null
                        && (decision.resolutionNote() == null || decision.resolutionNote().isBlank()))
                    || (decision.selectedSourceOrdinal() != null && decision.resolutionNote() != null
                        && !decision.resolutionNote().isBlank())) {
                throw new BusinessException(Code.CREATIVE_FACT_CONFLICT_UNRESOLVED);
            }
            var conflict = conflicts.get(decision.conflictKey());
            if (decision.selectedSourceOrdinal() != null && conflict.alternatives().stream()
                    .noneMatch(item -> item.sourceOrdinal() == decision.selectedSourceOrdinal())) {
                throw new BusinessException(Code.CREATIVE_FACT_CONFLICT_UNRESOLVED);
            }
        }
        if (!seen.equals(conflicts.keySet())) {
            throw new BusinessException(Code.CREATIVE_FACT_CONFLICT_UNRESOLVED);
        }
    }

    /**
     * 在真实 Worker 租约下读取资料，过程无数据库长事务；只在最后原子写入证据。
     *
     * @param lease 数据库领取的执行身份，任务 JSON 不能覆盖空间或操作者
     */
    @Transactional(propagation = Propagation.NEVER)
    public void execute(JobExecutionLeaseDTO lease) {
        if (lease == null || !ContentJobTypeEnum.isSourceResolution(lease.jobType())
                || lease.commandId() != null || lease.accountId() != null) {
            throw new BusinessException(Code.JOB_LEASE_LOST);
        }
        var transaction = new TransactionTemplate(transactionManager);
        try {
            var context = contextService.resolveExecution(lease.workspaceId(), lease.operatorUserId(), "job",
                    lease.traceId(), WorkspacePermissionEnum.CONTENT_WRITE);
            var start = transaction.execute(status -> {
                var job = jobService.requireExecutionLease(lease, false);
                var intent = intent(job);
                var brief = briefService.lockForSourceResolution(context, intent.briefId(), intent.briefVersion());
                var sources = brief.preview().input().sources();
                if (!sourceHash(sources, intent.readerVersion()).equals(intent.sourceInputHash())
                        || !compatibleReader(sources, intent.readerVersion())) {
                    throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_CONFLICT);
                }
                referenceService.validateReferences(context, sources);
                boolean requestTranscript = Boolean.TRUE.equals(
                        brief.preview().requirements().effective().requestTranscript());
                return new ReadInput(intent, sources, requestTranscript);
            });
            if (start == null) {
                throw new BusinessException(Code.CREATIVE_SOURCE_RESOLUTION_FAILED);
            }
            var evidence = new ArrayList<CreativeSourceEvidenceDTO>();
            long materialBytes = 0;
            for (var source : start.sources()) {
                transaction.executeWithoutResult(status -> {
                    jobService.requireExecutionLease(lease, false);
                    requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
                });
                var direction = adoptedDirectionService.read(context, start.intent().briefId(), source);
                var result = readerService.read(context, source, evidence.size(), start.intent().readerVersion(),
                        start.requestTranscript())
                        .withAdoptedDirection(direction);
                if (result.material() != null) {
                    materialBytes += result.material().sizeBytes();
                    if (materialBytes > MAX_MATERIAL_BYTES) {
                        throw new BusinessException(Code.CREATIVE_SOURCE_LIMIT_EXCEEDED);
                    }
                }
                evidence.add(result);
            }
            var analysis = factService.analyze(evidence);
            var body = new SnapshotBody(FACT_SCHEMA_VERSION, start.intent().readerVersion(), List.copyOf(evidence),
                    analysis.facts(), analysis.conflicts());
            validateBody(body);
            String json = json(body);
            if (json.length() > MAX_SNAPSHOT_CHARS) {
                throw new BusinessException(Code.CREATIVE_SOURCE_LIMIT_EXCEEDED);
            }
            transaction.executeWithoutResult(status -> persist(context, lease, start, body, json));
        } catch (Exception exception) {
            Code reason = safeFailure(exception);
            log.warn("来源读取未完成，jobId={}，reason={}，exceptionType={}", lease.jobId(), reason.name(), exception.getClass().getSimpleName());
            try {
                transaction.executeWithoutResult(status -> {
                    var job = jobService.requireExecutionLease(lease, true);
                    Code failure = Boolean.TRUE.equals(job.cancelRequested()) ? Code.JOB_CANCELED : reason;
                    jobService.finishLeasedJob(lease,
                            failure == Code.JOB_CANCELED ? JobCompletionStatusEnum.CANCELED : JobCompletionStatusEnum.FAILED,
                            JsonPayloads.objectNode().put("errorCode", failure.name()).put("errorMessage", failure.getMessage()),
                            failure.getMessage());
                });
            } catch (Exception ignored) {
                log.warn("来源任务未收敛，jobId={}，等待租约恢复", lease.jobId());
            }
        }
    }

    private void persist(WorkspaceRequestContext context, JobExecutionLeaseDTO lease, ReadInput start,
                         SnapshotBody body, String json) {
        var job = jobService.requireExecutionLease(lease, false);
        var intent = start.intent();
        var brief = briefService.lockForSourceResolution(context, intent.briefId(), intent.briefVersion());
        if (!Objects.equals(start.sources(), brief.preview().input().sources())) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_CONFLICT);
        }
        referenceService.validateReferences(context, start.sources());
        var row = new TbContentSourceSnapshot();
        row.setId(identifierGenerator.nextId(row).longValue());
        row.setWorkspaceId(context.getWorkspaceId());
        row.setBriefId(intent.briefId());
        row.setBriefVersion(intent.briefVersion());
        row.setJobId(lease.jobId());
        row.setSourceInputHash(intent.sourceInputHash());
        row.setSnapshotHash(DigestUtil.sha256Hex(json));
        row.setReaderVersion(body.readerVersion());
        row.setSnapshotJson(json);
        row.setCreateUserId(context.getOperatorUserId());
        if (snapshotMapper.insertIfAbsent(row) != 1) {
            throw new BusinessException(Code.CREATIVE_SOURCE_SNAPSHOT_INVALID);
        }
        long readableCount = body.sources().stream()
                .filter(source -> source.readableScope() != CreativeSourceScopeEnum.UNAVAILABLE).count();
        var output = JsonPayloads.objectNode().put("sourceSnapshotId", row.getId().toString())
                .put("sourceSnapshotHash", row.getSnapshotHash()).put("briefId", row.getBriefId().toString())
                .put("briefVersion", row.getBriefVersion().toString()).put("sourceCount", body.sources().size())
                .put("readableSourceCount", readableCount);
        // JobArtifact 是索引；正式证据只在 content 表，不把全文放入任务事件或日志。
        jobService.addJobArtifactRef(job, "content_source_snapshot", "来源读取证据", output, output, "active");
        auditService.recordWorkspaceAction(context, AUDIT_RESOURCE, row.getId(), CAPTURE_ACTION, "", "captured", output);
        jobService.finishLeasedJob(lease, JobCompletionStatusEnum.COMPLETED, output, "资料读取已完成，请查看可读范围");
    }

    private CreativeSourceResolutionDTO resolution(WorkspaceRequestContext context, JobRefDTO job) {
        if (job == null || !Objects.equals(job.workspaceId(), context.getWorkspaceId())
                || !Objects.equals(job.userId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.TASK_NOT_FOUND);
        }
        var intent = intent(job);
        var row = snapshotMapper.selectOne(Wrappers.<TbContentSourceSnapshot>lambdaQuery()
                .eq(TbContentSourceSnapshot::getWorkspaceId, context.getWorkspaceId()).eq(TbContentSourceSnapshot::getJobId, job.jobId()));
        String errorCode = "";
        if (JobCompletionStatusEnum.FAILED.getValue().equals(job.status())
                || JobCompletionStatusEnum.CANCELED.getValue().equals(job.status())) {
            var output = JsonPayloads.parseJson(job.outputJson());
            errorCode = output == null ? "" : output.path("errorCode").asText("");
        }
        return new CreativeSourceResolutionDTO(job.jobId(), job.status(), intent.briefId(), intent.briefVersion(),
                row == null ? null : row.getId(), row == null ? null : row.getSnapshotHash(), errorCode, job.message());
    }

    private CreativeSourceSnapshotDTO snapshot(WorkspaceRequestContext context, TbContentSourceSnapshot row) {
        if (row == null || row.getSnapshotJson() == null || row.getSnapshotJson().length() > MAX_SNAPSHOT_CHARS) {
            throw new BusinessException(Code.CREATIVE_SOURCE_SNAPSHOT_INVALID);
        }
        var body = read(row.getSnapshotJson(), SnapshotBody.class);
        validateBody(body);
        if (!Objects.equals(row.getReaderVersion(), body.readerVersion())
                || !Objects.equals(row.getSnapshotHash(), DigestUtil.sha256Hex(json(body)))
                || !Objects.equals(row.getSourceInputHash(), sourceHash(
                        body.sources().stream().map(CreativeSourceEvidenceDTO::input).toList(), body.readerVersion()))) {
            throw new BusinessException(Code.CREATIVE_SOURCE_SNAPSHOT_INVALID);
        }
        referenceService.validateReferences(context, body.sources().stream().map(CreativeSourceEvidenceDTO::input).toList());
        var analysis = factService.analyze(body.sources());
        return new CreativeSourceSnapshotDTO(row.getId(), row.getWorkspaceId(), row.getBriefId(), row.getBriefVersion(), row.getJobId(),
                row.getSourceInputHash(), row.getSnapshotHash(), row.getReaderVersion(), body.sources(),
                body.facts().isEmpty() && body.conflicts().isEmpty() ? analysis.facts() : body.facts(),
                body.facts().isEmpty() && body.conflicts().isEmpty() ? analysis.conflicts() : body.conflicts());
    }

    private SourceResolutionJobIntentDTO intent(JobRefDTO job) {
        if (job == null || !ContentJobTypeEnum.isSourceResolution(job.type())
                || job.commandId() != null || job.accountId() != null || job.inputJson() == null
                || job.inputJson().length() > MAX_JOB_INPUT_CHARS) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
        }
        var intent = read(job.inputJson(), SourceResolutionJobIntentDTO.class);
        if (intent == null || intent.briefId() == null || intent.briefId() <= 0
                || intent.briefVersion() == null || intent.briefVersion() < 0
                || intent.sourceInputHash() == null || !intent.sourceInputHash().matches("[a-f0-9]{64}")
                || !validReaderVersion(intent.readerVersion())
                || intent.requestId() == null || !intent.requestId().matches("[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}")) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
        }
        return intent;
    }

    private void validateBody(SnapshotBody body) {
        if (body == null || !(CreativeSourceReaderService.READER_VERSION.equals(body.readerVersion())
                    && (body.schemaVersion() == SCHEMA_VERSION || body.schemaVersion() == LEGACY_SCHEMA_VERSION
                        || body.schemaVersion() == FACT_SCHEMA_VERSION)
                || CreativeSourceReaderService.LEGACY_READER_VERSION.equals(body.readerVersion())
                    && (body.schemaVersion() == LEGACY_CONTENT_SCHEMA_VERSION || body.schemaVersion() == FACT_SCHEMA_VERSION)
                || CreativeSourceReaderService.LOCATED_READER_VERSION.equals(body.readerVersion())
                    && (body.schemaVersion() == LOCATED_SCHEMA_VERSION || body.schemaVersion() == FACT_SCHEMA_VERSION)
                || CreativeSourceReaderService.FETCHING_READER_VERSION.equals(body.readerVersion()) && body.schemaVersion() == FACT_SCHEMA_VERSION)
                || !validator.validate(body).isEmpty()) {
            throw new BusinessException(Code.CREATIVE_SOURCE_SNAPSHOT_INVALID);
        }
        for (int index = 0; index < body.sources().size(); index++) {
            var source = body.sources().get(index);
            if (source.ordinal() != index || !Objects.equals(source.input(), referenceService.normalize(List.of(source.input())).getFirst())
                    || !validFragments(source, CreativeSourceReaderService.hasLocatedFragments(body.readerVersion()))
                    || source.input().adoptionRequestId() == null && source.adoptedDirection() != null
                    || source.input().kind() == CreationSourceKindEnum.LEGACY_CONTENT
                        && !CreativeSourceReaderService.LEGACY_READER_VERSION.equals(body.readerVersion())
                        && !CreativeSourceReaderService.hasLocatedFragments(body.readerVersion())
                    || source.input().adoptionRequestId() != null && (body.schemaVersion() == LEGACY_SCHEMA_VERSION
                        || source.adoptedDirection() == null
                        || !source.input().adoptionRequestId().equals(source.adoptedDirection().requestId()))) {
                throw new BusinessException(Code.CREATIVE_SOURCE_SNAPSHOT_INVALID);
            }
        }
    }

    private String sourceHash(List<CreativeSourceInputDTO> sources, String readerVersion) {
        return DigestUtil.sha256Hex(json(new SourceHashInput(readerVersion, sources)));
    }

    private String readerVersion(List<CreativeSourceInputDTO> sources) {
        return CreativeSourceReaderService.FETCHING_READER_VERSION;
    }

    private boolean compatibleReader(List<CreativeSourceInputDTO> sources, String version) {
        return validReaderVersion(version) && (!CreativeSourceReaderService.READER_VERSION.equals(version)
                || sources.stream().noneMatch(source -> source.kind() == CreationSourceKindEnum.LEGACY_CONTENT));
    }

    private boolean validFragments(CreativeSourceEvidenceDTO source, boolean located) {
        if (!located && source.fragments().size() > 1) return false;
        int previousEnd = 0;
        int total = 0;
        for (var fragment : source.fragments()) {
            if (fragment.start() < previousEnd || fragment.end() - fragment.start() != fragment.text().length()
                    || fragment.end() > MAX_SOURCE_TEXT_CHARS || !located && fragment.start() != 0) return false;
            previousEnd = fragment.end();
            total += fragment.text().length();
        }
        return total <= MAX_SOURCE_TEXT_CHARS;
    }

    private boolean validReaderVersion(String readerVersion) {
        return CreativeSourceReaderService.READER_VERSION.equals(readerVersion)
                || CreativeSourceReaderService.LEGACY_READER_VERSION.equals(readerVersion)
                || CreativeSourceReaderService.hasLocatedFragments(readerVersion);
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.CREATIVE_SOURCE_SNAPSHOT_INVALID);
        }
    }

    private <T> T read(String value, Class<T> type) {
        try {
            return objectMapper.readerFor(type).with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                    .with(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                    .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                    .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION).readValue(value);
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.CREATIVE_SOURCE_SNAPSHOT_INVALID);
        }
    }

    private Code safeFailure(Exception exception) {
        if (exception instanceof BusinessException business) {
            for (var code : List.of(Code.JOB_CANCELED, Code.CREATIVE_BRIEF_VERSION_CONFLICT, Code.CREATIVE_BRIEF_NOT_FOUND,
                    Code.CREATIVE_SOURCE_INVALID, Code.CREATIVE_SOURCE_LIMIT_EXCEEDED,
                    Code.CREATIVE_SOURCE_ADOPTION_CONFLICT,
                    Code.WORKSPACE_FORBIDDEN, Code.ACCESS_DENIED)) {
                if (business.getCodeInt() == code.getCode()) {
                    return code;
                }
            }
        }
        return Code.CREATIVE_SOURCE_RESOLUTION_FAILED;
    }

    private void requirePermission(WorkspaceRequestContext context, WorkspacePermissionEnum permission) {
        if (context == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), permission);
    }

    private record ReadInput(SourceResolutionJobIntentDTO intent, List<CreativeSourceInputDTO> sources,
            boolean requestTranscript) {
    }

    private record SourceHashInput(String readerVersion, List<CreativeSourceInputDTO> sources) {
    }

    private record SnapshotBody(int schemaVersion, String readerVersion,
            @NotNull @Size(max = MAX_SOURCES) List<@NotNull @Valid CreativeSourceEvidenceDTO> sources,
            @JsonInclude(JsonInclude.Include.NON_EMPTY)
            @Size(max = 200) List<@NotNull @Valid CreativeSourceFactDTO> facts,
            @JsonInclude(JsonInclude.Include.NON_EMPTY)
            @Size(max = 50) List<@NotNull @Valid CreativeSourceConflictDTO> conflicts) {
        private SnapshotBody {
            sources = sources == null ? List.of() : List.copyOf(sources);
            facts = facts == null ? List.of() : List.copyOf(facts);
            conflicts = conflicts == null ? List.of() : List.copyOf(conflicts);
        }
    }
}
