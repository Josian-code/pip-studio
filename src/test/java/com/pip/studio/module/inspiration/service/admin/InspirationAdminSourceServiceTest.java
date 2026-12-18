package com.pip.studio.module.inspiration.service.admin;

import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelCreateForm;
import com.pip.studio.module.inspiration.model.vo.InspirationSourceRecognitionVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotChannelValidationService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotIdentityService;
import com.pip.studio.module.inspiration.service.subscription.*;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class InspirationAdminSourceServiceTest {
    private final InspirationChannelCatalogService catalog = mock(InspirationChannelCatalogService.class);
    private final TbInspirationChannelMapper channels = mock(TbInspirationChannelMapper.class);
    private final InspirationOpmlPreviewCacheService cache = mock(InspirationOpmlPreviewCacheService.class);
    private final com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper platforms =
            mock(com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper.class);
    private final CommandService commands = mock(CommandService.class);
    private final JobService jobs = mock(JobService.class);
    private final HotspotIdentityService identity = new HotspotIdentityService();
    private final HotspotChannelValidationService validation = mock(HotspotChannelValidationService.class);
    private final InspirationAdminSourceService service = new InspirationAdminSourceService(catalog,
            mock(InspirationOpmlService.class), cache, new InspirationSubscriptionSourceScopePolicy(),
            identity, channels, platforms, commands, jobs, validation);

    @Test
    void systemXPreviewOnlyAcceptsTheConfiguredPublicFeed() {
        var draft = new TbInspirationChannel();
        draft.setEntryType("executable_channel");
        draft.setSourceScope("system");
        draft.setTemplateChannelId(1L);
        draft.setConfigJson("""
                {"fxTwitterFeed":"rss","feedUrl":"https://fxtwitter.com/example/feed.xml"}
                """);
        draft.setSourceUrl("https://fxtwitter.com/another/feed.xml");
        assertThatThrownBy(() -> service.previewDraft(draft)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(validation);

        draft.setSourceUrl("https://fxtwitter.com/example/feed.xml");
        var item = new com.fasterxml.jackson.databind.ObjectMapper().convertValue(
                java.util.Map.of("title", "X post", "url", "https://x.com/example/status/1"), HotspotFetchedItem.class);
        when(validation.preview(draft)).thenReturn(HotspotFetchResult.success(null, java.util.List.of(item), "", false));
        assertThat(service.previewDraft(draft).status()).isEqualTo("feed_ready");
    }

    @Test
    void opmlValidatesSelectedPlatformOverridesBeforeCreatingJobs() {
        var form = new com.pip.studio.module.inspiration.model.form.admin.InspirationAdminOpmlImportForm();
        form.setPreviewToken("admin-token");
        form.setSelectedKeys(java.util.List.of("a"));
        form.setDefaults(new InspirationAdminChannelCreateForm());
        when(cache.require(any(), any(), any())).thenReturn(
                new com.pip.studio.module.inspiration.model.dto.InspirationOpmlPreviewSnapshot(
                        com.pip.studio.common.constant.BasicConstant.SYSTEM_WORKSPACE_ID, 9L, "admin-token",
                        java.util.List.of(new com.pip.studio.module.inspiration.model.dto.InspirationOpmlPreviewEntry(
                                "a", "", "A", "https://example.com/feed", "", "ready", null))));
        assertThatThrownBy(() -> service.importOpml(form, 9L)).hasMessageContaining("每个已选渠道");
        form.setPlatformOverrides(java.util.Map.of("not-selected", 2L));
        assertThatThrownBy(() -> service.importOpml(form, 9L)).hasMessageContaining("已选的预览项");
        form.setPlatformOverrides(java.util.Map.of("a", 2L));
        when(platforms.selectCount(any())).thenReturn(0L);
        assertThatThrownBy(() -> service.importOpml(form, 9L)).hasMessageContaining("平台已不存在");
        when(platforms.selectCount(any())).thenReturn(1L);
        var command = new com.fasterxml.jackson.databind.ObjectMapper().convertValue(java.util.Map.of("commandId", 100L),
                com.pip.studio.module.execution.model.dto.CommandRefDTO.class);
        var job = new com.pip.studio.module.execution.model.dto.JobRefDTO(200L, 1L, 100L, 9L, null, "{}");
        when(commands.createCommandRef(any(), any())).thenReturn(command);
        when(jobs.createJobRef(any(), any())).thenReturn(job);
        service.importOpml(form, 9L);
        var request = org.mockito.ArgumentCaptor.forClass(com.pip.studio.module.execution.model.form.JobCreateForm.class);
        verify(jobs).createJobRef(any(), request.capture());
        assertThat(request.getValue().getInputJson()).contains("\"platformOverrides\":{\"a\":2}");
    }

    @Test
    void rssCreationUsesRecognizedSourceWithoutPersistingUserFollows() {
        when(catalog.recognizeSource(any())).thenReturn(InspirationSourceRecognitionVO.builder()
                .status("feed_ready").normalizedUrl("rsshub://example/feed").suggestedName("Feed").build());
        var form = new InspirationAdminChannelCreateForm();
        form.setSourceUrl("rsshub://example/feed");
        service.prepareCreate(form);
        assertThat(form.getSourceUrl()).isEqualTo("rsshub://example/feed");
        assertThat(form.getChannelName()).isEqualTo("Feed");
        assertThat(form.getCollectMode()).isEqualTo("rss");
        assertThat(form.getConfigJson()).contains("\"feedKind\":\"subscription\"");
        assertThat(form.getSubscriptionEnabled()).isTrue();
        assertThat(form.getHotlistEnabled()).isFalse();
        assertThat(form.getChannelKey()).startsWith("admin.rss.");
        verifyNoInteractions(channels);
        verify(catalog).recognizeSource(any());
    }

    @Test
    void privateUrlsAndUserImportTokensCannotEnterSystemPipeline() {
        var form = new InspirationAdminChannelCreateForm();
        form.setSourceUrl("https://example.com/feed?access_token=private");
        assertThatThrownBy(() -> service.prepareCreate(form)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.requireImport("user-preview-token", 9L)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(catalog, channels, cache);
    }

    @Test
    void directFeedsAreRejectedBeforePreview() {
        var form = new InspirationAdminChannelCreateForm();
        form.setSourceUrl("https://example.com/feed");
        assertThatThrownBy(() -> service.prepareCreate(form)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(catalog, channels);
    }
}
