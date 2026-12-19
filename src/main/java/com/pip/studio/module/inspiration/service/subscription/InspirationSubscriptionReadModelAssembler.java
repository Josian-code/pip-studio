package com.pip.studio.module.inspiration.service.subscription;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotTextSanitizer;
import com.pip.studio.module.external.hotspot.HotspotFeedContentPolicy;
import com.pip.studio.module.inspiration.model.dto.InspirationMediaDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationSubscriptionItemRow;
import com.pip.studio.module.inspiration.model.dto.SocialPostLink;
import com.pip.studio.module.inspiration.model.vo.InspirationImageMediaVO;
import com.pip.studio.module.inspiration.model.vo.InspirationMediaVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionItemVO;
import com.pip.studio.module.inspiration.service.content.InspirationMediaCodec;
import com.pip.studio.module.inspiration.service.content.MediaPlaybackResolver;
import com.pip.studio.module.inspiration.service.content.OriginalContentReadabilityPolicy;
import com.pip.studio.module.material.service.ObjectStorageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 订阅列表、预览和图片工作区的只读模型组装器。
 *
 * <p>本类不查询数据库、不改变订阅事实，只把统一渠道条目转换成前端稳定结构。</p>
 */
@Component
public class InspirationSubscriptionReadModelAssembler {

    private final ObjectStorageService objectStorageService;
    private final InspirationMediaCodec mediaCodec;
    private final MediaPlaybackResolver playbackResolver;

    public InspirationSubscriptionReadModelAssembler(
            ObjectStorageService objectStorageService,
            InspirationMediaCodec mediaCodec,
            MediaPlaybackResolver playbackResolver
    ) {
        this.objectStorageService = objectStorageService;
        this.mediaCodec = mediaCodec;
        this.playbackResolver = playbackResolver;
    }

    InspirationSubscriptionItemVO toItemVO(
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
                .postLinks(row.getPostLinks() != null ? row.getPostLinks() : SocialPostLink.fromHtml(row.getXSummaryBody(), row.getSourceUrl()))
                .summary(clean(HotspotFeedContentPolicy.displaySummary(row.getSourceUrl(), row.getSummary(), row.getXSummaryBody())))
                .author(clean(row.getAuthor()))
                .contentLanguage(clean(row.getContentLanguage()))
                .sourceUrl(clean(row.getSourceUrl()))
                .canonicalUrl(clean(row.getCanonicalUrl()))
                .coverSourceUrl(coverUrl)
                .coverStorageKey(clean(row.getCoverStorageKey()))
                .mediaPreview(mediaPreview)
                .mediaCount(persistedMediaFacts.size())
                .hasMoreMedia(persistedMediaFacts.size() > mediaPreview.size())
                .contentStatus(InspirationContentStatusSupport.feedUserStatus(
                        row.getMetaJson(),
                        feedContentAvailable
                ))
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
                .starred(Boolean.TRUE.equals(row.getStarred()))
                .readLater(Boolean.TRUE.equals(row.getReadLater()))
                .note(row.getNote())
                .archived(Boolean.TRUE.equals(row.getArchived()))
                .build();
    }

    InspirationSubscriptionItemVO toPreviewVO(
            WorkspaceRequestContext context,
            InspirationSubscriptionItemRow row
    ) {
        return toItemVO(context, row);
    }

    List<InspirationImageMediaVO> imageMediaUnits(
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
                    .starred(Boolean.TRUE.equals(row.getStarred()))
                    .readLater(Boolean.TRUE.equals(row.getReadLater()))
                    .note(row.getNote())
                    .sameItemMediaCount(images.size())
                    .mediaPosition(index + 1)
                    .media(playbackResolver.resolve(media))
                    .build());
        }
        return result;
    }

    String mediaUrl(WorkspaceRequestContext context, InspirationSubscriptionItemRow row) {
        String storageKey = clean(row.getCoverStorageKey());
        if (storageKey.isBlank()) {
            return clean(row.getCoverSourceUrl());
        }
        if (row.getItemWorkspaceId() != null) {
            if (!row.getItemWorkspaceId().equals(context.getWorkspaceId())) {
                throw new BusinessException(com.pip.studio.common.code.Code.ACCESS_DENIED);
            }
            return objectStorageService.previewUrl(context.getWorkspaceId(), storageKey);
        }
        return objectStorageService.resolvePublicUrl(storageKey);
    }

    String platformLogoUrl(String sourceUrl, String storageKey) {
        String safeStorageKey = clean(storageKey);
        if (!safeStorageKey.isBlank()) {
            return objectStorageService.resolvePublicUrl(safeStorageKey);
        }
        return clean(sourceUrl);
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

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).trim();
    }

    /**
     * 只把订阅卡片需要的状态映射留在读模型边界，避免查询流程重复拼装。
     */
    private static final class InspirationContentStatusSupport {

        private static String feedUserStatus(String metaJson, boolean hasContent) {
            JsonNode metadata = JsonPayloads.parseJson(
                    JsonPayloads.valueOrEmpty(metaJson).isBlank() ? "{}" : metaJson
            );
            String status = JsonPayloads.textField(
                    metadata == null ? null : metadata.path("contentEvidence"),
                    "status"
            );
            return com.pip.studio.module.inspiration.service.content.InspirationContentFacadePolicy
                    .feedUserStatus(status, hasContent);
        }
    }
}
