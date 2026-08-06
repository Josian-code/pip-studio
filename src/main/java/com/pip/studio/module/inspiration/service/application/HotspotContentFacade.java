package com.pip.studio.module.inspiration.service.application;

import com.pip.studio.module.inspiration.model.form.HotspotArticlePreviewForm;
import com.pip.studio.module.inspiration.model.vo.HotspotArticlePreviewVO;
import com.pip.studio.module.inspiration.model.vo.InspirationContentFetchVO;
import com.pip.studio.module.inspiration.service.content.HotspotArticleReferenceService;
import com.pip.studio.module.inspiration.service.content.OriginalContentFetchService;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 热榜来源内容和原文预览用例入口。 */
@Service
@RequiredArgsConstructor
public class HotspotContentFacade {

    private final OriginalContentFetchService originalContentFetchService;
    private final HotspotArticleReferenceService articleReferenceService;

    public InspirationContentFetchVO fetchSourceContent(
            WorkspaceRequestContext context,
            Long hotspotItemId,
            Long channelItemId
    ) {
        return originalContentFetchService.submitHotspotSource(context, hotspotItemId, channelItemId);
    }

    public HotspotArticlePreviewVO previewArticle(
            WorkspaceRequestContext context,
            UserRefDTO user,
            HotspotArticlePreviewForm form
    ) {
        return articleReferenceService.previewArticle(context, user, form);
    }
}
