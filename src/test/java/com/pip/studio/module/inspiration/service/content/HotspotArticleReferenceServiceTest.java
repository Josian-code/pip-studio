package com.pip.studio.module.inspiration.service.content;

import com.pip.studio.common.enums.CreativeSourceScopeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.model.dto.HotspotSourceContext;
import com.pip.studio.module.inspiration.model.dto.InspirationCreationRefDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationSourceContentDTO;
import com.pip.studio.module.inspiration.model.form.HotspotArticlePreviewForm;
import com.pip.studio.module.inspiration.service.hotspot.HotspotItemIdentityService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotSourceContextQueryService;
import com.pip.studio.module.inspiration.service.ops.HotspotRateLimitService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class HotspotArticleReferenceServiceTest {
    private final HotspotItemIdentityService identity = mock(HotspotItemIdentityService.class);
    private final HotspotSourceContextQueryService sources = mock(HotspotSourceContextQueryService.class);
    private final HotspotRateLimitService limits = mock(HotspotRateLimitService.class);
    private final OriginalContentFetchService content = mock(OriginalContentFetchService.class);
    private final HotspotArticleReferenceService service = new HotspotArticleReferenceService(sources, content, limits, identity);

    @Test
    void previewsOnlyAuthorizedStoredFeedText() {
        var context = WorkspaceRequestContext.builder().workspaceId(1L).operatorUserId(2L).build();
        var request = new HotspotArticlePreviewForm();
        request.setUrl("https://other.example/");
        assertThatThrownBy(() -> service.previewArticle(context, null, request)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(content);
        var item = new TbHotspotItem();
        item.setId(3L);
        when(identity.resolveOptional(any(), any(), any(), any())).thenReturn(Optional.of(item));
        when(limits.acquireArticlePreview(1L, 2L)).thenReturn(new HotspotRateLimitService.RateLimitResult(true, 0, ""));
        var source = new HotspotSourceContext(4L, "entry", null, null, null, null, null, null, null, null,
                null, 5L, "channel", "Channel", null, null, 6L, "platform", "Platform", "media");
        when(sources.findPrimarySource(item)).thenReturn(source);
        var ref = new InspirationCreationRefDTO(3L, 4L, "Title", "article");
        when(content.creationContent(context, 3L, 4L)).thenReturn(new InspirationSourceContentDTO(
                ref, "https://feed.example/item", CreativeSourceScopeEnum.SUMMARY, "Summary", false, false));
        var preview = service.previewArticle(context, null, request);
        assertThat(preview.getUrl()).isEqualTo("https://feed.example/item");
        assertThat(preview.getSummary()).isEqualTo("Summary");
        assertThat(preview.getExcerpts()).isEmpty();
    }
}
