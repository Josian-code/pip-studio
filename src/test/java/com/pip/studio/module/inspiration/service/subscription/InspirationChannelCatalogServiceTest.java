package com.pip.studio.module.inspiration.service.subscription;

import com.pip.studio.module.inspiration.service.hotspot.HotspotSourceFetchService;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.inspiration.model.form.InspirationCustomSubscriptionForm;
import com.pip.studio.module.inspiration.model.form.InspirationSourceRecognitionForm;
import com.pip.studio.module.inspiration.model.vo.InspirationFollowVO;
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
        form.setUrl("rsshub://example/feed");
        form.setName("Example Feed");
        form.setInspirationType("article");
        InspirationFollowVO expected = InspirationFollowVO.builder().followId(100L).build();

        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(identityService.canonicalSourceUrl("rsshub://example/feed"))
                .thenReturn("rsshub://example/feed");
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
        when(persistenceService.createOrReuse(
                context,
                "rsshub://example/feed",
                "Example Feed",
                "article",
                "",
                form,
                com.fasterxml.jackson.databind.node.MissingNode.getInstance()
        )).thenReturn(expected);

        InspirationFollowVO actual = service.createCustomSubscription(context, form);

        InOrder order = inOrder(fetchService, persistenceService);
        order.verify(fetchService).previewResult(any(), any(), eq(30));
        order.verify(persistenceService).createOrReuse(
                context,
                "rsshub://example/feed",
                "Example Feed",
                "article",
                "",
                form,
                com.fasterxml.jackson.databind.node.MissingNode.getInstance()
        );
        assertThat(actual).isSameAs(expected);
    }

    @Test
    void identifiesTheFeedAdvertisedByTheWebpage() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(identityService.canonicalSourceUrl("https://example.com")).thenReturn("https://example.com");
        when(identityService.canonicalSourceUrl("https://example.com/atom")).thenReturn("https://example.com/atom");
        when(fetchService.previewResult(any(), any(), eq(30))).thenReturn(
                feedResult("{\"resolvedFeedUrl\":\"https://example.com/atom\",\"feedParsed\":true}"));
        var result = service().recognizeSource(context(), recognitionForm());
        assertThat(result.getNormalizedUrl()).isEqualTo("rsshub://rss/https%3A%2F%2Fexample.com%2Fatom");
        assertThat(result.getSampleCount()).isOne();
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
