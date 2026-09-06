package com.pip.studio.module.inspiration.service.admin;

import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelCreateForm;
import com.pip.studio.module.inspiration.model.vo.InspirationHtmlSubscriptionPreviewVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSourceRecognitionVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotIdentityService;
import com.pip.studio.module.inspiration.service.subscription.*;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class InspirationAdminSourceServiceTest {
    private final InspirationChannelCatalogService catalog = mock(InspirationChannelCatalogService.class);
    private final InspirationHtmlSubscriptionService html = mock(InspirationHtmlSubscriptionService.class);
    private final TbInspirationChannelMapper channels = mock(TbInspirationChannelMapper.class);
    private final InspirationOpmlPreviewCacheService cache = mock(InspirationOpmlPreviewCacheService.class);
    private final com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper platforms =
            mock(com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper.class);
    private final CommandService commands = mock(CommandService.class);
    private final JobService jobs = mock(JobService.class);
    private final HotspotIdentityService identity = new HotspotIdentityService();
    private final InspirationAdminSourceService service = new InspirationAdminSourceService(catalog, html,
            mock(InspirationOpmlService.class), cache, new InspirationSubscriptionSourceScopePolicy(),
            identity, channels, platforms, commands, jobs,
            mock(com.pip.studio.module.inspiration.service.hotspot.HotspotChannelValidationService.class));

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
                .status("feed_ready").normalizedUrl("https://example.com/feed.xml").suggestedName("Feed").build());
        var form = new InspirationAdminChannelCreateForm();
        form.setSourceUrl("https://example.com");
        service.prepareCreate(form);
        assertThat(form.getSourceUrl()).isEqualTo("https://example.com/feed.xml");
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
    void htmlCreationKeepsResolvedRecipeAndRejectsImplicitModeSwitch() {
        when(html.previewRecipe(any())).thenReturn(InspirationHtmlSubscriptionPreviewVO.builder()
                .normalizedUrl("https://example.com/news").suggestedName("News").build());
        when(html.configFor(any(), any())).thenReturn("{\"pageUrl\":\"https://example.com/news\",\"itemSelector\":\"article\"}");
        var form = new InspirationAdminChannelCreateForm();
        form.setSourceMode("html");
        form.setSourceUrl("https://example.com/news");
        service.prepareCreate(form);
        assertThat(form.getCollectMode()).isEqualTo("html");
        assertThat(form.getAdapterCode()).isEqualTo("generic_html");
        assertThat(form.getConfigJson()).contains("\"itemSelector\":\"article\"");
        verifyNoInteractions(catalog, channels);
    }

    @Test
    void privateUrlsAndUserImportTokensCannotEnterSystemPipeline() {
        var form = new InspirationAdminChannelCreateForm();
        form.setSourceUrl("https://example.com/feed?access_token=private");
        assertThatThrownBy(() -> service.prepareCreate(form)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.requireImport("user-preview-token", 9L)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(catalog, html, channels, cache);
    }

    @Test
    void rssPageWithoutFeedRequiresExplicitHtmlChoice() {
        when(catalog.recognizeSource(any())).thenReturn(InspirationSourceRecognitionVO.builder()
                .status("html_convertible").normalizedUrl("https://example.com/news").suggestedName("News").build());
        var form = new InspirationAdminChannelCreateForm();
        form.setSourceUrl("https://example.com/news");
        assertThatThrownBy(() -> service.prepareCreate(form)).isInstanceOf(BusinessException.class).hasMessageContaining("HTML 转 RSS");
        verifyNoInteractions(html, channels);
    }
}
