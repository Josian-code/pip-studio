package com.pip.studio.module.inspiration.service.content;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreativeSourceScopeEnum;
import com.pip.studio.common.enums.HotspotArticleExtractStatusEnum;
import com.pip.studio.common.enums.HotspotCacheStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.model.dto.HotspotSourceContext;
import com.pip.studio.module.inspiration.model.form.HotspotArticlePreviewForm;
import com.pip.studio.module.inspiration.model.vo.HotspotArticlePreviewVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotItemIdentityService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotSourceContextQueryService;
import com.pip.studio.module.inspiration.service.ops.HotspotRateLimitService;
import com.pip.studio.module.inspiration.service.ops.HotspotUtcTimeCodec;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/** 仅预览已入库且当前成员可读的 RSSHub 条目。 */
@Service
@RequiredArgsConstructor
public class HotspotArticleReferenceService {
    private final HotspotSourceContextQueryService sourceContextQueryService;
    private final OriginalContentFetchService contentService;
    private final HotspotRateLimitService rateLimitService;
    private final HotspotItemIdentityService itemIdentityService;

    public HotspotArticlePreviewVO previewArticle(WorkspaceRequestContext context, UserRefDTO user, HotspotArticlePreviewForm form) {
        if (context == null || context.getWorkspaceId() == null || form == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        TbHotspotItem item = itemIdentityService.resolveOptional(form.getItemId(), form.getHotspotKey(),
                form.getChannelKey(), form.getUrl()).orElseThrow(() -> new BusinessException(Code.HOTSPOT_NOT_FOUND));
        var limit = rateLimitService.acquireArticlePreview(context.getWorkspaceId(),
                user == null ? context.getOperatorUserId() : user.userId());
        if (!limit.allowed()) {
            return HotspotArticlePreviewVO.builder().itemId(item.getId()).rateLimited(true)
                    .cooldownSeconds(limit.cooldownSeconds()).retryAfterAt(limit.retryAfterAt())
                    .extractStatus(HotspotArticleExtractStatusEnum.RATE_LIMITED.getValue())
                    .cacheStatus(HotspotCacheStatusEnum.RATE_LIMITED.getValue())
                    .saved(false).excerpts(List.of()).riskTips(List.of()).build();
        }
        HotspotSourceContext source = sourceContextQueryService.findPrimarySource(item);
        if (source == null || source.channelItemId() == null) {
            throw new BusinessException(Code.HOTSPOT_NOT_FOUND);
        }
        var content = contentService.creationContent(context, item.getId(), source.channelItemId());
        String text = content.text();
        boolean body = content.scope() == CreativeSourceScopeEnum.EXTRACTED_TEXT;
        return HotspotArticlePreviewVO.builder()
                .itemId(item.getId()).hotspotKey(item.getItemFingerprint())
                .channelKey(source.channelKey()).platformKey(source.platformKey())
                .url(content.sourceUrl()).finalUrl(content.sourceUrl()).canonicalUrl(content.sourceUrl())
                .title(content.reference().title()).publishedAt(HotspotUtcTimeCodec.format(source.publishedTime()))
                .summary(prefix(text, 480)).excerpts(body ? List.of(prefix(text, 220)) : List.of())
                .riskTips(body ? List.of() : List.of("RSSHub 仅提供标题或摘要"))
                .extractStatus((body ? HotspotArticleExtractStatusEnum.SUCCESS : HotspotArticleExtractStatusEnum.PARTIAL).getValue())
                .cacheStatus(HotspotCacheStatusEnum.MISS.getValue()).saved(false).rateLimited(false).build();
    }

    private String prefix(String text, int limit) {
        return text.codePoints().limit(limit).collect(StringBuilder::new,
                StringBuilder::appendCodePoint, StringBuilder::append).toString();
    }
}
