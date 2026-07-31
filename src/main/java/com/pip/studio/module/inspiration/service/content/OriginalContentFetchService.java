package com.pip.studio.module.inspiration.service.content;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationMediaDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationSubscriptionDetailRow;
import com.pip.studio.module.inspiration.model.vo.InspirationContentFetchVO;
import com.pip.studio.module.inspiration.model.vo.InspirationContentStatusVO;
import com.pip.studio.module.material.service.ObjectStorageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 原文补齐应用服务，负责权限、幂等 Job、正文持久化和唯一 contentStatus 状态。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OriginalContentFetchService {

    private static final int INLINE_CONTENT_MAX_BYTES = 64 * 1024;
    private static final String CONTENT_STORAGE_SCENE = "inspiration/subscription-content";
    /** 已经过网页正文抽取和清洗的内容来源。 */
    private static final List<String> PAGE_CONTENT_SOURCES = List.of(
            "page-readability",
            "page-trafilatura",
            "page-browser",
            "page-jsoup"
    );

    private final TbInspirationChannelItemMapper channelItemMapper;
    private final WorkspaceService workspaceService;
    private final OriginalContentExtractor extractor;
    private final InspirationMediaCodec mediaCodec;
    private final ObjectStorageService objectStorageService;
    private final JobService jobService;

    /**
     * 提交原文补齐任务；已有正文或活动任务会直接复用。
     */
    @Transactional(rollbackFor = Exception.class)
    public InspirationContentFetchVO submit(WorkspaceRequestContext context, Long itemId) {
        return submit(context, null, itemId);
    }

    /**
     * 提交归一化热点来源的原文补齐任务。
     */
    @Transactional(rollbackFor = Exception.class)
    public InspirationContentFetchVO submitHotspotSource(
            WorkspaceRequestContext context,
            Long hotspotItemId,
            Long itemId
    ) {
        if (hotspotItemId == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return submit(context, hotspotItemId, itemId);
    }

    private InspirationContentFetchVO submit(
            WorkspaceRequestContext context,
            Long hotspotItemId,
            Long itemId
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        requireReadable(safeContext, hotspotItemId, itemId);
        jobService.lockJobCreation(
                "inspiration-content-fetch",
                safeContext.getWorkspaceId() + ":" + itemId
        );
        InspirationSubscriptionDetailRow readable = requireReadable(safeContext, hotspotItemId, itemId);
        ContentMetadata metadata = metadata(readable.getMetaJson());
        boolean existingContent = readable.getContentSizeBytes() != null && readable.getContentSizeBytes() > 0L;
        boolean pageExtractionRequired = requiresPageExtraction(hotspotItemId, readable);
        boolean usableExistingContent = existingContent
                && (!pageExtractionRequired || PAGE_CONTENT_SOURCES.contains(metadata.source()));
        if (usableExistingContent && "ready".equals(status(metadata, true, readable.getSummary()))) {
            return InspirationContentFetchVO.builder()
                    .itemId(itemId)
                    .jobId(metadata.jobId())
                    .contentStatus("ready")
                    .existingContent(true)
                    .reusedJob(false)
                    .retryAfterSeconds(0)
                    .build();
        }
        TbInspirationChannelItem item = channelItemMapper.selectById(itemId);
        if (item == null || item.getDeleted() != null && item.getDeleted() != 0) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        String fingerprint = firstNotBlank(item.getContentFingerprint(), item.getChannelItemKey(), String.valueOf(itemId));
        JobRefDTO activeJob = activeJob(safeContext.getWorkspaceId(), metadata.jobId());
        if (activeJob != null) {
            markStatus(itemId, "fetching", metadata.source(), metadata.quality(), metadata.fetchedTime(), activeJob.jobId(), "");
            return InspirationContentFetchVO.builder()
                    .itemId(itemId)
                    .jobId(activeJob.jobId())
                    .contentStatus("fetching")
                    .existingContent(existingContent)
                    .reusedJob(true)
                    .retryAfterSeconds(2)
                    .build();
        }
        JobCreateForm request = new JobCreateForm();
        request.setWorkspaceId(safeContext.getWorkspaceId());
        request.setJobKey(
                "inspiration.content.fetch:"
                        + itemId
                        + ":"
                        + fingerprint
                        + ":after:"
                        + (metadata.jobId() == null ? "initial" : metadata.jobId())
        );
        request.setJobType(HotspotJobTypeEnum.ORIGINAL_CONTENT_FETCH.getValue());
        ObjectNode input = JsonPayloads.objectNode();
        input.put("workspace_id", safeContext.getWorkspaceId());
        input.put("user_id", safeContext.getOperatorUserId());
        input.put("item_id", itemId);
        input.put("content_fingerprint", fingerprint);
        request.setInputJson(input.toString());
        request.setMessage("正在补齐原文");
        request.setTimeoutSeconds(60);
        request.setMaxAttempts(3);
        JobRefDTO job = jobService.createJobRef(safeContext, request);
        markStatus(itemId, "fetching", metadata.source(), metadata.quality(), metadata.fetchedTime(), job.jobId(), "");
        return InspirationContentFetchVO.builder()
                .itemId(itemId)
                .jobId(job.jobId())
                .contentStatus("fetching")
                .existingContent(existingContent)
                .reusedJob(false)
                .retryAfterSeconds(2)
                .build();
    }

    private JobRefDTO activeJob(Long workspaceId, Long jobId) {
        if (jobId == null) {
            return null;
        }
        JobRefDTO job = jobService.findJobRef(jobId);
        if (job == null
                || !Objects.equals(workspaceId, job.workspaceId())
                || !HotspotJobTypeEnum.ORIGINAL_CONTENT_FETCH.getValue().equals(job.type())
                || !List.of("queued", "running").contains(clean(job.status()))) {
            return null;
        }
        return job;
    }

    /**
     * 查询当前用户可读条目的原文补齐状态。
     */
    public InspirationContentStatusVO status(WorkspaceRequestContext context, Long itemId) {
        return status(context, null, itemId);
    }

    /**
     * 查询归一化热点来源的原文补齐状态。
     */
    public InspirationContentStatusVO hotspotSourceStatus(
            WorkspaceRequestContext context,
            Long hotspotItemId,
            Long itemId
    ) {
        if (hotspotItemId == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return status(context, hotspotItemId, itemId);
    }

    private InspirationContentStatusVO status(
            WorkspaceRequestContext context,
            Long hotspotItemId,
            Long itemId
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        InspirationSubscriptionDetailRow row = requireReadable(safeContext, hotspotItemId, itemId);
        ContentMetadata metadata = metadata(row.getMetaJson());
        boolean hasContent = row.getContentSizeBytes() != null && row.getContentSizeBytes() > 0L;
        boolean pageExtractionRequired = requiresPageExtraction(hotspotItemId, row);
        boolean usableContent = hasContent
                && (!pageExtractionRequired || PAGE_CONTENT_SOURCES.contains(metadata.source()));
        String status = status(metadata, usableContent, row.getSummary());
        if (pageExtractionRequired && !usableContent && "ready".equals(status)) {
            status = "partial";
        }
        return InspirationContentStatusVO.builder()
                .itemId(itemId)
                .jobId(metadata.jobId())
                .contentStatus(status)
                .contentSource(metadata.source())
                .contentQuality(metadata.quality())
                .contentFetchedTime(metadata.fetchedTime())
                .failureReason(metadata.failureReason())
                .retryAfterSeconds("fetching".equals(status) ? 2 : 0)
                .build();
    }

    /**
     * Job Worker 执行原文补齐；内容指纹变化时拒绝用旧任务覆盖新事实。
     */
    public InspirationContentStatusVO executeFetch(Long itemId, String expectedFingerprint, Long jobId) {
        TbInspirationChannelItem item = channelItemMapper.selectById(itemId);
        if (item == null) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        String currentFingerprint = firstNotBlank(item.getContentFingerprint(), item.getChannelItemKey(), String.valueOf(itemId));
        if (!clean(expectedFingerprint).isBlank() && !clean(expectedFingerprint).equals(currentFingerprint)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "来源内容已变化，请重新提交原文补齐");
        }
        String sourceUrl = firstNotBlank(item.getCanonicalUrl(), item.getSourceUrl());
        if (sourceUrl.isBlank()) {
            markStatus(itemId, "blocked", "", BigDecimal.ZERO, LocalDateTime.now(), jobId, "missing_source_url");
            throw new BusinessException(Code.HOTSPOT_URL_BLOCKED);
        }
        try {
            OriginalContentExtractor.ExtractionResult extracted = extractor.extract(sourceUrl);
            persist(item, extracted, jobId);
            return statusFromItem(channelItemMapper.selectById(itemId));
        } catch (Exception ex) {
            String status = ex instanceof BusinessException businessException
                    && (businessException.getCodeInt() == Code.HOTSPOT_URL_BLOCKED.getCode()
                    || businessException.getCodeInt() == Code.HOTSPOT_URL_REDIRECT_BLOCKED.getCode())
                    ? "blocked"
                    : "failed";
            markStatus(itemId, status, "", BigDecimal.ZERO, LocalDateTime.now(), jobId, clean(ex.getMessage()));
            throw ex;
        }
    }

    /**
     * 话题拓展 Job 内按需同步复用同一抽取和持久化能力，失败由调用方降级。
     */
    public InspirationContentStatusVO fetchNow(Long itemId) {
        TbInspirationChannelItem item = channelItemMapper.selectById(itemId);
        if (item == null) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        return executeFetch(itemId, item.getContentFingerprint(), null);
    }

    private void persist(
            TbInspirationChannelItem item,
            OriginalContentExtractor.ExtractionResult extracted,
            Long jobId
    ) {
        byte[] bytes = extracted.contentBody().getBytes(StandardCharsets.UTF_8);
        String previousStorageKey = clean(item.getContentStorageKey());
        String nextStorageKey = "";
        if (bytes.length <= INLINE_CONTENT_MAX_BYTES) {
            item.setContentBody(extracted.contentBody());
            item.setContentStorageKey(null);
        } else {
            ObjectStorageService.StoredObject stored = objectStorageService.uploadDeduplicatedBytes(
                    item.getWorkspaceId() == null ? BasicConstant.SYSTEM_WORKSPACE_ID : item.getWorkspaceId(),
                    CONTENT_STORAGE_SCENE,
                    extracted.contentFingerprint(),
                    contentSuffix(extracted.contentFormat()),
                    contentType(extracted.contentFormat()),
                    bytes
            );
            if (stored == null || clean(stored.storageKey()).isBlank()) {
                throw new IllegalStateException("原文正文对象存储写入失败");
            }
            nextStorageKey = stored.storageKey();
            item.setContentBody("");
            item.setContentStorageKey(nextStorageKey);
        }
        item.setContentFormat(extracted.contentFormat());
        item.setContentSizeBytes((long) bytes.length);
        if (!clean(extracted.author()).isBlank()) {
            item.setAuthor(extracted.author());
        }
        if (!clean(extracted.language()).isBlank()) {
            item.setContentLanguage(extracted.language());
        }
        if (!clean(extracted.canonicalUrl()).isBlank()) {
            item.setCanonicalUrl(extracted.canonicalUrl());
        }
        if (!clean(extracted.coverUrl()).isBlank()) {
            item.setCoverSourceUrl(extracted.coverUrl());
        }
        List<InspirationMediaDTO> media = new ArrayList<>(mediaCodec.decode(
                item.getMediaJson(),
                firstNotBlank(item.getCanonicalUrl(), item.getSourceUrl()),
                item.getCoverSourceUrl()
        ));
        media.addAll(mediaCodec.decode(
                mediaCodec.encodeSourceMedia(
                        extracted.media(),
                        extracted.coverUrl(),
                        "page_readability",
                        firstNotBlank(extracted.canonicalUrl(), extracted.finalUrl())
                ),
                extracted.finalUrl(),
                extracted.coverUrl()
        ));
        item.setMediaSchemaVersion(InspirationMediaCodec.SCHEMA_NAME);
        item.setMediaJson(mediaCodec.encode(media));
        item.setMetaJson(contentMetaJson(
                item.getMetaJson(),
                extracted.status(),
                contentSource(extracted.extractor()),
                extracted.quality(),
                extracted.fetchedTime(),
                jobId,
                "",
                extracted.finalUrl(),
                extracted.extractor(),
                extracted.extractorVersion(),
                extracted.contentFingerprint()
        ));
        int updated = channelItemMapper.updateById(item);
        if (updated != 1) {
            if (!nextStorageKey.isBlank() && !nextStorageKey.equals(previousStorageKey)) {
                deleteObject(nextStorageKey);
            }
            throw new IllegalStateException("原文事实写入发生并发冲突");
        }
        if (!previousStorageKey.isBlank() && !previousStorageKey.equals(nextStorageKey)) {
            deleteObject(previousStorageKey);
        }
    }

    private void markStatus(
            Long itemId,
            String status,
            String source,
            BigDecimal quality,
            LocalDateTime fetchedTime,
            Long jobId,
            String failureReason
    ) {
        TbInspirationChannelItem item = channelItemMapper.selectById(itemId);
        if (item == null) {
            return;
        }
        item.setMetaJson(contentMetaJson(
                item.getMetaJson(), status, source, quality, fetchedTime, jobId,
                failureReason, "", "", "", item.getContentFingerprint()
        ));
        channelItemMapper.updateById(item);
    }

    private String contentSource(String extractor) {
        String value = clean(extractor);
        if (value.startsWith("mozilla-readability")) {
            return "page-readability";
        }
        if (value.startsWith("trafilatura")) {
            return "page-trafilatura";
        }
        if (value.startsWith("playwright")) {
            return "page-browser";
        }
        return "page-jsoup";
    }

    private String contentMetaJson(
            String existingJson,
            String status,
            String source,
            BigDecimal quality,
            LocalDateTime fetchedTime,
            Long jobId,
            String failureReason,
            String finalUrl,
            String extractor,
            String extractorVersion,
            String contentFingerprint
    ) {
        JsonNode existing = JsonPayloads.parseJson(clean(existingJson).isBlank() ? "{}" : existingJson);
        ObjectNode root = existing != null && existing.isObject()
                ? ((ObjectNode) existing).deepCopy()
                : JsonPayloads.objectNode();
        ObjectNode evidence = root.putObject("contentEvidence");
        evidence.put("status", clean(status));
        evidence.put("source", clean(source));
        evidence.put("quality", quality == null ? BigDecimal.ZERO : quality);
        evidence.put("fetchedTime", fetchedTime == null ? "" : fetchedTime.toString());
        if (jobId == null) {
            evidence.putNull("jobId");
        } else {
            evidence.put("jobId", jobId);
        }
        evidence.put("failureReason", clean(failureReason));
        evidence.put("finalUrl", clean(finalUrl));
        evidence.put("extractor", clean(extractor));
        evidence.put("extractorVersion", clean(extractorVersion));
        evidence.put("contentFingerprint", clean(contentFingerprint));
        return root.toString();
    }

    private InspirationContentStatusVO statusFromItem(TbInspirationChannelItem item) {
        ContentMetadata metadata = metadata(item == null ? "{}" : item.getMetaJson());
        boolean hasContent = item != null && item.getContentSizeBytes() != null && item.getContentSizeBytes() > 0L;
        return InspirationContentStatusVO.builder()
                .itemId(item == null ? null : item.getId())
                .jobId(metadata.jobId())
                .contentStatus(status(metadata, hasContent, item == null ? "" : item.getSummary()))
                .contentSource(metadata.source())
                .contentQuality(metadata.quality())
                .contentFetchedTime(metadata.fetchedTime())
                .failureReason(metadata.failureReason())
                .retryAfterSeconds(0)
                .build();
    }

    private InspirationSubscriptionDetailRow requireReadable(
            WorkspaceRequestContext context,
            Long hotspotItemId,
            Long itemId
    ) {
        if (itemId == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        InspirationSubscriptionDetailRow row = hotspotItemId == null
                ? channelItemMapper.selectReadableSubscriptionDetail(
                        context.getWorkspaceId(),
                        context.getOperatorUserId(),
                        itemId
                )
                : channelItemMapper.selectHotspotSourceDetail(hotspotItemId, itemId);
        if (row == null) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        return row;
    }

    private boolean requiresPageExtraction(
            Long hotspotItemId,
            InspirationSubscriptionDetailRow row
    ) {
        return hotspotItemId != null
                && row != null
                && "article".equals(clean(row.getInspirationType()))
                && !firstNotBlank(row.getCanonicalUrl(), row.getSourceUrl()).isBlank();
    }

    private WorkspaceRequestContext requireContext(WorkspaceRequestContext context) {
        if (context == null
                || context.getWorkspaceId() == null
                || context.getOperatorUserId() == null
                || !workspaceService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        return context;
    }

    private ContentMetadata metadata(String metaJson) {
        JsonNode root = JsonPayloads.parseJson(clean(metaJson).isBlank() ? "{}" : metaJson);
        JsonNode evidence = root == null ? null : root.path("contentEvidence");
        return new ContentMetadata(
                clean(JsonPayloads.textField(evidence, "status")),
                clean(JsonPayloads.textField(evidence, "source")),
                decimal(evidence == null ? null : evidence.get("quality")),
                parseDateTime(JsonPayloads.textField(evidence, "fetchedTime")),
                longValue(evidence == null ? null : evidence.get("jobId")),
                clean(JsonPayloads.textField(evidence, "failureReason"))
        );
    }

    private String status(ContentMetadata metadata, boolean hasContent, String summary) {
        String status = metadata == null ? "" : clean(metadata.status());
        if (List.of("ready", "fetching", "partial", "blocked", "failed", "expired").contains(status)) {
            return status;
        }
        if (hasContent) {
            return "ready";
        }
        return clean(summary).isBlank() ? "failed" : "partial";
    }

    private BigDecimal decimal(JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return BigDecimal.ZERO;
        }
        try {
            return value.isNumber() ? value.decimalValue() : new BigDecimal(value.asText());
        } catch (Exception ignored) {
            return BigDecimal.ZERO;
        }
    }

    private Long longValue(JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return null;
        }
        try {
            return value.isNumber() ? value.asLong() : Long.parseLong(value.asText());
        } catch (Exception ignored) {
            return null;
        }
    }

    private LocalDateTime parseDateTime(String value) {
        String text = clean(value);
        if (text.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(text);
        } catch (Exception ignored) {
            try {
                return OffsetDateTime.parse(text).toLocalDateTime();
            } catch (Exception ignoredAgain) {
                return null;
            }
        }
    }

    private String contentSuffix(String format) {
        return switch (clean(format)) {
            case "html" -> ".html";
            case "markdown" -> ".md";
            default -> ".txt";
        };
    }

    private String contentType(String format) {
        return switch (clean(format)) {
            case "html" -> "text/html; charset=utf-8";
            case "markdown" -> "text/markdown; charset=utf-8";
            default -> "text/plain; charset=utf-8";
        };
    }

    private void deleteObject(String storageKey) {
        try {
            objectStorageService.deleteTrustedObject(storageKey);
        } catch (Exception ex) {
            log.warn("原文正文对象清理失败，等待保留任务补偿，storageKey={}", storageKey, ex);
        }
    }

    private String firstNotBlank(String... values) {
        if (values != null) {
            for (String value : values) {
                if (!clean(value).isBlank()) {
                    return clean(value);
                }
            }
        }
        return "";
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private record ContentMetadata(
            String status,
            String source,
            BigDecimal quality,
            LocalDateTime fetchedTime,
            Long jobId,
            String failureReason
    ) {
    }
}
