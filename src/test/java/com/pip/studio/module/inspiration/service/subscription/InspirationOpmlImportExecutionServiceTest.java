package com.pip.studio.module.inspiration.service.subscription;

import com.pip.studio.module.inspiration.model.dto.InspirationOpmlPreviewEntry;
import com.pip.studio.module.inspiration.model.dto.InspirationOpmlPreviewSnapshot;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationOpmlImportExecutionServiceTest {

    @Mock
    private InspirationOpmlPreviewCacheService cacheService;
    @Mock
    private InspirationCustomSubscriptionPersistenceService persistenceService;

    @Test
    void closingTheSwitchDuringImportKeepsSuccessAndStopsRemainingCreation() {
        String token = "previewtoken1234567890";
        when(cacheService.require(10L, 20L, token)).thenReturn(new InspirationOpmlPreviewSnapshot(10L, 20L, token,
                List.of(entry("one", "One", "https://example.com/one.xml", "ready"),
                        entry("two", "Two", "https://example.com/two.xml", "ready"),
                        entry("three", "Three", "https://example.com/three.xml", "ready"))));
        org.mockito.Mockito.doNothing().doThrow(new com.pip.studio.common.exception.BusinessException(
                com.pip.studio.common.code.Code.INSPIRATION_SOURCE_CREATION_DISABLED))
                .when(persistenceService).requireSourceCreation(true);
        var result = new InspirationOpmlImportExecutionService(cacheService, persistenceService)
                .execute(context(), token, List.of(), "article", null);
        assertThat(result.succeeded()).isEqualTo(1);
        assertThat(result.failed()).isEqualTo(2);
        assertThat(result.failures()).extracting(InspirationOpmlImportExecutionService.ImportFailure::itemKey)
                .containsExactly("two", "three");
        verify(persistenceService, times(1)).createOrReuseImportedSubscription(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void keepsSuccessfulImportsWhenOneFeedFailsAndReportsFinalProgress() {
        InspirationOpmlPreviewSnapshot snapshot = new InspirationOpmlPreviewSnapshot(
                10L,
                20L,
                "previewtoken1234567890",
                List.of(
                        entry("one", "One", "https://example.com/one.xml", "ready"),
                        entry("duplicate", "Duplicate", "https://example.com/one.xml", "duplicate"),
                        entry("two", "Two", "https://example.com/two.xml?access_token=secret", "ready")
                )
        );
        when(cacheService.require(10L, 20L, "previewtoken1234567890")).thenReturn(snapshot);
        doAnswer(invocation -> {
            String feedUrl = invocation.getArgument(1);
            if ("https://example.com/two.xml?access_token=secret".equals(feedUrl)) {
                throw new IllegalStateException("network failed");
            }
            return null;
        }).when(persistenceService).createOrReuseImportedSubscription(
                eq(context()),
                any(),
                any(),
                eq("article"),
                any(),
                eq("opml_previewtoken1234567890"),
                any()
        );
        InspirationOpmlImportExecutionService service =
                new InspirationOpmlImportExecutionService(cacheService, persistenceService);
        List<InspirationOpmlImportExecutionService.ImportProgress> progress = new ArrayList<>();

        InspirationOpmlImportExecutionService.ImportResult result = service.execute(
                context(),
                "previewtoken1234567890",
                List.of(),
                "article",
                progress::add
        );

        assertThat(result.total()).isEqualTo(2);
        assertThat(result.succeeded()).isEqualTo(1);
        assertThat(result.failed()).isEqualTo(1);
        assertThat(result.activationPlanId()).isEqualTo("opml_previewtoken1234567890");
        assertThat(result.failures())
                .singleElement()
                .satisfies(failure -> {
                    assertThat(failure.itemKey()).isEqualTo("two");
                    assertThat(failure.reason()).isEqualTo("network failed");
                });
        assertThat(progress)
                .singleElement()
                .satisfies(item -> {
                    assertThat(item.processed()).isEqualTo(2);
                    assertThat(item.total()).isEqualTo(2);
                    assertThat(item.succeeded()).isEqualTo(1);
                    assertThat(item.failed()).isEqualTo(1);
                });
        verify(persistenceService, times(2)).createOrReuseImportedSubscription(
                eq(context()),
                any(),
                any(),
                eq("article"),
                any(),
                eq("opml_previewtoken1234567890"),
                any()
        );
    }

    @Test
    void emitsProgressEveryHundredItemsAndAtCompletion() {
        List<InspirationOpmlPreviewEntry> entries = new ArrayList<>();
        for (int index = 0; index < 101; index++) {
            entries.add(entry(
                    "item-" + index,
                    "Item " + index,
                    "https://example.com/" + index + ".xml",
                    "ready"
            ));
        }
        when(cacheService.require(10L, 20L, "previewtoken1234567890")).thenReturn(
                new InspirationOpmlPreviewSnapshot(10L, 20L, "previewtoken1234567890", entries)
        );
        InspirationOpmlImportExecutionService service =
                new InspirationOpmlImportExecutionService(cacheService, persistenceService);
        List<InspirationOpmlImportExecutionService.ImportProgress> progress = new ArrayList<>();

        InspirationOpmlImportExecutionService.ImportResult result = service.execute(
                context(),
                "previewtoken1234567890",
                List.of(),
                "article",
                progress::add
        );

        assertThat(result.succeeded()).isEqualTo(101);
        assertThat(progress).extracting(InspirationOpmlImportExecutionService.ImportProgress::processed)
                .containsExactly(100, 101);
    }

    private InspirationOpmlPreviewEntry entry(
            String key,
            String title,
            String feedUrl,
            String status
    ) {
        return new InspirationOpmlPreviewEntry(
                key,
                "技术",
                title,
                feedUrl,
                "https://example.com",
                status,
                null
        );
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder()
                .workspaceId(10L)
                .operatorUserId(20L)
                .requestSource("test")
                .traceId("trace-opml")
                .build();
    }
}
