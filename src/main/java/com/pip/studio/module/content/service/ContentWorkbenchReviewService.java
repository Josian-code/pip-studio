package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.*;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.model.dto.ModelSelectionPreviewDTO;
import com.pip.studio.module.ai.model.dto.TextModelInvocationDTO;
import com.pip.studio.module.ai.model.dto.WorkspaceTextStepInputDTO;
import com.pip.studio.module.ai.service.WorkspaceTextModelInvocationService;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.model.form.ContentWorkbenchReviewForm;
import com.pip.studio.module.content.model.vo.ContentWorkbenchReviewVO;
import com.pip.studio.module.content.model.vo.ContentDocumentVO;
import com.pip.studio.module.execution.model.dto.*;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Objects;

/** 原工作台 AI 检测/整稿修订适配：冻结当前稿，真实调用，保存独立候选。 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ContentWorkbenchReviewService {
    public static final int JOB_TIMEOUT_SECONDS = 7200;
    private static final String INPUT_ARTIFACT = "content.workbench.review.input";
    private final ContentRevisionService revisions;
    private final ContentDocumentService documents;
    private final ContentWholeRewriteService rewrite;
    private final ContentQualityService quality;
    private final WorkspaceTextModelInvocationService models;
    private final CommandService commands;
    private final JobService jobs;
    private final WorkspaceContextService contexts;
    private final WorkspaceService workspaces;
    private final PlatformTransactionManager transactions;
    private final ObjectMapper mapper;
    private final Validator validator;
    private final com.pip.studio.module.external.ai.client.ZhuqueTextDetector detector;
    private final com.pip.studio.module.ai.service.CreationSystemSettings systemSettings;

    /** 点击原动作即确认本次已保存原稿；同一请求键只返回原任务。 */
    @Transactional(rollbackFor = Exception.class)
    public ContentWorkbenchReviewVO start(WorkspaceRequestContext context, ContentWorkbenchReviewForm form) {
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_WRITE);
        if (form == null || !validator.validate(form).isEmpty() || !Objects.equals(form.workspaceId(), context.getWorkspaceId()))
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        var previous = commands.lockCreationRequest(context, form.requestId());
        if (previous != null) {
            if (!request(previous).form().equals(form)) throw new BusinessException(Code.CONTENT_REVISION_REQUEST_CONFLICT);
            return snapshot(context, previous);
        }
        var workspace = revisions.workspace(context, form.contentItemId());
        var body = workspace.working();
        if (body == null || workspace.contentType() != CreationContentTypeEnum.ARTICLE
                || !Objects.equals(workspace.version(), form.expectedItemVersion())
                || !Objects.equals(body.contentBodyId(), form.contentBodyId())
                || !Objects.equals(body.bodyVersion(), form.expectedBodyVersion())
                || !Objects.equals(body.bodyHash(), form.expectedBodyHash())) throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        rewrite.sourceHtml(body.document());
        boolean humanize = "humanize".equals(form.operation());
        if (!systemSettings.detectorConfigured()) throw new BusinessException(Code.AIGC_DETECTION_FAILED, "请先在管理台「系统配置 → 系统配置」配置朱雀 API Key");
        boolean needsStrategy = humanize && ("deep".equals(form.aiTasteMode()) || "deep".equals(form.reduceAiTier()));
        var strategy = needsStrategy ? models.defaultModel(context, CreationModelRoleEnum.STRATEGY) : null;
        var executor = humanize
                ? models.defaultModel(context, CreationModelRoleEnum.EXECUTOR) : null;
        if (needsStrategy) requireModel(context, strategy, CreationModelRoleEnum.STRATEGY);
        if (humanize)
            requireModel(context, executor, CreationModelRoleEnum.EXECUTOR);
        var frozen = new Frozen(2, form, body.document(), strategy, executor, humanize ? quality.freezeReviewPrompts() : null);
        String frozenJson = documents.encode(frozen);
        var reference = new Request(form, documents.hash(frozenJson));
        String json = documents.encode(reference);
        var policy = new WorkspaceCreationPolicyDTO(1, CreationModelSourceEnum.WORKSPACE, documents.hash(json));
        var command = commands.createConfirmedWorkspaceActionRef(context, body.creationAccountId(), form.requestId(), json,
                policy, BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getCommandType());
        commands.approveCreation(context, command.commandId(), policy.scopeHash());
        var job = jobs.createConfirmedJobRef(context, new ConfirmedJobIntentDTO(command.commandId(),
                BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getValue(), JOB_TIMEOUT_SECONDS, 2,
                "humanize".equals(form.operation()) ? "等待检测并修订正文" : "等待 AI 味检测"));
        jobs.addJobArtifactRef(job, INPUT_ARTIFACT, "原工作稿与模型选择", mapper.valueToTree(frozen),
                mapper.createObjectNode().put("inputHash", reference.inputHash()), "active");
        return snapshot(context, commands.requireCommandRef(context.getWorkspaceId(), command.commandId()));
    }

    @Transactional(readOnly = true)
    public ContentWorkbenchReviewVO detail(WorkspaceRequestContext context, Long commandId, String requestId) {
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_READ);
        if ((commandId == null) == (requestId == null || requestId.isBlank())) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        var command = commandId == null ? commands.findCreationRequest(context, requestId)
                : commands.requireCommandRef(context.getWorkspaceId(), commandId);
        return command == null ? null : snapshot(context, command);
    }

    @Transactional(propagation = Propagation.NEVER)
    public void execute(JobExecutionLeaseDTO lease) {
        if (lease == null || !BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getValue().equals(lease.jobType()))
            throw new BusinessException(Code.JOB_LEASE_LOST);
        var tx = new TransactionTemplate(transactions);
        try {
            var context = contexts.resolveExecution(lease.workspaceId(), lease.operatorUserId(), "job", lease.traceId(), WorkspacePermissionEnum.CONTENT_WRITE);
            var frozen = tx.execute(status -> {
                var command = commands.requireCommandRef(lease.workspaceId(), lease.commandId());
                var ref = request(command);
                var raw = jobs.readWorkspaceOwnerArtifact(lease, INPUT_ARTIFACT);
                var input = convert(raw, Frozen.class);
                if ((input.schemaVersion() != 1 && input.schemaVersion() != 2) || !input.form().equals(ref.form())
                        || !Objects.equals(documents.hash(documents.encode(input)), ref.inputHash())
                        || !Objects.equals(documents.hash(documents.encode(input.document())), input.form().expectedBodyHash())
                        || !Objects.equals(commands.workspaceCreationPolicy(command).scopeHash(), documents.hash(command.requestJson())))
                    throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
                return input;
            });
            if (frozen == null) throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
            int[] step = {0};
            ContentQualityService.WorkspaceModelCaller caller = new ContentQualityService.WorkspaceModelCaller() {
                public String prompt(CreationPromptLibrary.Template template) {
                    return frozen.prompts() == null ? template.original() : frozen.prompts().get(template);
                }
                public String invoke(String role, String system, String user, double temperature, int tokens, int timeout) {
                    return ContentWorkbenchReviewService.this.invoke(context, lease, frozen, "review.step." + ++step[0], role, system, user, temperature, tokens, timeout);
                }
            };
            String html = rewrite.sourceHtml(frozen.document());
            JsonNode report = null;
            ContentDocumentDTO result = null;
            boolean humanize = "humanize".equals(frozen.form().operation());
            if (humanize || frozen.schemaVersion() == 1) report = quality.workspaceQuality(frozen.document().title(), html, frozen.form().aiTasteMode(), caller);
            if (humanize) {
                String rewritten = quality.workspaceRewrite(frozen.document().title(), html, frozen.form().reduceAiTier(), report, caller);
                result = rewrite.apply(frozen.document(), rewritten);
                html = rewrite.sourceHtml(result);
                if (frozen.schemaVersion() == 1) report = quality.workspaceQuality(result.title(), html, frozen.form().aiTasteMode(), caller);
            }
            if (frozen.schemaVersion() == 2) {
                String text = org.jsoup.Jsoup.parseBodyFragment(html).body().wholeText().strip();
                String hash = documents.hash(text);
                report = jobs.workspaceTextArtifact(lease, "review.zhuque", hash);
                if (report == null) {
                    String key = systemSettings.detectorCredential();
                    jobs.beginWorkspaceTextCall(lease, "review.zhuque", hash);
                    report = detector.detect(text, key);
                    jobs.completeWorkspaceTextCall(lease, "review.zhuque", hash, mapper.createObjectNode().put("provider", "zhuque-text"));
                    jobs.storeWorkspaceTextArtifact(lease, "review.zhuque", hash, report);
                }
            }
            var finalDocument = result;
            var finalReport = quality.workspaceQualityView(report);
            tx.executeWithoutResult(status -> {
                jobs.requireExecutionLease(lease, false);
                var output = mapper.createObjectNode();
                output.set("quality", finalReport);
                if (finalDocument != null) {
                    var candidate = revisions.appendWorkbenchCandidate(context, lease, frozen.form(), finalDocument);
                    output.put("candidateBodyId", candidate.contentBodyId().toString());
                    output.put("candidateBodyHash", candidate.bodyHash());
                }
                commands.completeConfirmedAction(context, lease.commandId(), output);
                jobs.finishLeasedJob(lease, JobCompletionStatusEnum.COMPLETED, output,
                        finalDocument == null ? "AI 味检测完成" : "整稿修订候选待审阅");
            });
        } catch (Exception exception) {
            Code failure = exception instanceof BusinessException business ? Code.getCodeByCodeInt(business.getCodeInt()) : Code.AIGC_REWRITE_FAILED;
            try { tx.executeWithoutResult(status -> jobs.failLeasedAction(lease, failure == null ? Code.AIGC_REWRITE_FAILED : failure)); }
            catch (Exception unfinished) { log.warn("原工作台修订任务等待租约恢复，jobId={}", lease.jobId()); }
        }
    }

    private void requireModel(WorkspaceRequestContext context, ModelSelectionPreviewDTO model, CreationModelRoleEnum role) {
        if (model == null || model.role() != role || model.source() != CreationModelSourceEnum.WORKSPACE
                || model.reason() != ModelSelectionReasonEnum.CONFIGURED)
            throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        models.verify(context, new WorkspaceTextStepInputDTO(1, model, "", "配置核对", 0.1, 1, 1));
    }

    private String invoke(WorkspaceRequestContext context, JobExecutionLeaseDTO lease, Frozen frozen, String step,
            String role, String system, String user, double temperature, int tokens, int timeout) {
        var model = "strategy".equals(role) ? frozen.strategy() : frozen.executor();
        if (model == null) throw new BusinessException(Code.MODEL_SELECTION_INVALID);
        var input = new WorkspaceTextStepInputDTO(1, model, system, user, temperature, tokens, timeout);
        var saved = models.resultArtifact(lease, step, input);
        var result = saved == null ? models.invoke(context, lease, step, input) : convert(saved, TextModelInvocationDTO.class);
        if (result.evidence() == null || result.evidence().callStatus() != ModelCallObservationStatusEnum.RETURNED
                || !result.evidence().completeResponseObserved() || !result.evidence().finishObserved()
                || !"stop".equals(result.evidence().finishReason()) || result.reply() == null || result.reply().length() > 1_500_000)
            throw new BusinessException(Code.AIGC_MODEL_OUTPUT_INVALID);
        if (saved == null) models.storeResultArtifact(lease, step, input, mapper.valueToTree(result));
        return result.reply();
    }

    private ContentWorkbenchReviewVO snapshot(WorkspaceRequestContext context, CommandRefDTO command) {
        var ref = request(command);
        if (!Objects.equals(command.workspaceId(), context.getWorkspaceId())
                || !Objects.equals(command.operatorUserId(), context.getOperatorUserId())) throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        var job = jobs.findConfirmedJobRef(context, command.commandId());
        if (job == null || !Objects.equals(job.workspaceId(), command.workspaceId())
                || !Objects.equals(job.commandId(), command.commandId()) || !Objects.equals(job.userId(), command.operatorUserId())
                || !BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getValue().equals(job.type()))
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        var form = ref.form();
        var output = "completed".equals(job.status()) ? parse(job.outputJson()) : mapper.createObjectNode();
        Long candidateId = output.hasNonNull("candidateBodyId") ? Long.valueOf(output.path("candidateBodyId").asText()) : null;
        var candidate = candidateId == null ? null : revisions.detail(context, candidateId);
        if (candidate != null && (!"humanize".equals(form.operation())
                || !Objects.equals(candidate.contentItemId(), form.contentItemId())
                || !Objects.equals(candidate.workspaceId(), context.getWorkspaceId())
                || !Objects.equals(candidate.baseBodyId(), form.contentBodyId())
                || candidate.status() != ContentRevisionStatusEnum.CANDIDATE
                || !Objects.equals(candidate.bodyHash(), output.path("candidateBodyHash").asText())))
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        return new ContentWorkbenchReviewVO(context.getWorkspaceId(), command.commandId(), job.jobId(), job.status(), form.operation(),
                form.contentItemId(), form.contentBodyId(), form.expectedItemVersion(), form.expectedBodyVersion(), form.expectedBodyHash(),
                form.aiTasteMode(), form.reduceAiTier(), output.get("quality"), candidate == null ? null : ContentDocumentVO.from(candidate.document()),
                candidateId, candidate == null ? null : candidate.bodyHash(), command.errorMessage());
    }

    private Request request(CommandRefDTO command) {
        if (command == null || !BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getCommandType().equals(command.commandType()))
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        var request = convert(parse(command.requestJson()), Request.class);
        if (request == null || request.form() == null || !validator.validate(request.form()).isEmpty()
                || !Objects.equals(request.form().workspaceId(), command.workspaceId())
                || !Objects.equals(request.form().requestId(), command.idempotencyKey())
                || request.inputHash() == null || !request.inputHash().matches("[a-f0-9]{64}"))
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        return request;
    }
    private JsonNode parse(String json) {
        try { return json == null || json.isBlank() ? mapper.createObjectNode() : mapper.readTree(json); }
        catch (Exception exception) { throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID); }
    }
    private <T> T convert(JsonNode node, Class<T> type) {
        try { return mapper.treeToValue(node, type); }
        catch (Exception exception) { throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID); }
    }

    public record Request(ContentWorkbenchReviewForm form, String inputHash) { }
    public record Frozen(int schemaVersion, ContentWorkbenchReviewForm form, ContentDocumentDTO document,
                         ModelSelectionPreviewDTO strategy, ModelSelectionPreviewDTO executor,
                         @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
                         java.util.Map<CreationPromptLibrary.Template,String> prompts) {
        public Frozen(int schemaVersion, ContentWorkbenchReviewForm form, ContentDocumentDTO document,
                      ModelSelectionPreviewDTO strategy, ModelSelectionPreviewDTO executor) {
            this(schemaVersion, form, document, strategy, executor, null);
        }
    }
}
