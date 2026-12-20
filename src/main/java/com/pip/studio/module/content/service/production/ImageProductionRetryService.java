package com.pip.studio.module.content.service.production;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.*;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.billing.model.dto.QuotaImageStepRecordDTO;
import com.pip.studio.module.billing.service.CreationQuotaService;
import com.pip.studio.module.content.entity.TbContentImageRetryClaim;
import com.pip.studio.module.content.mapper.TbContentImageRetryClaimMapper;
import com.pip.studio.module.content.model.dto.*;
import com.pip.studio.module.content.service.ContentDocumentService;
import com.pip.studio.module.content.service.ContentRevisionService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** 原单图补生成账本与占用核查；不读取当前 Brief、不持有版本 Owner、不调用模型。 */
@Service
@RequiredArgsConstructor
public class ImageProductionRetryService {
    /** 新意图的步骤前缀，不复用父预算或父步骤键。 */
    private static final String IMAGE_RETRY_STEP_PREFIX = "image.retry.";
    /** 仍有效的父位置占用，不能逻辑删除以允许重复发送。 */
    private static final String RETRY_CLAIM_ACTIVE = "active";
    /** 原未开始意图被明确替代后的保留状态。 */
    private static final String RETRY_CLAIM_SUPERSEDED = "superseded";
    /** 父链核查深度上限，防止无限回溯。 */
    private static final int MAX_RETRY_DEPTH = 64;
    /** 原确认/结果定位载荷字符上限。 */
    private static final int MAX_REQUEST_CHARS = 8192;
    /** 只接受明确填写的对外标题，避免把内部指令当成标题。 */
    private static final String IMAGE_FALLBACK_TITLE = "图片作品";
    /** 只有真实终态父任务可形成新补生成意图。 */
    private static final Set<String> TERMINAL_JOB_STATUSES = Set.of("completed", "failed", "canceled");
    private final CommandService commandService;
    private final JobService jobService;
    private final CreationQuotaService quotaService;
    private final ContentRevisionService revisionService;
    private final ContentDocumentService documentService;
    private final ImmutableImageService immutableImageService;
    private final TbContentImageRetryClaimMapper retryClaimMapper;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    /** 调用方持有原父意图创建锁，仅允许明确取消且从未创建 Job 的旧占用被替代。 */
    public void requireAvailableClaim(WorkspaceRequestContext context, Long parentId, String stepKey) {
        var previous = retryClaim(context, parentId);
        if (previous != null) {
            var prior = requireCommand(context, previous.getChildCommandId());
            if (!Objects.equals(previous.getOriginalStepKey(), stepKey)
                    || !CommandService.STATUS_CANCELED.equals(prior.status())
                    || jobService.findConfirmedJobRef(context, prior.commandId()) != null) {
                throw new BusinessException(Code.CREATIVE_GENERATION_INVALID, "本次图片已有后续生成意图，请先恢复或处理该任务");
            }
        }
    }

    /** 加入原 prepare 短事务登记新占用；旧记录仅改为 superseded，不删除事实。 */
    public void registerClaim(WorkspaceRequestContext context, CreativeGenerationRequestDTO request, Long commandId) {
        requireAvailableClaim(context, request.retryOfCommandId(), request.retryStepKey());
        var previous = retryClaim(context, request.retryOfCommandId());
        if (previous != null) {
            previous.setStatus(RETRY_CLAIM_SUPERSEDED);
            previous.setUpdateUserId(context.getOperatorUserId());
            if (retryClaimMapper.updateById(previous) != 1) throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
        var claim = new TbContentImageRetryClaim();
        claim.setWorkspaceId(context.getWorkspaceId());
        claim.setParentCommandId(request.retryOfCommandId());
        claim.setChildCommandId(commandId);
        claim.setOriginalStepKey(request.retryStepKey());
        claim.setStatus(RETRY_CLAIM_ACTIVE);
        claim.setCreateUserId(context.getOperatorUserId());
        claim.setUpdateUserId(context.getOperatorUserId());
        if (retryClaimMapper.insert(claim) != 1) throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
    }

    public List<ImmutableImageRefDTO> requireRetryPlan(WorkspaceRequestContext context,
            CreativeGenerationRequestDTO request, CreativeBriefVersionDTO version, Long childCommandId) {
        if (request.retryOfCommandId() == null) throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        if (childCommandId != null) requireRetryClaim(context, request, childCommandId);
        var prefix = completedPrefix(context, request.retryOfCommandId(), request.contentItemId(), version, new HashSet<>());
        var input = version.preparation().input();
        int ordinal = prefix.size();
        if (ordinal >= input.imageSteps().size()
                || !Objects.equals(request.retryStepKey(), input.imageSteps().get(ordinal).stepKey())) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID, "图片位置已变化，请恢复原任务");
        }
        return prefix;
    }

    public List<ImmutableImageRefDTO> requireRetryPlan(WorkspaceRequestContext context,
            CreativeGenerationRequestDTO request, CreativeBriefVersionDTO version) {
        return requireRetryPlan(context, request, version, null);
    }

    private List<ImmutableImageRefDTO> completedPrefix(WorkspaceRequestContext context, Long commandId,
            Long contentItemId, CreativeBriefVersionDTO version, Set<Long> seen) {
        if (commandId == null || !seen.add(commandId) || seen.size() > MAX_RETRY_DEPTH) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
        var command = requireCommand(context, commandId);
        var request = request(command);
        var input = version.preparation().input();
        if (!Objects.equals(request.briefVersionId(), version.versionId())
                || !Objects.equals(request.inputHash(), version.preparation().inputHash())
                || !Objects.equals(request.contentItemId(), contentItemId)
                || !Objects.equals(command.activePlatformAccountId(), input.input().accountId())
                || command.quotaReservationId() == null || command.quotaReservationId() <= 0) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
        var job = jobService.findConfirmedJobRef(context, commandId);
        if (job == null || !ContentJobTypeEnum.IMAGE_GENERATE.getValue().equals(job.type())
                || !TERMINAL_JOB_STATUSES.contains(job.status())) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID, "原图片任务尚未终结");
        }
        List<ImmutableImageRefDTO> images = new ArrayList<>();
        if (request.retryOfCommandId() == null) {
            var records = quotaService.imageSteps(context, command.quotaReservationId(), job.jobId(),
                    input.imageSteps().stream().map(CreativeFrozenInputDTO.ImageStep::stepKey).toList());
            boolean missing = false;
            for (int index = 0; index < records.size(); index++) {
                var record = records.get(index);
                if (record != null && record.step().status() == QuotaStepStatusEnum.SETTLED) {
                    if (missing) throw new BusinessException(Code.QUOTA_DATA_INVALID);
                    images.add(verifiedImage(context, context.getWorkspaceId(), input.imageSteps().get(index), record));
                } else {
                    requireUnsent(record);
                    missing = true;
                }
            }
        } else {
            requireRetryClaim(context, request, commandId);
            images.addAll(completedPrefix(context, request.retryOfCommandId(), contentItemId, version, seen));
            int ordinal = images.size();
            if (ordinal >= input.imageSteps().size() || !Objects.equals(request.retryStepKey(), input.imageSteps().get(ordinal).stepKey())) {
                throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
            }
            var record = quotaService.imageSteps(context, command.quotaReservationId(), job.jobId(),
                    List.of(retryStepKey(commandId))).getFirst();
            if (record != null && record.step().status() == QuotaStepStatusEnum.SETTLED) {
                images.add(verifiedImage(context, context.getWorkspaceId(), input.imageSteps().get(ordinal), record));
            } else {
                requireUnsent(record);
            }
        }
        if (JobCompletionStatusEnum.COMPLETED.getValue().equals(job.status())) {
            var outcome = parse(job.outputJson(), CreativeGenerationOutcomeDTO.class);
            var candidate = revisionService.detail(context, outcome.candidateBodyId());
            if (!Objects.equals(candidate.contentItemId(), request.contentItemId())
                    || !Objects.equals(candidate.bodyHash(), outcome.bodyHash())
                    || candidate.generation() == null || !Objects.equals(candidate.generation().jobId(), job.jobId())
                    || !Objects.equals(candidate.generation().commandId(), commandId)
                    || !Objects.equals(candidate.document().media(), imageDocument(input, images).media())) {
                throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
            }
        }
        return images;
    }

    private void requireUnsent(QuotaImageStepRecordDTO record) {
        if (record != null && record.step().status() != QuotaStepStatusEnum.RELEASED) {
            throw new BusinessException(Code.QUOTA_STEP_CONFLICT, "原图片可能已调用，请先核对原任务和费用");
        }
    }

    public ImmutableImageRefDTO verifiedImage(WorkspaceRequestContext context, Long workspaceId,
            CreativeFrozenInputDTO.ImageStep frozen, QuotaImageStepRecordDTO record) {
        if (record == null || !Objects.equals(record.inputHash(), frozen.quote().inputHash())
                || record.step().status() != QuotaStepStatusEnum.SETTLED || record.receipt() == null
                || record.receipt().assetId() == null) throw new BusinessException(Code.QUOTA_DATA_INVALID);
        var asset = immutableImageService.reference(context, record.receipt().assetId());
        if (!Objects.equals(asset.workspaceId(), workspaceId)
                || !Objects.equals(asset.checksum(), record.receipt().assetChecksum())
                || !Objects.equals(asset.width() + "x" + asset.height(), frozen.invocation().size())
                || !"image/png".equals(asset.contentType())) {
            throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
        }
        return asset;
    }

    public ContentDocumentDTO imageDocument(CreativeFrozenInputDTO input, List<ImmutableImageRefDTO> images) {
        var media = images.stream().map(ref -> new ContentDocumentDTO.MediaRef(ref.assetId(), ContentMediaRoleEnum.GALLERY,
                new ContentDocumentDTO.ImageEvidence(ref.schemaVersion(), ref.contentType(), ref.sizeBytes(),
                        ref.width(), ref.height(), ref.checksum()))).toList();
        return new ContentDocumentDTO(ContentDocumentService.IMAGE_SCHEMA_VERSION, CreationContentTypeEnum.IMAGE,
                input.input().presentationSubtype(), imageTitle(input), imageCaption(input), "", media);
    }

    public CreativeFrozenInputDTO.ImageStep retryStep(CreativeGenerationRequestDTO request, CreativeFrozenInputDTO input) {
        return input.imageSteps().stream().filter(step -> step.stepKey().equals(request.retryStepKey()))
                .findFirst().orElseThrow(() -> new BusinessException(Code.CREATIVE_GENERATION_INVALID));
    }

    public String retryStepKey(Long commandId) {
        return IMAGE_RETRY_STEP_PREFIX + commandId;
    }

    private TbContentImageRetryClaim retryClaim(WorkspaceRequestContext context, Long parentCommandId) {
        return retryClaimMapper.selectOne(Wrappers.<TbContentImageRetryClaim>lambdaQuery()
                .eq(TbContentImageRetryClaim::getWorkspaceId, context.getWorkspaceId())
                .eq(TbContentImageRetryClaim::getParentCommandId, parentCommandId)
                .eq(TbContentImageRetryClaim::getStatus, RETRY_CLAIM_ACTIVE));
    }

    public void requireRetryClaim(WorkspaceRequestContext context, CreativeGenerationRequestDTO request, Long childCommandId) {
        var claim = retryClaim(context, request.retryOfCommandId());
        if (claim == null || !Objects.equals(claim.getChildCommandId(), childCommandId)
                || !Objects.equals(claim.getOriginalStepKey(), request.retryStepKey())
                || !Objects.equals(claim.getCreateUserId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
    }

    public String imageTitle(CreativeFrozenInputDTO input) {
        var plan = input.input().requirements().galleryPlan();
        return plan == null || plan.title() == null || plan.title().isBlank() ? IMAGE_FALLBACK_TITLE : plan.title().strip();
    }

    public String imageCaption(CreativeFrozenInputDTO input) {
        var plan = input.input().requirements().galleryPlan();
        return plan == null || plan.caption() == null ? "" : plan.caption().strip();
    }

    private CommandRefDTO requireCommand(WorkspaceRequestContext context, Long id) {
        var command = commandService.requireCommandRef(context.getWorkspaceId(), id);
        if (!ContentCommandTypeEnum.isOwnerAction(command.commandType())
                || !Objects.equals(command.operatorUserId(), context.getOperatorUserId()) || !Boolean.TRUE.equals(command.requiresConfirmation())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return command;
    }

    private CreativeGenerationRequestDTO request(CommandRefDTO command) {
        if (command.requestJson() == null || command.requestJson().length() > MAX_REQUEST_CHARS) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
        return documentService.readGenerationRequest(command.requestJson());
    }

    private <T> T parse(String json, Class<T> type) {
        if (json == null || json.length() > MAX_REQUEST_CHARS) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
        try {
            T value = objectMapper.readerFor(type).with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                    .with(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                    .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT).readValue(json);
            if (value == null || !validator.validate(value).isEmpty()) {
                throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
            }
            return value;
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
    }

}
