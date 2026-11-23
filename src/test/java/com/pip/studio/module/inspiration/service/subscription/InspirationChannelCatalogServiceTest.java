package com.pip.studio.module.inspiration.service.subscription;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.inspiration.service.hotspot.HotspotSourceFetchService;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import com.pip.studio.module.inspiration.model.form.InspirationCustomSubscriptionForm;
import com.pip.studio.module.inspiration.model.form.InspirationSourceRecognitionForm;
import com.pip.studio.module.inspiration.model.vo.InspirationFollowVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSourceRecognitionVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotIdentityService;
import com.pip.studio.module.inspiration.support.HotspotTestFixtures;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationChannelCatalogServiceTest {

    @Mock
    private HotspotSourceFetchService fetchService;
    @Mock
    private HotspotIdentityService identityService;
    @Mock
    private InspirationCustomSubscriptionPersistenceService persistenceService;
    @Mock
    private WorkspaceService workspaceService;

    @Test
    void validatesExternalFeedBeforeEnteringPersistenceService() {
        InspirationChannelCatalogService service = new InspirationChannelCatalogService(
                fetchService,
                identityService,
                persistenceService,
                workspaceService
        );
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(10L)
                .operatorUserId(20L)
                .build();
        InspirationCustomSubscriptionForm form = new InspirationCustomSubscriptionForm();
        form.setUrl("https://example.com/feed.xml");
        form.setName("Example Feed");
        form.setInspirationType("article");
        InspirationFollowVO expected = InspirationFollowVO.builder().followId(100L).build();

        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(identityService.canonicalSourceUrl("https://example.com/feed.xml"))
                .thenReturn("https://example.com/feed.xml");
        when(fetchService.previewResult(any(), any(), eq(30))).thenReturn(
                new HotspotFetchResult(
                        "custom-rss-validation",
                        "Example Feed",
                        "",
                        List.of(HotspotTestFixtures.sourceItem(
                                "Item",
                                "Example",
                                "https://example.com/item",
                                "",
                                0,
                                "",
                                "",
                                false,
                                "",
                                0,
                                "",
                                "{}",
                                "",
                                "",
                                ""
                        )),
                        false,
                        false,
                        "",
                        "",
                        "",
                        "",
                        "{\"finalRequestUrl\":\"https://cdn.example.com/temporary.xml\",\"resolvedFeedUrl\":\"https://feeds.example.com/main.xml\"}"
                )
        );
        when(identityService.canonicalSourceUrl("https://feeds.example.com/main.xml"))
                .thenReturn("https://feeds.example.com/main.xml");
        when(persistenceService.createOrReuse(
                context,
                "https://feeds.example.com/main.xml",
                "Example Feed",
                "article",
                "https://feeds.example.com",
                form,
                com.fasterxml.jackson.databind.node.MissingNode.getInstance()
        )).thenReturn(expected);

        InspirationFollowVO actual = service.createCustomSubscription(context, form);

        InOrder order = inOrder(fetchService, persistenceService);
        order.verify(fetchService).previewResult(any(), any(), eq(30));
        order.verify(persistenceService).createOrReuse(
                context,
                "https://feeds.example.com/main.xml",
                "Example Feed",
                "article",
                "https://feeds.example.com",
                form,
                com.fasterxml.jackson.databind.node.MissingNode.getInstance()
        );
        assertThat(actual).isSameAs(expected);
    }

    @Test
    void recognizesDirectAndWebsiteDiscoveredFeeds() {
        InspirationChannelCatalogService service = service();
        WorkspaceRequestContext context = context();
        InspirationSourceRecognitionForm form = recognitionForm();

        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(identityService.canonicalSourceUrl("https://example.com"))
                .thenReturn("https://example.com");
        when(identityService.canonicalSourceUrl("https://example.com/feed.xml"))
                .thenReturn("https://example.com/feed.xml");
        when(fetchService.previewResult(any(), any(), eq(30)))
                .thenReturn(feedResult("{\"resolvedFeedUrl\":\"https://example.com/feed.xml\"}"))
                .thenReturn(feedResult("""
                        {
                          "resolvedFeedUrl":"https://example.com/feed.xml",
                          "htmlDiscovered":true
                        }
                        """));

        InspirationSourceRecognitionVO direct = service.recognizeSource(context, form);
        InspirationSourceRecognitionVO discovered = service.recognizeSource(context, form);

        assertThat(direct.getStatus()).isEqualTo("feed_ready");
        assertThat(direct.getNormalizedUrl()).isEqualTo("https://example.com/feed.xml");
        assertThat(direct.getSamples()).hasSize(1);
        assertThat(discovered.getStatus()).isEqualTo("feed_discovered");
        assertThat(discovered.getHtmlDiscovered()).isTrue();
    }

    @Test
    void recommendsHtmlConversionWhenWebsiteHasNoFeed() {
        InspirationChannelCatalogService service = service();
        WorkspaceRequestContext context = context();
        InspirationSourceRecognitionForm form = recognitionForm();

        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(identityService.canonicalSourceUrl("https://example.com"))
                .thenReturn("https://example.com");
        when(fetchService.previewResult(any(), any(), eq(30))).thenThrow(
                new BusinessException(
                        Code.HOTSPOT_SOURCE_EMPTY_RESULT,
                        "页面没有发现 RSS"
                )
        );

        InspirationSourceRecognitionVO result = service.recognizeSource(context, form);

        assertThat(result.getStatus()).isEqualTo("html_convertible");
        assertThat(result.getNormalizedUrl()).isEqualTo("https://example.com");
        assertThat(result.getSamples()).isEmpty();
    }

    private InspirationChannelCatalogService service() {
        return new InspirationChannelCatalogService(
                fetchService,
                identityService,
                persistenceService,
                workspaceService
        );
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder()
                .workspaceId(10L)
                .operatorUserId(20L)
                .build();
    }

    private InspirationSourceRecognitionForm recognitionForm() {
        InspirationSourceRecognitionForm form = new InspirationSourceRecognitionForm();
        form.setUrl("https://example.com");
        form.setName("Example");
        form.setInspirationType("article");
        return form;
    }

    private HotspotFetchResult feedResult(String diagnosticJson) {
        return new HotspotFetchResult(
                "custom-rss-validation",
                "Example",
                "",
                List.of(HotspotTestFixtures.sourceItem(
                        "Item",
                        "Example",
                        "https://example.com/item",
                        "",
                        0,
                        "",
                        "",
                        false,
                        "",
                        0,
                        "",
                        "{}",
                        "",
                        "",
                        ""
                )),
                false,
                false,
                "",
                "",
                "",
                "",
                diagnosticJson
        );
    }
}
