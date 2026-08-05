package com.pip.studio.module.inspiration.service.query;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotTextSanitizer;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationMediaDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationSubscriptionDetailRow;
import com.pip.studio.module.inspiration.model.dto.InspirationSubscriptionItemRow;
import com.pip.studio.module.inspiration.model.form.InspirationImageMediaListForm;
import com.pip.studio.module.inspiration.model.form.InspirationSubscriptionListForm;
import com.pip.studio.module.inspiration.model.vo.InspirationImageMediaPageVO;
import com.pip.studio.module.inspiration.model.vo.InspirationImageMediaVO;
import com.pip.studio.module.inspiration.model.vo.InspirationMediaVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSocialAuthorVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSocialContextVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSocialQuoteVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionDetailVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionItemVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionPageVO;
import com.pip.studio.module.inspiration.service.collect.HotspotViewedSourcePriorityService;
import com.pip.studio.module.inspiration.service.content.InspirationContentFacadePolicy;
import com.pip.studio.module.inspiration.service.content.InspirationMediaCodec;
import com.pip.studio.module.inspiration.service.content.MediaMetadataEnrichmentService;
import com.pip.studio.module.inspiration.service.content.MediaPlaybackResolver;
import com.pip.studio.module.inspiration.service.content.OriginalContentReadabilityPolicy;
import com.pip.studio.module.inspiration.service.retention.InspirationExpiredItemMarkerService;
import com.pip.studio.module.material.service.ObjectStorageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * 订阅时间流查询服务。
 */
@Service
@RequiredArgsConstructor
public class InspirationSubscriptionQueryService {

    /**
     * 订阅时间流默认单页条数。
     */
    private static final int DEFAULT_LIMIT = 30;
    /**
     * 订阅时间流单页最大条数。
     */
    private static final int MAX_LIMIT = 100;
    /** 图片媒体工作区默认单页媒体数量。 */
    private static final int DEFAULT_IMAGE_LIMIT = 60;
    /** 图片媒体工作区单页最大媒体数量。 */
    private static final int MAX_IMAGE_LIMIT = 60;
    /** 图片媒体工作区单次响应建议字节上限。 */
    private static final int MAX_IMAGE_RESPONSE_BYTES = 512 * 1024;
    /** 图片分页每次读取的候选条目数。 */
    private static final int IMAGE_CANDIDATE_BATCH_SIZE = 40;
    /** 单次图片分页最多向后扫描的条目批次数。 */
    private static final int MAX_IMAGE_CANDIDATE_BATCHES = 12;
    /**
     * 单篇订阅详情允许读取的最大正文大小，单位字节。
     */
    private static final long MAX_DETAIL_CONTENT_BYTES = 5L * 1024L * 1024L;
    /**
     * 用户可选择的订阅灵感分类。
     */
    private static final Set<String> INSPIRATION_TYPES = Set.of(
            "article",
            "social",
            "image",
            "audio",
            "video"
    );
    /**
     * 订阅游标时间的 SQL 格式。
     */
    private static final DateTimeFormatter SQL_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final TbInspirationChannelItemMapper channelItemMapper;
    private final WorkspaceService workspaceService;
    private final ObjectStorageService objectStorageService;
    private HotspotViewedSourcePriorityService viewedSourcePriorityService;
    private InspirationMediaCodec mediaCodec = new InspirationMediaCodec();
    private MediaPlaybackResolver playbackResolver = new MediaPlaybackResolver();
    private MediaMetadataEnrichmentService mediaMetadataEnrichmentService;
    private InspirationExpiredItemMarkerService expiredItemMarkerService;

    /**
     * 注入正在查看来源的短时提权服务。单元测试直接构造查询服务时允许为空。
     */
    @Autowired(required = false)
    public void setViewedSourcePriorityService(
            HotspotViewedSourcePriorityService viewedSourcePriorityService
    ) {
        this.viewedSourcePriorityService = viewedSourcePriorityService;
    }

    /** 注入统一媒体 v2 编解码器。 */
    @Autowired(required = false)
    public void setMediaCodec(InspirationMediaCodec mediaCodec) {
        if (mediaCodec != null) {
            this.mediaCodec = mediaCodec;
        }
    }

    /** 注入后端唯一媒体播放解析器。 */
    @Autowired(required = false)
    public void setPlaybackResolver(MediaPlaybackResolver playbackResolver) {
        if (playbackResolver != null) {
            this.playbackResolver = playbackResolver;
        }
    }

    /** 注入官方媒体元数据按需补齐服务。 */
    @Autowired(required = false)
    public void setMediaMetadataEnrichmentService(MediaMetadataEnrichmentService service) {
        this.mediaMetadataEnrichmentService = service;
    }

    /** 注入已清理条目的短期过期标记查询。 */
    @Autowired(required = false)
    public void setExpiredItemMarkerService(InspirationExpiredItemMarkerService expiredItemMarkerService) {
        this.expiredItemMarkerService = expiredItemMarkerService;
    }

    /**
     * 查询当前用户所有已订阅频道的混合时间流。
     */
    public InspirationSubscriptionPageVO list(
            WorkspaceRequestContext context,
            InspirationSubscriptionListForm form
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        InspirationSubscriptionListForm safeForm = form == null
                ? new InspirationSubscriptionListForm()
                : form;
        String inspirationType = normalizeType(safeForm.getInspirationType());
        Cursor cursor = parseCursor(safeForm.getCursorFeedTime(), safeForm.getCursorItemId());
        int limit = Math.max(1, Math.min(
                safeForm.getLimit() == null ? DEFAULT_LIMIT : safeForm.getLimit(),
                MAX_LIMIT
        ));
        List<InspirationSubscriptionItemRow> rows = channelItemMapper.listSubscriptionTimeline(
                safeContext.getWorkspaceId(),
                safeContext.getOperatorUserId(),
                safeForm.getChannelId(),
                safeForm.getPlatformId(),
                inspirationType,
                normalizeSearchKeyword(safeForm.getKeyword()),
                cursor.feedTime(),
                cursor.itemId(),
                limit + 1
        );
        boolean hasMore = rows.size() > limit;
        List<InspirationSubscriptionItemRow> pageRows = hasMore
                ? rows.subList(0, limit)
                : rows;
        List<InspirationSubscriptionItemVO> items = pageRows.stream()
                .map(row -> toVO(safeContext, row))
                .toList();
        InspirationSubscriptionItemRow tail = pageRows.isEmpty()
                ? null
                : pageRows.get(pageRows.size() - 1);
        return InspirationSubscriptionPageVO.builder()
                .items(items)
                .hasMore(hasMore)
                .nextCursorFeedTime(tail == null || tail.getFeedTime() == null
                        ? ""
                        : tail.getFeedTime().toString())
                .nextCursorItemId(tail == null ? null : tail.getItemId())
                .build();
    }

    /**
     * 查询单个订阅频道时间流。仅第一页读取会申请一次受限短时调度提权。
     */
    public InspirationSubscriptionPageVO listChannel(
            WorkspaceRequestContext context,
            InspirationSubscriptionListForm form
    ) {
        if (form == null || form.getChannelId() == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        InspirationSubscriptionPageVO page = list(context, form);
        if (isFirstPage(form) && viewedSourcePriorityService != null) {
            viewedSourcePriorityService.prioritize(context, form.getChannelId());
        }
        return page;
    }

    /**
     * 按媒体单元查询图片订阅工作区，游标由 feedTime、itemId 和 mediaKey 共同组成。
     */
    public InspirationImageMediaPageVO listImageMedia(
            WorkspaceRequestContext context,
            InspirationImageMediaListForm form
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        InspirationImageMediaListForm safeForm = form == null
                ? new InspirationImageMediaListForm()
                : form;
        Cursor cursor = parseImageCursor(
                safeForm.getCursorFeedTime(),
                safeForm.getCursorItemId(),
                safeForm.getCursorMediaKey()
        );
        int limit = Math.max(1, Math.min(
                safeForm.getLimit() == null ? DEFAULT_IMAGE_LIMIT : safeForm.getLimit(),
                MAX_IMAGE_LIMIT
        ));
        List<InspirationImageMediaVO> collected = new ArrayList<>();
        int responseBytes = 0;

        if (cursor.itemId() != null) {
            InspirationSubscriptionDetailRow cursorRow = channelItemMapper.selectReadableSubscriptionDetail(
                    safeContext.getWorkspaceId(),
                    safeContext.getOperatorUserId(),
                    cursor.itemId()
            );
            if (cursorRow != null && cursor.feedTime().equals(cursorRow.getFeedTime())) {
                for (InspirationImageMediaVO unit : imageMediaUnits(
                        safeContext,
                        toItemRow(cursorRow),
                        cursor.mediaKey()
                )) {
                    int unitBytes = estimateBytes(unit);
                    if (!collected.isEmpty() && responseBytes + unitBytes > MAX_IMAGE_RESPONSE_BYTES) {
                        return imagePage(collected, true);
                    }
                    collected.add(unit);
                    responseBytes += unitBytes;
                    if (collected.size() > limit) {
                        return imagePage(collected.subList(0, limit), true);
                    }
                }
            }
        }

        LocalDateTime candidateCursorTime = cursor.feedTime();
        Long candidateCursorItemId = cursor.itemId();
        boolean exhausted = false;
        for (int batch = 0; batch < MAX_IMAGE_CANDIDATE_BATCHES && collected.size() <= limit; batch++) {
            List<InspirationSubscriptionItemRow> rows = channelItemMapper.listSubscriptionTimeline(
                    safeContext.getWorkspaceId(),
                    safeContext.getOperatorUserId(),
                    safeForm.getChannelId(),
                    safeForm.getPlatformId(),
                    "image",
                    normalizeSearchKeyword(safeForm.getKeyword()),
                    candidateCursorTime,
                    candidateCursorItemId,
                    IMAGE_CANDIDATE_BATCH_SIZE
            );
            if (rows.isEmpty()) {
                exhausted = true;
                break;
            }
            for (InspirationSubscriptionItemRow row : rows) {
                for (InspirationImageMediaVO unit : imageMediaUnits(safeContext, row, "")) {
                    int unitBytes = estimateBytes(unit);
                    if (!collected.isEmpty() && responseBytes + unitBytes > MAX_IMAGE_RESPONSE_BYTES) {
                        return imagePage(collected, true);
                    }
                    collected.add(unit);
                    responseBytes += unitBytes;
                    if (collected.size() > limit) {
                        return imagePage(collected.subList(0, limit), true);
                    }
                }
            }
            InspirationSubscriptionItemRow tail = rows.get(rows.size() - 1);
            candidateCursorTime = tail.getFeedTime();
            candidateCursorItemId = tail.getItemId();
            if (rows.size() < IMAGE_CANDIDATE_BATCH_SIZE) {
                exhausted = true;
                break;
            }
        }
        return imagePage(
                collected,
                !exhausted,
                candidateCursorTime,
                candidateCursorItemId
        );
    }

    /**
     * 查询系统订阅目录频道最近内容，供用户订阅前确认展示类型。
     */
    public List<InspirationSubscriptionItemVO> previewChannel(
            WorkspaceRequestContext context,
            Long channelId,
            Integer limit
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        if (channelId == null || channelId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        int safeLimit = Math.max(1, Math.min(limit == null ? 6 : limit, 12));
        return channelItemMapper.listDiscoveryChannelPreview(channelId, safeLimit).stream()
                .map(row -> toVO(safeContext, row))
                .toList();
    }

    /**
     * 按条目 ID 查询订阅阅读详情，不让列表查询携带大正文。
     *
     * @param context Workspace 请求上下文
     * @param itemId  渠道条目 ID
     * @return 当前用户可阅读的订阅或公开推荐详情
     */
    public InspirationSubscriptionDetailVO detail(
            WorkspaceRequestContext context,
            Long itemId
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        if (itemId == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        InspirationSubscriptionDetailRow row = channelItemMapper.selectReadableSubscriptionDetail(
                safeContext.getWorkspaceId(),
                safeContext.getOperatorUserId(),
                itemId
        );
        if (row == null) {
            if (expiredItemMarkerService != null && expiredItemMarkerService.isExpired(itemId)) {
                return expiredDetail(itemId);
            }
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        return detail(safeContext, row, false);
    }

    /**
     * 查询归一化热点下的单个公开来源，复用订阅阅读详情模型。
     */
    public InspirationSubscriptionDetailVO hotspotSourceDetail(
            WorkspaceRequestContext context,
            Long hotspotItemId,
            Long itemId
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        if (hotspotItemId == null || itemId == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        InspirationSubscriptionDetailRow row = channelItemMapper.selectHotspotSourceDetail(hotspotItemId, itemId);
        if (row == null) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        return detail(safeContext, row, true);
    }

    private InspirationSubscriptionDetailVO detail(
            WorkspaceRequestContext safeContext,
            InspirationSubscriptionDetailRow row,
            boolean hotspotSource
    ) {
        boolean feedSource = usesFeedContent(row);
        boolean readyPageExtraction = hotspotSource && hasReadyPageExtraction(row);
        String storedContentBody = contentBody(
                safeContext,
                row,
                hotspotSource
        );
        String pageUrl = firstNotBlank(row.getCanonicalUrl(), row.getSourceUrl());
        String coverUrl = mediaUrl(safeContext, row);
        List<InspirationMediaDTO> mediaFacts = enrichMedia(mediaCodec.withEntryPlaybackCandidate(mediaCodec.decode(
                row.getMediaJson(),
                pageUrl,
                coverUrl
        ), row.getInspirationType(), pageUrl, coverUrl));
        boolean feedContent = !hotspotSource || feedSource
                && !readyPageExtraction
                && hasHotlistFeedPrimaryContent(row, storedContentBody, mediaFacts, coverUrl);
        ResolvedDetailContent resolvedContent = feedContent
                ? resolveFeedContent(row, storedContentBody, mediaFacts, coverUrl)
                : resolveExtractedContent(row, storedContentBody, mediaFacts, coverUrl);
        return InspirationSubscriptionDetailVO.builder()
                .itemId(row.getItemId())
                .channelId(row.getChannelId())
                .channelKey(clean(row.getChannelKey()))
                .channelName(clean(row.getChannelName()))
                .inspirationType(clean(row.getInspirationType()))
                .platformKey(clean(row.getPlatformKey()))
                .platformName(clean(row.getPlatformName()))
                .platformLogoSourceUrl(platformLogoUrl(
                        row.getPlatformLogoSourceUrl(),
                        row.getPlatformLogoStorageKey()
                ))
                .platformLogoStorageKey(clean(row.getPlatformLogoStorageKey()))
                .title(clean(row.getTitle()))
                .summary(clean(row.getSummary()))
                .contentFormat(resolvedContent.format())
                .contentBody(resolvedContent.body())
                .contentSizeBytes((long) resolvedContent.body().getBytes(StandardCharsets.UTF_8).length)
                .contentStatus(resolvedContent.evidence().status())
                .contentSource(resolvedContent.evidence().source())
                .contentQuality(resolvedContent.evidence().quality())
                .contentFetchedTime(resolvedContent.evidence().fetchedTime())
                .author(clean(row.getAuthor()))
                .contentLanguage(clean(row.getContentLanguage()))
                .sourceUrl(clean(row.getSourceUrl()))
                .canonicalUrl(clean(row.getCanonicalUrl()))
                .coverSourceUrl(coverUrl)
                .coverStorageKey(clean(row.getCoverStorageKey()))
                .media(playbackResolver.resolveAll(mediaFacts))
                .socialContext(socialContext(row, mediaFacts))
                .industryJson(cleanJson(row.getIndustryJson(), "[]"))
                .heatAvailable(Boolean.TRUE.equals(row.getHeatAvailable()))
                .rawHeatText(clean(row.getRawHeatText()))
                .rawHeatValue(row.getRawHeatValue())
                .metricJson(cleanJson(row.getMetricJson(), "{}"))
                .publishedTime(row.getPublishedTime())
                .sourceUpdatedTime(row.getSourceUpdatedTime())
                .publishedTimeReliable(Boolean.TRUE.equals(row.getPublishedTimeReliable()))
                .feedTime(row.getFeedTime())
                .lastSeenTime(row.getLastSeenTime())
                .unread(Boolean.TRUE.equals(row.getUnread()))
                .build();
    }

    private ResolvedDetailContent resolveFeedContent(
            InspirationSubscriptionDetailRow row,
            String storedContentBody,
            List<InspirationMediaDTO> mediaFacts,
            String coverUrl
    ) {
        boolean bodyAvailable = InspirationContentFacadePolicy.hasFeedBody(
                storedContentBody,
                row.getContentStorageKey(),
                row.getTitle(),
                row.getSummary(),
                row.getMetaJson()
        );
        boolean summaryAvailable = !bodyAvailable
                && InspirationContentFacadePolicy.hasFeedSummary(row.getSummary(), row.getTitle());
        boolean mediaAvailable = OriginalContentReadabilityPolicy.hasReadableMedia(
                mediaFacts,
                coverUrl,
                row.getInspirationType()
        );
        String body = bodyAvailable
                ? storedContentBody
                : summaryAvailable ? clean(row.getSummary()) : "";
        String format = bodyAvailable
                ? normalizedContentFormat(row.getContentFormat(), true)
                : summaryAvailable ? "text" : "none";
        return new ResolvedDetailContent(
                body,
                format,
                feedContentEvidence(row, bodyAvailable, summaryAvailable, mediaAvailable)
        );
    }

    private ResolvedDetailContent resolveExtractedContent(
            InspirationSubscriptionDetailRow row,
            String storedContentBody,
            List<InspirationMediaDTO> mediaFacts,
            String coverUrl
    ) {
        boolean bodyAvailable = OriginalContentReadabilityPolicy.hasReadableBody(
                storedContentBody,
                row.getTitle(),
                row.getSummary(),
                row.getAuthor(),
                row.getMetaJson()
        );
        boolean mediaAvailable = OriginalContentReadabilityPolicy.hasReadableMedia(
                mediaFacts,
                coverUrl,
                row.getInspirationType()
        );
        boolean socialTextAvailable = OriginalContentReadabilityPolicy.hasReadableSocialText(
                row.getInspirationType(),
                row.getSummary(),
                row.getTitle(),
                row.getAuthor()
        );
        boolean trustedInlineContent = mediaAvailable || socialTextAvailable;
        boolean readable = bodyAvailable || trustedInlineContent;
        String contentBody = bodyAvailable
                ? storedContentBody
                : socialTextAvailable ? clean(row.getSummary()) : "";
        String contentFormat = bodyAvailable
                ? normalizedContentFormat(row.getContentFormat(), true)
                : socialTextAvailable ? "text" : "none";
        return new ResolvedDetailContent(
                contentBody,
                contentFormat,
                extractedContentEvidence(
                        row,
                        bodyAvailable,
                        mediaAvailable,
                        socialTextAvailable,
                        readable,
                        trustedInlineContent
                )
        );
    }

    private InspirationSubscriptionDetailVO expiredDetail(Long itemId) {
        return InspirationSubscriptionDetailVO.builder()
                .itemId(itemId)
                .channelName("")
                .inspirationType("article")
                .title("内容已过期")
                .summary("这条内容已超过最近 7 天保留窗口。")
                .contentFormat("none")
                .contentBody("")
                .contentSizeBytes(0L)
                .contentStatus(OriginalContentReadabilityPolicy.USER_STATUS_UNAVAILABLE)
                .contentSource("")
                .media(List.of())
                .industryJson("[]")
                .metricJson("{}")
                .unread(false)
                .build();
    }

    /**
     * 按稳定 mediaKey 返回当前运行时播放能力。
     */
    public InspirationMediaVO playback(
            WorkspaceRequestContext context,
            Long itemId,
            String mediaKey
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        if (itemId == null || clean(mediaKey).isBlank()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        InspirationSubscriptionDetailRow row = channelItemMapper.selectReadableSubscriptionDetail(
                safeContext.getWorkspaceId(),
                safeContext.getOperatorUserId(),
                itemId
        );
        if (row == null) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        String pageUrl = firstNotBlank(row.getCanonicalUrl(), row.getSourceUrl());
        String coverUrl = mediaUrl(safeContext, row);
        return playbackResolver.resolveAll(enrichMedia(mediaCodec.withEntryPlaybackCandidate(mediaCodec.decode(
                        row.getMediaJson(),
                        pageUrl,
                        coverUrl
                ), row.getInspirationType(), pageUrl, coverUrl))).stream()
                .filter(media -> clean(mediaKey).equals(media.getMediaKey()))
                .findFirst()
                .orElseThrow(() -> new BusinessException(Code.RESOURCE_NOT_FOUND));
    }

    private List<InspirationMediaDTO> enrichMedia(List<InspirationMediaDTO> media) {
        return mediaMetadataEnrichmentService == null
                ? media
                : mediaMetadataEnrichmentService.enrich(media);
    }

    private InspirationSubscriptionItemVO toVO(
            WorkspaceRequestContext context,
            InspirationSubscriptionItemRow row
    ) {
        String pageUrl = firstNotBlank(row.getCanonicalUrl(), row.getSourceUrl());
        String coverUrl = mediaUrl(context, row);
        List<InspirationMediaDTO> persistedMediaFacts = mediaCodec.decode(
                row.getMediaJson(),
                pageUrl,
                coverUrl
        );
        List<InspirationMediaDTO> displayMediaFacts = mediaCodec.withEntryPlaybackCandidate(
                persistedMediaFacts,
                row.getInspirationType(),
                pageUrl,
                coverUrl
        );
        boolean mediaAvailable = OriginalContentReadabilityPolicy.hasReadableMedia(
                displayMediaFacts,
                coverUrl,
                row.getInspirationType()
        );
        boolean summaryAvailable = HotspotTextSanitizer.hasMeaningfulText(row.getSummary(), row.getTitle());
        boolean feedContentAvailable = Boolean.TRUE.equals(row.getContentAvailable())
                || summaryAvailable
                || mediaAvailable;
        List<InspirationMediaVO> mediaPreview = playbackResolver.resolveAll(
                mediaCodec.preview(displayMediaFacts, row.getInspirationType())
        );
        return InspirationSubscriptionItemVO.builder()
                .itemId(row.getItemId())
                .channelId(row.getChannelId())
                .channelKey(clean(row.getChannelKey()))
                .channelName(clean(row.getChannelName()))
                .inspirationType(clean(row.getInspirationType()))
                .platformKey(clean(row.getPlatformKey()))
                .platformName(clean(row.getPlatformName()))
                .platformLogoSourceUrl(platformLogoUrl(
                        row.getPlatformLogoSourceUrl(),
                        row.getPlatformLogoStorageKey()
                ))
                .platformLogoStorageKey(clean(row.getPlatformLogoStorageKey()))
                .title(clean(row.getTitle()))
                .summary(clean(row.getSummary()))
                .author(clean(row.getAuthor()))
                .contentLanguage(clean(row.getContentLanguage()))
                .sourceUrl(clean(row.getSourceUrl()))
                .canonicalUrl(clean(row.getCanonicalUrl()))
                .coverSourceUrl(coverUrl)
                .coverStorageKey(clean(row.getCoverStorageKey()))
                .mediaPreview(mediaPreview)
                .mediaCount(persistedMediaFacts.size())
                .hasMoreMedia(persistedMediaFacts.size() > mediaPreview.size())
                .contentStatus(feedContentStatus(row.getMetaJson(), feedContentAvailable))
                .industryJson(cleanJson(row.getIndustryJson(), "[]"))
                .heatAvailable(Boolean.TRUE.equals(row.getHeatAvailable()))
                .rawHeatText(clean(row.getRawHeatText()))
                .rawHeatValue(row.getRawHeatValue())
                .metricJson(cleanJson(row.getMetricJson(), "{}"))
                .publishedTime(row.getPublishedTime())
                .sourceUpdatedTime(row.getSourceUpdatedTime())
                .publishedTimeReliable(Boolean.TRUE.equals(row.getPublishedTimeReliable()))
                .feedTime(row.getFeedTime())
                .lastSeenTime(row.getLastSeenTime())
                .unread(Boolean.TRUE.equals(row.getUnread()))
                .build();
    }

    InspirationSubscriptionItemVO toPreviewVO(
            WorkspaceRequestContext context,
            InspirationSubscriptionItemRow row
    ) {
        return toVO(context, row);
    }

    private String mediaUrl(WorkspaceRequestContext context, InspirationSubscriptionItemRow row) {
        String storageKey = clean(row.getCoverStorageKey());
        if (storageKey.isBlank()) {
            return clean(row.getCoverSourceUrl());
        }
        if (row.getItemWorkspaceId() != null) {
            if (!row.getItemWorkspaceId().equals(context.getWorkspaceId())) {
                throw new BusinessException(Code.ACCESS_DENIED);
            }
            return objectStorageService.previewUrl(context.getWorkspaceId(), storageKey);
        }
        return objectStorageService.resolvePublicUrl(storageKey);
    }

    private String mediaUrl(WorkspaceRequestContext context, InspirationSubscriptionDetailRow row) {
        String storageKey = clean(row.getCoverStorageKey());
        if (storageKey.isBlank()) {
            return clean(row.getCoverSourceUrl());
        }
        if (row.getItemWorkspaceId() != null) {
            if (!row.getItemWorkspaceId().equals(context.getWorkspaceId())) {
                throw new BusinessException(Code.ACCESS_DENIED);
            }
            return objectStorageService.previewUrl(context.getWorkspaceId(), storageKey);
        }
        return objectStorageService.resolvePublicUrl(storageKey);
    }

    private String platformLogoUrl(String sourceUrl, String storageKey) {
        String safeStorageKey = clean(storageKey);
        if (!safeStorageKey.isBlank()) {
            return objectStorageService.resolvePublicUrl(safeStorageKey);
        }
        return clean(sourceUrl);
    }

    private String contentBody(
            WorkspaceRequestContext context,
            InspirationSubscriptionDetailRow row,
            boolean hotspotOriginalBodyOnly
    ) {
        String body = row.getContentBody() == null ? "" : row.getContentBody();
        String storageKey = clean(row.getContentStorageKey());
        if (!storageKey.isBlank()) {
            body = row.getItemWorkspaceId() == null
                    ? objectStorageService.readTrustedUtf8Text(storageKey, MAX_DETAIL_CONTENT_BYTES)
                    : objectStorageService.readUtf8Text(context.getWorkspaceId(), storageKey, MAX_DETAIL_CONTENT_BYTES);
        }
        if (row.getItemWorkspaceId() != null) {
            body = objectStorageService.resolvePublicReferences(context.getWorkspaceId(), body);
        }
        if (hotspotOriginalBodyOnly) {
            return HotspotTextSanitizer.sanitizeOriginalBody(
                    body,
                    row.getContentFormat(),
                    firstNotBlank(row.getCanonicalUrl(), row.getSourceUrl()),
                    row.getTitle(),
                    row.getSummary(),
                    row.getAuthor(),
                    row.getCoverSourceUrl()
            ).body();
        }
        if ("html".equals(clean(row.getContentFormat()))) {
            return HotspotTextSanitizer.sanitizeContent(
                    body,
                    "html",
                    firstNotBlank(row.getCanonicalUrl(), row.getSourceUrl())
            ).body();
        }
        return body;
    }

    private List<InspirationImageMediaVO> imageMediaUnits(
            WorkspaceRequestContext context,
            InspirationSubscriptionItemRow row,
            String afterMediaKey
    ) {
        List<InspirationMediaDTO> images = mediaCodec.decode(
                        row.getMediaJson(),
                        firstNotBlank(row.getCanonicalUrl(), row.getSourceUrl()),
                        row.getCoverSourceUrl()
                ).stream()
                .filter(media -> "image".equals(media.type()))
                .sorted(Comparator.comparing(InspirationMediaDTO::mediaKey))
                .toList();
        List<InspirationImageMediaVO> result = new ArrayList<>();
        for (int index = 0; index < images.size(); index++) {
            InspirationMediaDTO media = images.get(index);
            if (!clean(afterMediaKey).isBlank() && media.mediaKey().compareTo(afterMediaKey) <= 0) {
                continue;
            }
            result.add(InspirationImageMediaVO.builder()
                    .itemId(row.getItemId())
                    .channelId(row.getChannelId())
                    .channelKey(clean(row.getChannelKey()))
                    .channelName(clean(row.getChannelName()))
                    .platformKey(clean(row.getPlatformKey()))
                    .platformName(clean(row.getPlatformName()))
                    .platformLogoSourceUrl(platformLogoUrl(
                            row.getPlatformLogoSourceUrl(),
                            row.getPlatformLogoStorageKey()
                    ))
                    .title(clean(row.getTitle()))
                    .summary(clean(row.getSummary()))
                    .author(clean(row.getAuthor()))
                    .sourceUrl(clean(row.getSourceUrl()))
                    .canonicalUrl(clean(row.getCanonicalUrl()))
                    .publishedTime(row.getPublishedTime())
                    .feedTime(row.getFeedTime())
                    .unread(Boolean.TRUE.equals(row.getUnread()))
                    .sameItemMediaCount(images.size())
                    .mediaPosition(index + 1)
                    .media(playbackResolver.resolve(media))
                    .build());
        }
        return result;
    }

    private InspirationImageMediaPageVO imagePage(List<InspirationImageMediaVO> items, boolean hasMore) {
        return imagePage(items, hasMore, null, null);
    }

    private InspirationImageMediaPageVO imagePage(
            List<InspirationImageMediaVO> items,
            boolean hasMore,
            LocalDateTime scannedFeedTime,
            Long scannedItemId
    ) {
        List<InspirationImageMediaVO> safeItems = items == null ? List.of() : List.copyOf(items);
        InspirationImageMediaVO tail = safeItems.isEmpty() ? null : safeItems.get(safeItems.size() - 1);
        boolean continueAfterScannedItems = hasMore && scannedFeedTime != null && scannedItemId != null;
        return InspirationImageMediaPageVO.builder()
                .items(safeItems)
                .nextCursorFeedTime(continueAfterScannedItems
                        ? scannedFeedTime.toString()
                        : tail == null || tail.getFeedTime() == null ? "" : tail.getFeedTime().toString())
                .nextCursorItemId(continueAfterScannedItems
                        ? scannedItemId
                        : tail == null ? null : tail.getItemId())
                .nextCursorMediaKey(continueAfterScannedItems
                        ? ""
                        : tail == null || tail.getMedia() == null ? "" : clean(tail.getMedia().getMediaKey()))
                .hasMore(hasMore)
                .build();
    }

    private int estimateBytes(InspirationImageMediaVO value) {
        if (value == null) {
            return 0;
        }
        return JsonPayloads.toJsonString(value).getBytes(StandardCharsets.UTF_8).length;
    }

    private InspirationSubscriptionItemRow toItemRow(InspirationSubscriptionDetailRow detail) {
        InspirationSubscriptionItemRow row = new InspirationSubscriptionItemRow();
        row.setItemId(detail.getItemId());
        row.setItemWorkspaceId(detail.getItemWorkspaceId());
        row.setChannelId(detail.getChannelId());
        row.setChannelKey(detail.getChannelKey());
        row.setChannelName(detail.getChannelName());
        row.setInspirationType(detail.getInspirationType());
        row.setPlatformKey(detail.getPlatformKey());
        row.setPlatformName(detail.getPlatformName());
        row.setPlatformLogoSourceUrl(detail.getPlatformLogoSourceUrl());
        row.setPlatformLogoStorageKey(detail.getPlatformLogoStorageKey());
        row.setTitle(detail.getTitle());
        row.setSummary(detail.getSummary());
        row.setContentSizeBytes(detail.getContentSizeBytes());
        boolean textAvailable = InspirationContentFacadePolicy.hasFeedText(
                detail.getContentBody(),
                detail.getContentStorageKey(),
                detail.getTitle(),
                detail.getSummary()
        );
        String pageUrl = firstNotBlank(detail.getCanonicalUrl(), detail.getSourceUrl());
        String coverUrl = detail.getCoverSourceUrl();
        List<InspirationMediaDTO> mediaFacts = mediaCodec.withEntryPlaybackCandidate(
                mediaCodec.decode(detail.getMediaJson(), pageUrl, coverUrl),
                detail.getInspirationType(),
                pageUrl,
                coverUrl
        );
        row.setContentAvailable(textAvailable || OriginalContentReadabilityPolicy.hasReadableMedia(
                mediaFacts,
                coverUrl,
                detail.getInspirationType()
        ));
        row.setAuthor(detail.getAuthor());
        row.setContentLanguage(detail.getContentLanguage());
        row.setSourceUrl(detail.getSourceUrl());
        row.setCanonicalUrl(detail.getCanonicalUrl());
        row.setCoverSourceUrl(detail.getCoverSourceUrl());
        row.setCoverStorageKey(detail.getCoverStorageKey());
        row.setMediaJson(detail.getMediaJson());
        row.setMetaJson(detail.getMetaJson());
        row.setIndustryJson(detail.getIndustryJson());
        row.setHeatAvailable(detail.getHeatAvailable());
        row.setRawHeatText(detail.getRawHeatText());
        row.setRawHeatValue(detail.getRawHeatValue());
        row.setMetricJson(detail.getMetricJson());
        row.setPublishedTime(detail.getPublishedTime());
        row.setSourceUpdatedTime(detail.getSourceUpdatedTime());
        row.setPublishedTimeReliable(detail.getPublishedTimeReliable());
        row.setFeedTime(detail.getFeedTime());
        row.setLastSeenTime(detail.getLastSeenTime());
        row.setUnread(detail.getUnread());
        return row;
    }

    private ContentEvidence feedContentEvidence(
            InspirationSubscriptionDetailRow row,
            boolean bodyAvailable,
            boolean summaryAvailable,
            boolean mediaAvailable
    ) {
        boolean readable = bodyAvailable || summaryAvailable || mediaAvailable;
        String source = InspirationContentFacadePolicy.feedContentSource(
                bodyAvailable,
                summaryAvailable,
                mediaAvailable
        );
        LocalDateTime fetchedTime = row.getSourceUpdatedTime() == null
                ? row.getLastSeenTime()
                : row.getSourceUpdatedTime();
        return new ContentEvidence(
                feedContentStatus(row.getMetaJson(), readable),
                source,
                readable ? BigDecimal.ONE : BigDecimal.ZERO,
                fetchedTime
        );
    }

    private ContentEvidence extractedContentEvidence(
            InspirationSubscriptionDetailRow row,
            boolean bodyAvailable,
            boolean mediaAvailable,
            boolean socialTextAvailable,
            boolean readable,
            boolean trustedInlineContent
    ) {
        JsonNode evidence = contentEvidenceNode(row.getMetaJson());
        boolean summaryAvailable = HotspotTextSanitizer.hasMeaningfulText(row.getSummary(), row.getTitle());
        String source = clean(JsonPayloads.textField(evidence, "source"));
        if (bodyAvailable && (source.isBlank() || "feed-summary".equals(source))) {
            source = "feed-content";
        } else if (!bodyAvailable && source.isBlank() && mediaAvailable) {
            source = "feed-media";
        } else if (!bodyAvailable && source.isBlank() && socialTextAvailable) {
            source = "feed-summary";
        } else if (!bodyAvailable && source.isBlank() && summaryAvailable) {
            source = "feed-summary";
        }
        String status = extractedContentStatus(row.getMetaJson(), readable, trustedInlineContent);
        BigDecimal quality = decimal(evidence == null ? null : evidence.get("quality"));
        if (quality == null || readable && quality.signum() == 0) {
            quality = readable ? BigDecimal.ONE : BigDecimal.ZERO;
        }
        LocalDateTime fetchedTime = parseDateTime(JsonPayloads.textField(evidence, "fetchedTime"));
        if (fetchedTime == null) {
            fetchedTime = row.getSourceUpdatedTime() == null ? row.getLastSeenTime() : row.getSourceUpdatedTime();
        }
        return new ContentEvidence(status, source, quality, fetchedTime);
    }

    private String feedContentStatus(String metaJson, boolean hasContent) {
        String status = clean(JsonPayloads.textField(contentEvidenceNode(metaJson), "status"));
        return InspirationContentFacadePolicy.feedUserStatus(status, hasContent);
    }

    private String extractedContentStatus(String metaJson, boolean hasContent, boolean trustedInlineContent) {
        String status = clean(JsonPayloads.textField(contentEvidenceNode(metaJson), "status"));
        return OriginalContentReadabilityPolicy.userStatus(status, hasContent, trustedInlineContent);
    }

    private boolean usesFeedContent(InspirationSubscriptionDetailRow row) {
        return row != null && InspirationContentFacadePolicy.usesFeedContent(
                row.getSourceKind(),
                row.getCollectMode()
        );
    }

    private boolean hasHotlistFeedPrimaryContent(
            InspirationSubscriptionDetailRow row,
            String storedContentBody,
            List<InspirationMediaDTO> mediaFacts,
            String coverUrl
    ) {
        return InspirationContentFacadePolicy.hasFeedBody(
                storedContentBody,
                row.getContentStorageKey(),
                row.getTitle()
        ) || OriginalContentReadabilityPolicy.hasReadableMedia(
                mediaFacts,
                coverUrl,
                row.getInspirationType()
        ) || OriginalContentReadabilityPolicy.hasReadableSocialText(
                row.getInspirationType(),
                row.getSummary(),
                row.getTitle(),
                row.getAuthor()
        );
    }

    private boolean hasReadyPageExtraction(InspirationSubscriptionDetailRow row) {
        JsonNode evidence = contentEvidenceNode(row == null ? "{}" : row.getMetaJson());
        return "ready".equals(clean(JsonPayloads.textField(evidence, "status")))
                && clean(JsonPayloads.textField(evidence, "source")).startsWith("page-");
    }

    private String normalizedContentFormat(String contentFormat, boolean hasBody) {
        String value = clean(contentFormat).toLowerCase();
        if (List.of("html", "markdown", "text").contains(value)) {
            return value;
        }
        return hasBody ? "text" : "none";
    }

    private JsonNode contentEvidenceNode(String metaJson) {
        JsonNode root = JsonPayloads.parseJson(cleanJson(metaJson, "{}"));
        return root == null || !root.isObject() ? null : root.path("contentEvidence");
    }

    private InspirationSocialContextVO socialContext(
            InspirationSubscriptionDetailRow row,
            List<InspirationMediaDTO> mediaFacts
    ) {
        JsonNode root = JsonPayloads.parseJson(cleanJson(row.getMetaJson(), "{}"));
        JsonNode context = root == null ? null : root.path("socialContext");
        if (!"social".equals(clean(row.getInspirationType()))
                && (context == null || context.isMissingNode() || context.isNull())) {
            return null;
        }
        JsonNode author = context == null ? null : context.path("author");
        InspirationSocialAuthorVO authorVO = InspirationSocialAuthorVO.builder()
                .name(firstNotBlank(JsonPayloads.textField(author, "name"), row.getAuthor(), row.getPlatformName(), row.getChannelName()))
                .handle(clean(JsonPayloads.textField(author, "handle")))
                .avatarUrl(firstNotBlank(JsonPayloads.textField(author, "avatarUrl"), platformLogoUrl(
                        row.getPlatformLogoSourceUrl(),
                        row.getPlatformLogoStorageKey()
                )))
                .verified(author != null && author.path("verified").asBoolean(false))
                .build();
        String relationType = clean(JsonPayloads.textField(context, "relationType"));
        if (!Set.of("original", "reply", "repost", "quote").contains(relationType)) {
            relationType = "original";
        }
        return InspirationSocialContextVO.builder()
                .author(authorVO)
                .relationType(relationType)
                .replyToSourceId(clean(JsonPayloads.textField(context, "replyToSourceId")))
                .repostSourceId(clean(JsonPayloads.textField(context, "repostSourceId")))
                .sourcePostId(clean(JsonPayloads.textField(context, "sourcePostId")))
                .sourceThreadId(clean(JsonPayloads.textField(context, "sourceThreadId")))
                .quotedPost(quotedPost(context == null ? null : context.path("quotedPost"), mediaFacts))
                .build();
    }

    private InspirationSocialQuoteVO quotedPost(JsonNode quoted, List<InspirationMediaDTO> fallbackMedia) {
        if (quoted == null || quoted.isMissingNode() || quoted.isNull() || !quoted.isObject()) {
            return null;
        }
        JsonNode author = quoted.path("author");
        List<InspirationMediaVO> media = quoted.path("media").isArray()
                ? playbackResolver.resolveAll(mediaCodec.decode(quoted.path("media").toString(), "", ""))
                : playbackResolver.resolveAll(fallbackMedia == null ? List.of() : fallbackMedia.stream().limit(4).toList());
        return InspirationSocialQuoteVO.builder()
                .sourcePostId(clean(JsonPayloads.textField(quoted, "sourcePostId")))
                .author(InspirationSocialAuthorVO.builder()
                        .name(clean(JsonPayloads.textField(author, "name")))
                        .handle(clean(JsonPayloads.textField(author, "handle")))
                        .avatarUrl(clean(JsonPayloads.textField(author, "avatarUrl")))
                        .verified(author.path("verified").asBoolean(false))
                        .build())
                .body(clean(JsonPayloads.textField(quoted, "body")))
                .media(media)
                .build();
    }

    private BigDecimal decimal(JsonNode value) {
        if (value == null || value.isMissingNode() || value.isNull()) {
            return null;
        }
        try {
            return value.isNumber() ? value.decimalValue() : new BigDecimal(value.asText());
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

    private Cursor parseCursor(String feedTime, Long itemId) {
        String text = clean(feedTime);
        if (text.isBlank() && itemId == null) {
            return new Cursor(null, null);
        }
        if (text.isBlank() || itemId == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        try {
            return new Cursor(LocalDateTime.parse(text), itemId);
        } catch (Exception ignored) {
            try {
                return new Cursor(OffsetDateTime.parse(text).toLocalDateTime(), itemId);
            } catch (Exception ignoredAgain) {
                try {
                    return new Cursor(LocalDateTime.parse(text, SQL_TIME), itemId);
                } catch (Exception ex) {
                    throw new BusinessException(Code.PARAM_VERIFY_FAILED);
                }
            }
        }
    }

    private Cursor parseImageCursor(String feedTime, Long itemId, String mediaKey) {
        Cursor cursor = parseCursor(feedTime, itemId);
        if (cursor.itemId() == null && clean(mediaKey).isBlank()) {
            return cursor;
        }
        if (cursor.itemId() == null || clean(mediaKey).isBlank()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return new Cursor(cursor.feedTime(), cursor.itemId(), clean(mediaKey));
    }

    private boolean isFirstPage(InspirationSubscriptionListForm form) {
        return form != null
                && clean(form.getCursorFeedTime()).isBlank()
                && form.getCursorItemId() == null;
    }

    private String normalizeType(String value) {
        String type = clean(value);
        if (type.isBlank()) {
            return "";
        }
        if (!INSPIRATION_TYPES.contains(type)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return type;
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

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    /** 统一订阅搜索关键词的兼容字符、全角半角和连续空白。 */
    private String normalizeSearchKeyword(String keyword) {
        String normalized = Normalizer.normalize(clean(keyword), Normalizer.Form.NFKC);
        return normalized.replaceAll("\\s+", " ").trim();
    }

    private String cleanJson(String value, String fallback) {
        String text = clean(value);
        return text.isBlank() ? fallback : text;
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

    private record Cursor(LocalDateTime feedTime, Long itemId, String mediaKey) {

        private Cursor(LocalDateTime feedTime, Long itemId) {
            this(feedTime, itemId, "");
        }
    }

    private record ContentEvidence(
            String status,
            String source,
            BigDecimal quality,
            LocalDateTime fetchedTime
    ) {
    }

    private record ResolvedDetailContent(
            String body,
            String format,
            ContentEvidence evidence
    ) {
    }
}
