package com.pip.studio.module.inspiration.service.content;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.common.enums.CreativeSourceScopeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotTextSanitizer;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationMediaDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationCreationRefDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationSourceContentDTO;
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
import org.springframework.transaction.annotation.Propagation;
import org.jsoup.Jsoup;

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
    /** 创作读取已有原文的字节/字符硬上限，不启动新的原文抓取。 */
    private static final int CREATION_BODY_LIMIT = 1_000_000;
    private final TbInspirationChannelItemMapper channelItemMapper;
    private final TbHotspotItemMapper hotspotItemMapper;
    private final WorkspaceService workspaceService;
    private final OriginalContentExtractor extractor;
    private final InspirationMediaCodec mediaCodec;
    private final ObjectStorageService objectStorageService;
    private final JobService jobService;

    /**
     * 读取创作来源的最小引用，复用订阅可读或公开热点来源关系校验。
     *
     * @param context 明确空间及当前有效成员
     * @param hotspotItemId 可空归一热点 ID；为空按当前成员订阅权限读取
     * @param itemId 渠道条目 ID；热点直采可为空，由服务端从热点来源关系解析
     * @return 当前可读引用；不抓取原文、不创建 Job、不承诺使用权或全文完整性
     */
    public InspirationCreationRefDTO creationReference(WorkspaceRequestContext context, Long hotspotItemId, Long itemId) {
        if (hotspotItemId == null && itemId == null
                || hotspotItemId != null && !hasPositiveId(hotspotItemId)
                || itemId != null && !hasPositiveId(itemId)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        WorkspaceRequestContext safeContext = requireContext(context);
        Long requestedItemId = hasPositiveId(itemId) ? itemId : null;
        Long resolvedItemId = resolveChannelItemId(hotspotItemId, requestedItemId);
        var row = requireReadable(safeContext, hotspotItemId, resolvedItemId);
        return new InspirationCreationRefDTO(hotspotItemId, requestedItemId, row.getTitle(), row.getInspirationType());
    }

    /**
     * 为创作快照提供现有文字，复用来源可读性判断；绝不把媒体地址当转写。
     *
     * @param context 明确空间及当前有效成员
     * @param hotspotItemId 可空公开热点 ID，否则按本人订阅权限读取
     * @param itemId 渠道条目 ID；热点直采可为空，由服务端从热点来源关系解析
     * @return 正文、摘要或标题及实际范围；不抓网页、不调用 AI、不修改灵感
     */
    @Transactional(propagation = Propagation.NEVER)
    public InspirationSourceContentDTO creationContent(WorkspaceRequestContext context, Long hotspotItemId, Long itemId) {
        if (hotspotItemId == null && itemId == null
                || hotspotItemId != null && !hasPositiveId(hotspotItemId)
                || itemId != null && !hasPositiveId(itemId)) {
            throw new BusinessException(Code.CREATIVE_SOURCE_INVALID);
        }
        WorkspaceRequestContext safeContext = requireContext(context);
        Long requestedItemId = hasPositiveId(itemId) ? itemId : null;
        Long resolvedItemId = resolveChannelItemId(hotspotItemId, requestedItemId);
        var row = requireReadable(safeContext, hotspotItemId, resolvedItemId);
        var reference = new InspirationCreationRefDTO(hotspotItemId, requestedItemId, row.getTitle(), row.getInspirationType());
        String url = firstNotBlank(row.getCanonicalUrl(), row.getSourceUrl());
        boolean bodyReadable = usesFeedSource(row)
                ? InspirationContentFacadePolicy.hasFeedBody(row.getContentBody(), row.getContentStorageKey(),
                    row.getTitle(), row.getSummary(), row.getMetaJson())
                : OriginalContentReadabilityPolicy.hasReadableContent(row.getContentBody(), row.getContentStorageKey(),
                    row.getTitle(), row.getSummary(), row.getAuthor(), row.getMetaJson());
        String body = "";
        boolean truncated = false;
        boolean bodyUnavailable = false;
        if (bodyReadable) {
            body = clean(row.getContentBody());
            if (!clean(row.getContentStorageKey()).isBlank()) {
                try {
                    body = objectStorageService.readTrustedUtf8Text(row.getContentStorageKey(), CREATION_BODY_LIMIT);
                } catch (BusinessException exception) {
                    // 已存正文撤回、丢失或超限时只使用还可见的摘要，不冒充全文读取。
                    body = "";
                    bodyUnavailable = true;
                }
            }
            if (body.length() > CREATION_BODY_LIMIT) {
                body = body.substring(0, CREATION_BODY_LIMIT);
                truncated = true;
            }
            if ("html".equalsIgnoreCase(row.getContentFormat())) {
                var document = Jsoup.parse(body);
                document.select("script,style,noscript,iframe,object,embed,form").remove();
                body = document.body().wholeText().strip();
            }
        }
        if (!body.isBlank()) {
            return new InspirationSourceContentDTO(reference, url, CreativeSourceScopeEnum.EXTRACTED_TEXT, body, truncated, bodyUnavailable);
        }
        String summary = clean(row.getSummary());
        if (summary.length() > CREATION_BODY_LIMIT) {
            summary = summary.substring(0, CREATION_BODY_LIMIT);
            truncated = true;
        }
        summary = Jsoup.parse(summary).text();
        if (!summary.isBlank()) {
            return new InspirationSourceContentDTO(reference, url, CreativeSourceScopeEnum.SUMMARY, summary, truncated, bodyUnavailable);
        }
        String title = clean(row.getTitle());
        return new InspirationSourceContentDTO(reference, url, title.isBlank() ? CreativeSourceScopeEnum.UNAVAILABLE
                : CreativeSourceScopeEnum.TITLE, title, truncated, bodyUnavailable);
    }

    /**
     * 提交内容补齐任务；RSS 订阅直接返回 Feed 内容，热榜来源缺少可信主体内容时才创建网页抽取任务。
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
        InspirationSubscriptionDetailRow initial = requireReadable(safeContext, hotspotItemId, itemId);
        if (shouldUseFeedContent(hotspotItemId, initial)) {
            return feedFetchResult(initial);
        }
        jobService.lockJobCreation(
                "inspiration-content-fetch",
                safeContext.getWorkspaceId() + ":" + itemId
        );
        InspirationSubscriptionDetailRow readable = requireReadable(safeContext, hotspotItemId, itemId);
        ContentMetadata metadata = metadata(readable.getMetaJson());
        boolean existingContent = hasReadableContent(readable);
        if (existingContent && "ready".equals(displayStatus(metadata, true, hasTrustedInlineContent(readable)))) {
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
        if (hotspotItemId != null) {
            input.put("hotspot_item_id", hotspotItemId);
        }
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
        if (shouldUseFeedContent(hotspotItemId, row)) {
            return feedStatus(row);
        }
        ContentMetadata metadata = metadata(row.getMetaJson());
        String status = displayStatus(metadata, hasReadableContent(row), hasTrustedInlineContent(row));
        return InspirationContentStatusVO.builder()
                .itemId(itemId)
                .jobId(metadata.jobId())
                .contentStatus(status)
                .contentSource(metadata.source())
                .contentQuality(metadata.quality())
                .contentFetchedTime(metadata.fetchedTime())
                .retryAfterSeconds("fetching".equals(status) ? 2 : 0)
                .build();
    }

    /**
     * Job Worker 执行原文补齐；内容指纹变化时拒绝用旧任务覆盖新事实。
     */
    public InspirationContentStatusVO executeFetch(Long itemId, String expectedFingerprint, Long jobId) {
        return executeFetch(itemId, expectedFingerprint, jobId, null);
    }

    /**
     * 执行原文补齐。只有带热点上下文的新任务允许为热榜 RSS 补齐网页；历史订阅任务继续直接使用 Feed。
     */
    public InspirationContentStatusVO executeFetch(
            Long itemId,
            String expectedFingerprint,
            Long jobId,
            Long hotspotItemId
    ) {
        TbInspirationChannelItem item = channelItemMapper.selectById(itemId);
        if (item == null) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        if (hotspotItemId == null && Boolean.TRUE.equals(channelItemMapper.usesFeedContentByItemId(itemId))) {
            return feedStatus(item);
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
        boolean readableBody = HotspotTextSanitizer.hasMeaningfulBody(
                extracted.contentBody(),
                extracted.title(),
                extracted.summary(),
                extracted.author(),
                OriginalContentReadabilityPolicy.extractorAllowsSummaryEquivalent(extracted.extractor())
        );
        boolean readableMedia = OriginalContentReadabilityPolicy.hasReadableSourceMedia(
                extracted.media(),
                extracted.coverUrl(),
                ""
        );
        if (!"ready".equals(clean(extracted.status())) || !readableBody && !readableMedia) {
            String previousStorageKey = clean(item.getContentStorageKey());
            clearContent(item);
            removeExtractedPageMedia(item);
            item.setMetaJson(contentMetaJson(
                    item.getMetaJson(),
                    "empty",
                    "",
                    BigDecimal.ZERO,
                    extracted.fetchedTime(),
                    jobId,
                    "",
                    "",
                    "",
                    "",
                    item.getContentFingerprint()
            ));
            if (channelItemMapper.updateById(item) != 1) {
                throw new IllegalStateException("原文空结果写入发生并发冲突");
            }
            deleteObject(previousStorageKey);
            return;
        }
        byte[] bytes = readableBody
                ? extracted.contentBody().getBytes(StandardCharsets.UTF_8)
                : new byte[0];
        String previousStorageKey = clean(item.getContentStorageKey());
        String nextStorageKey = "";
        if (!readableBody) {
            clearContent(item);
        } else if (bytes.length <= INLINE_CONTENT_MAX_BYTES) {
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
        if (readableBody) {
            item.setContentFormat(extracted.contentFormat());
            item.setContentSizeBytes((long) bytes.length);
        }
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
                ).stream()
                .filter(value -> !isExtractedPageMedia(value))
                .filter(value -> !isFallbackFeedCover(value, item.getCoverSourceUrl()))
                .toList());
        media.addAll(mediaCodec.decode(
                mediaCodec.encodeSourceMedia(
                        extracted.media(),
                        extracted.coverUrl(),
                        "page_cover",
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
        String previousStorageKey = clean(item.getContentStorageKey());
        boolean unavailable = !List.of("", "ready", "fetching").contains(clean(status));
        if (unavailable) {
            clearContent(item);
            removeExtractedPageMedia(item);
        }
        item.setMetaJson(contentMetaJson(
                item.getMetaJson(), status, source, quality, fetchedTime, jobId,
                failureReason, "", "", "", item.getContentFingerprint()
        ));
        if (channelItemMapper.updateById(item) == 1 && unavailable) {
            deleteObject(previousStorageKey);
        }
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
        JsonNode existingEvidence = root.path("contentEvidence");
        ObjectNode evidence = root.putObject("contentEvidence");
        evidence.put("status", clean(status));
        evidence.put("source", firstNotBlank(source, JsonPayloads.textField(existingEvidence, "source")));
        evidence.put("quality", quality == null ? BigDecimal.ZERO : quality);
        evidence.put("fetchedTime", fetchedTime == null ? "" : fetchedTime.toString());
        if (jobId == null) {
            evidence.putNull("jobId");
        } else {
            evidence.put("jobId", jobId);
        }
        evidence.put("failureReason", clean(failureReason));
        evidence.put("finalUrl", firstNotBlank(finalUrl, JsonPayloads.textField(existingEvidence, "finalUrl")));
        evidence.put("extractor", firstNotBlank(extractor, JsonPayloads.textField(existingEvidence, "extractor")));
        evidence.put("extractorVersion", firstNotBlank(
                extractorVersion,
                JsonPayloads.textField(existingEvidence, "extractorVersion")
        ));
        evidence.put("contentFingerprint", firstNotBlank(
                contentFingerprint,
                JsonPayloads.textField(existingEvidence, "contentFingerprint")
        ));
        return root.toString();
    }

    private InspirationContentStatusVO statusFromItem(TbInspirationChannelItem item) {
        ContentMetadata metadata = metadata(item == null ? "{}" : item.getMetaJson());
        return InspirationContentStatusVO.builder()
                .itemId(item == null ? null : item.getId())
                .jobId(metadata.jobId())
                .contentStatus(displayStatus(metadata, hasReadableContent(item), hasTrustedInlineContent(item)))
                .contentSource(metadata.source())
                .contentQuality(metadata.quality())
                .contentFetchedTime(metadata.fetchedTime())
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

    /**
     * 热点直采只提交归一热点 ID 时，按主来源优先、来源数组顺序回查一个仍可读的渠道事实。
     * 解析出的渠道 ID 只用于服务端读取，不回填到调用方的原始引用。
     */
    private Long resolveChannelItemId(Long hotspotItemId, Long itemId) {
        if (itemId != null) {
            return itemId;
        }
        TbHotspotItem hotspot = hotspotItemMapper.selectById(hotspotItemId);
        if (hotspot == null) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        List<Long> candidates = new ArrayList<>();
        addCandidate(candidates, hotspot.getPrimaryChannelItemId());
        JsonNode sourceIds = JsonPayloads.parseJson(clean(hotspot.getSourceChannelItemIdsJson()));
        if (sourceIds != null && sourceIds.isArray()) {
            for (JsonNode sourceId : sourceIds) {
                if (sourceId != null && sourceId.canConvertToLong()) {
                    addCandidate(candidates, sourceId.asLong());
                }
            }
        }
        for (Long candidate : candidates) {
            if (channelItemMapper.selectHotspotSourceDetail(hotspotItemId, candidate) != null) {
                return candidate;
            }
        }
        throw new BusinessException(Code.RESOURCE_NOT_FOUND);
    }

    private void addCandidate(List<Long> candidates, Long candidate) {
        if (candidate != null && candidate > 0 && !candidates.contains(candidate)) {
            candidates.add(candidate);
        }
    }

    private boolean hasPositiveId(Long value) {
        return value != null && value > 0;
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

    private String displayStatus(ContentMetadata metadata, boolean hasContent, boolean trustedInlineContent) {
        return OriginalContentReadabilityPolicy.userStatus(
                metadata == null ? "" : metadata.status(),
                hasContent,
                trustedInlineContent
        );
    }

    private InspirationContentFetchVO feedFetchResult(InspirationSubscriptionDetailRow row) {
        boolean available = hasReadableFeedContent(row);
        return InspirationContentFetchVO.builder()
                .itemId(row == null ? null : row.getItemId())
                .contentStatus(available
                        ? OriginalContentReadabilityPolicy.USER_STATUS_READY
                        : OriginalContentReadabilityPolicy.USER_STATUS_UNAVAILABLE)
                .existingContent(available)
                .reusedJob(false)
                .retryAfterSeconds(0)
                .build();
    }

    private InspirationContentStatusVO feedStatus(InspirationSubscriptionDetailRow row) {
        boolean available = hasReadableFeedContent(row);
        ContentMetadata metadata = metadata(row == null ? "{}" : row.getMetaJson());
        BigDecimal quality = metadata.quality();
        if (available && (quality == null || quality.signum() == 0)) {
            quality = BigDecimal.ONE;
        }
        LocalDateTime fetchedTime = metadata.fetchedTime();
        if (fetchedTime == null && row != null) {
            fetchedTime = row.getSourceUpdatedTime() == null ? row.getLastSeenTime() : row.getSourceUpdatedTime();
        }
        return InspirationContentStatusVO.builder()
                .itemId(row == null ? null : row.getItemId())
                .contentStatus(InspirationContentFacadePolicy.feedUserStatus(metadata.status(), available))
                .contentSource(feedContentSource(row))
                .contentQuality(quality)
                .contentFetchedTime(fetchedTime)
                .retryAfterSeconds(0)
                .build();
    }

    private InspirationContentStatusVO feedStatus(TbInspirationChannelItem item) {
        boolean available = hasReadableFeedContent(item);
        ContentMetadata metadata = metadata(item == null ? "{}" : item.getMetaJson());
        BigDecimal quality = metadata.quality();
        if (available && (quality == null || quality.signum() == 0)) {
            quality = BigDecimal.ONE;
        }
        LocalDateTime fetchedTime = metadata.fetchedTime();
        if (fetchedTime == null && item != null) {
            fetchedTime = item.getSourceUpdatedTime() == null ? item.getLastSeenTime() : item.getSourceUpdatedTime();
        }
        return InspirationContentStatusVO.builder()
                .itemId(item == null ? null : item.getId())
                .contentStatus(InspirationContentFacadePolicy.feedUserStatus(metadata.status(), available))
                .contentSource(feedContentSource(item))
                .contentQuality(quality)
                .contentFetchedTime(fetchedTime)
                .retryAfterSeconds(0)
                .build();
    }

    private boolean shouldUseFeedContent(Long hotspotItemId, InspirationSubscriptionDetailRow row) {
        if (hotspotItemId == null) {
            return true;
        }
        if (!usesFeedSource(row) || hasReadyPageExtraction(row)) {
            return false;
        }
        return hasHotlistFeedPrimaryContent(row);
    }

    private boolean usesFeedSource(InspirationSubscriptionDetailRow row) {
        return row != null && InspirationContentFacadePolicy.usesFeedContent(
                row.getSourceKind(),
                row.getCollectMode()
        );
    }

    private boolean hasHotlistFeedPrimaryContent(InspirationSubscriptionDetailRow row) {
        return row != null && (
                InspirationContentFacadePolicy.hasFeedBody(
                        row.getContentBody(),
                        row.getContentStorageKey(),
                        row.getTitle(),
                        row.getSummary(),
                        row.getMetaJson()
                ) || hasTrustedInlineContent(row)
        );
    }

    private boolean hasReadyPageExtraction(InspirationSubscriptionDetailRow row) {
        ContentMetadata evidence = metadata(row == null ? "{}" : row.getMetaJson());
        return "ready".equals(evidence.status()) && clean(evidence.source()).startsWith("page-");
    }

    private boolean hasReadableFeedContent(InspirationSubscriptionDetailRow row) {
        return row != null && (
                InspirationContentFacadePolicy.hasFeedText(
                        row.getContentBody(),
                        row.getContentStorageKey(),
                        row.getTitle(),
                        row.getSummary()
                ) || hasTrustedInlineContent(row)
        );
    }

    private boolean hasReadableFeedContent(TbInspirationChannelItem item) {
        return item != null && (
                InspirationContentFacadePolicy.hasFeedText(
                        item.getContentBody(),
                        item.getContentStorageKey(),
                        item.getTitle(),
                        item.getSummary()
                ) || hasTrustedInlineContent(item)
        );
    }

    private String feedContentSource(InspirationSubscriptionDetailRow row) {
        if (row == null) {
            return "";
        }
        return InspirationContentFacadePolicy.feedContentSource(
                InspirationContentFacadePolicy.hasFeedBody(
                        row.getContentBody(),
                        row.getContentStorageKey(),
                        row.getTitle()
                ),
                InspirationContentFacadePolicy.hasFeedSummary(row.getSummary(), row.getTitle()),
                hasTrustedInlineContent(row)
        );
    }

    private String feedContentSource(TbInspirationChannelItem item) {
        if (item == null) {
            return "";
        }
        return InspirationContentFacadePolicy.feedContentSource(
                InspirationContentFacadePolicy.hasFeedBody(
                        item.getContentBody(),
                        item.getContentStorageKey(),
                        item.getTitle()
                ),
                InspirationContentFacadePolicy.hasFeedSummary(item.getSummary(), item.getTitle()),
                hasTrustedInlineContent(item)
        );
    }

    private boolean hasReadableContent(InspirationSubscriptionDetailRow row) {
        return row != null && (
                OriginalContentReadabilityPolicy.hasReadableContent(
                        row.getContentBody(),
                        row.getContentStorageKey(),
                        row.getTitle(),
                        row.getSummary(),
                        row.getAuthor(),
                        row.getMetaJson()
                ) || hasTrustedInlineContent(row)
        );
    }

    private boolean hasReadableContent(TbInspirationChannelItem item) {
        return item != null && (
                OriginalContentReadabilityPolicy.hasReadableContent(
                        item.getContentBody(),
                        item.getContentStorageKey(),
                        item.getTitle(),
                        item.getSummary(),
                        item.getAuthor(),
                        item.getMetaJson()
                ) || hasTrustedInlineContent(item)
        );
    }

    private boolean hasTrustedInlineContent(InspirationSubscriptionDetailRow row) {
        if (row == null) {
            return false;
        }
        String pageUrl = firstNotBlank(row.getCanonicalUrl(), row.getSourceUrl());
        List<InspirationMediaDTO> media = mediaCodec.withEntryPlaybackCandidate(
                mediaCodec.decode(row.getMediaJson(), pageUrl, row.getCoverSourceUrl()),
                row.getInspirationType(),
                pageUrl,
                row.getCoverSourceUrl()
        );
        return OriginalContentReadabilityPolicy.hasReadableMedia(
                        media,
                        row.getCoverSourceUrl(),
                        row.getInspirationType()
                )
                || OriginalContentReadabilityPolicy.hasReadableSocialText(
                        row.getInspirationType(), row.getSummary(), row.getTitle(), row.getAuthor()
                );
    }

    private boolean hasTrustedInlineContent(TbInspirationChannelItem item) {
        return item != null && OriginalContentReadabilityPolicy.hasReadableMedia(
                mediaCodec.decode(item.getMediaJson(), item.getCanonicalUrl(), item.getCoverSourceUrl()),
                item.getCoverSourceUrl(),
                ""
        );
    }

    private void clearContent(TbInspirationChannelItem item) {
        item.setContentFormat("none");
        item.setContentBody("");
        item.setContentStorageKey(null);
        item.setContentSizeBytes(0L);
    }

    private void removeExtractedPageMedia(TbInspirationChannelItem item) {
        if (item == null) {
            return;
        }
        String pageUrl = firstNotBlank(item.getCanonicalUrl(), item.getSourceUrl());
        List<InspirationMediaDTO> retained = mediaCodec.decode(
                        item.getMediaJson(),
                        pageUrl,
                        item.getCoverSourceUrl()
                ).stream()
                .filter(value -> !isExtractedPageMedia(value))
                .toList();
        item.setMediaSchemaVersion(InspirationMediaCodec.SCHEMA_NAME);
        item.setMediaJson(mediaCodec.encode(retained));
    }

    private boolean isExtractedPageMedia(InspirationMediaDTO media) {
        String source = clean(media == null ? "" : media.source())
                .toLowerCase(java.util.Locale.ROOT)
                .replace('-', '_');
        return source.startsWith("page_");
    }

    private boolean isFallbackFeedCover(InspirationMediaDTO media, String coverUrl) {
        return media != null
                && "feed_cover".equals(clean(media.source()))
                && Objects.equals(clean(media.sourceUrl()), clean(coverUrl));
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
        String safeStorageKey = clean(storageKey);
        if (safeStorageKey.isBlank()) {
            return;
        }
        try {
            objectStorageService.deleteTrustedObject(safeStorageKey);
        } catch (Exception ex) {
            log.warn("原文正文对象清理失败，等待保留任务补偿，storageKey={}", safeStorageKey, ex);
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
