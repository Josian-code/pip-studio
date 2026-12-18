package com.pip.studio.module.inspiration.service.content;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreativeSourceScopeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.jsoup.Jsoup;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 读取 Feed 内容及创作引用，校验当前成员的来源访问权限。
 */
@Service
@RequiredArgsConstructor
public class OriginalContentFetchService {

    /** 创作读取已有原文的字节/字符硬上限，不启动新的原文抓取。 */
    private static final int CREATION_BODY_LIMIT = 1_000_000;
    private final TbInspirationChannelItemMapper channelItemMapper;
    private final TbHotspotItemMapper hotspotItemMapper;
    private final WorkspaceService workspaceService;
    private final InspirationMediaCodec mediaCodec;
    private final ObjectStorageService objectStorageService;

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
        boolean bodyReadable = InspirationContentFacadePolicy.hasFeedBody(row.getContentBody(),
                row.getContentStorageKey(), row.getTitle(), row.getSummary(), row.getMetaJson());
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
     * 直接返回当前可读的 RSSHub 内容状态。
     */
    public InspirationContentFetchVO submit(WorkspaceRequestContext context, Long itemId) {
        return submit(context, null, itemId);
    }

    /**
     * 提交归一化热点来源的Feed 内容任务。
     */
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
        return feedFetchResult(initial);
    }

    /**
     * 查询当前用户可读条目的Feed 内容状态。
     */
    public InspirationContentStatusVO status(WorkspaceRequestContext context, Long itemId) {
        return status(context, null, itemId);
    }

    /**
     * 查询归一化热点来源的Feed 内容状态。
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
        return feedStatus(row);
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
