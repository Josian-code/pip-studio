package com.pip.studio.module.inspiration.service.subscription;

import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.inspiration.model.form.InspirationSourceRecognitionForm;
import com.pip.studio.module.inspiration.model.form.InspirationSubscriptionSettingsForm;
import com.pip.studio.module.inspiration.service.hotspot.HotspotIdentityService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotSourceFetchService;
import com.pip.studio.module.inspiration.service.ops.HotspotSubscriptionProviderProperties;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class InspirationSourceAlignmentTest {
    private final HotspotIdentityService identity = new HotspotIdentityService();

    @Test
    void preservesExecutablePortsSignedQueriesTrailingSlashesAndIpv6() {
        String signed = "https://User:pass@FEEDS.example:8443/rss/?b=2&utm_source=required&a=1&signature=a%2Bb";
        assertThat(identity.canonicalSourceUrl(signed))
                .isEqualTo("https://User:pass@feeds.example:8443/rss/?b=2&utm_source=required&a=1&signature=a%2Bb");
        assertThat(identity.canonicalUrl("https://feeds.example:8443/item"))
                .isEqualTo("https://feeds.example:8443/item");
        assertThat(identity.canonicalSourceUrl("http://[2001:db8::1]:8080/rss"))
                .isEqualTo("http://[2001:db8::1]:8080/rss");
        assertThat(identity.canonicalSourceUrl("rsshub://tophub/WnBe01o371?limit=10"))
                .isEqualTo("rsshub://tophub/WnBe01o371?limit=10");
        assertThatThrownBy(() -> identity.canonicalSourceUrl("rsshub://user:pass@host/path"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> identity.canonicalSourceUrl("ftp://feeds.example/rss"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void unwrapsUrlBearingFoloLinksButRejectsOpaqueServerIds() {
        assertThat(identity.canonicalSourceUrl("folo://add?url=https%3A%2F%2Fexample.com%3A8443%2Frss%3Fx%3D1"))
                .isEqualTo("https://example.com:8443/rss?x=1");
        assertThatThrownBy(() -> identity.canonicalSourceUrl("follow://feed/123"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("Feed ID");
    }

    @Test
    void recognizesEmptyValidFeedWithMetadataAndKeepsRsshubIdentity() {
        var fetch = mock(HotspotSourceFetchService.class);
        var persistence = mock(InspirationCustomSubscriptionPersistenceService.class);
        var service = new InspirationChannelCatalogService(fetch, identity, persistence, null);
        when(fetch.previewResult(org.mockito.ArgumentMatchers.isNull(), any(), eq(30))).thenReturn(new HotspotFetchResult(
                "preview", "", "", List.of(), false, false, "", "", "", "",
                """
                {"feedParsed":true,"resolvedFeedUrl":"http://localhost:1200/tophub/WnBe01o371",
                 "feedMetadata":{"title":"Actual feed title","description":"Description","homeUrl":"https://example.com",
                 "iconUrl":"https://example.com/icon.png"}}
                """));
        var form = new InspirationSourceRecognitionForm();
        form.setUrl("rsshub://tophub/WnBe01o371");
        var result = service.recognizeSource(form);
        assertThat(result.getNormalizedUrl()).isEqualTo(form.getUrl());
        assertThat(result.getSuggestedName()).isEqualTo("Actual feed title");
        assertThat(result.getSampleCount()).isZero();
        assertThat(result.getIconUrl()).isEqualTo("https://example.com/icon.png");
        var captured = ArgumentCaptor.forClass(HotspotFetchChannelDTO.class);
        verify(fetch).previewResult(org.mockito.ArgumentMatchers.isNull(), captured.capture(), eq(30));
        assertThat(captured.getValue().rawConfigJson()).contains("\"route\":\"/tophub/WnBe01o371\"").doesNotContain("feedUrl");
        var provider = new HotspotSubscriptionProviderProperties();
        provider.setRsshubBaseUrl("http://localhost:1200");
        var runtime = provider.resolveRuntimeProviderConfig(captured.getValue().rawConfigJson());
        assertThat(runtime.trustedPrivateNetworkOrigin()).isEqualTo("http://localhost:1200");
        assertThat(runtime.configJson()).contains("http://localhost:1200/tophub/WnBe01o371");
        verifyNoInteractions(persistence);
    }

    @Test
    void storesFeedMetadataOnlyWhenCreatingANewChannel() {
        var mapper = mock(TbInspirationChannelMapper.class);
        var followService = mock(InspirationFollowService.class);
        var service = new InspirationCustomSubscriptionPersistenceService(mapper,
                identity, followService,
                new InspirationSubscriptionSourceScopePolicy());
        var context = WorkspaceRequestContext.builder().workspaceId(10L).operatorUserId(20L).build();
        var metadata = JsonPayloads.parseJson("""
                {"description":"Feed description","iconUrl":"https://example.com/icon.png"}
                """);
        service.createOrReuse(context, "rsshub://example/news", "Feed", "article", "https://example.com",
                new InspirationSubscriptionSettingsForm(), metadata);
        var channel = ArgumentCaptor.forClass(TbInspirationChannel.class);
        verify(mapper).insert(channel.capture());
        assertThat(channel.getValue().getChannelDescription()).isEqualTo("Feed description");
        assertThat(channel.getValue().getIconSourceUrl()).isEqualTo("https://example.com/icon.png");
        when(mapper.selectOne(any())).thenReturn(channel.getValue());
        service.createOrReuse(context, "rsshub://example/news", "Other", "audio", "",
                new InspirationSubscriptionSettingsForm(), JsonPayloads.parseJson("{\"description\":\"Changed\"}"));
        assertThat(channel.getValue().getChannelDescription()).isEqualTo("Feed description");
        verify(mapper, never()).updateById(any(TbInspirationChannel.class));
    }

    @Test
    void retainsEveryOpmlSourceAndPersonalFolderSettings() {
        var service = new InspirationOpmlService(mock(TbInspirationChannelMapper.class), identity, null,
                null, null, new InspirationSubscriptionSourceScopePolicy());
        var file = new MockMultipartFile("file", "sources.opml", "text/xml", """
                <opml version="2.0" xmlns:pip="urn:pip-studio:subscription"><body><outline text="Technology">
                <outline text="One" xmlUrl="rsshub://example/rss/" pip:view="audio"
                    pip:isPrivate="true" pip:hideFromTimeline="true"/>
                <outline text="Two" xmlUrl="rsshub://bilibili/user/video/2267573"/>
                <outline text="Invalid" xmlUrl="ftp://example.com/rss"/>
                <outline text="Missing" type="rss"/>
                </outline></body></opml>
                """.getBytes(StandardCharsets.UTF_8));
        var entries = service.parse(file);
        assertThat(entries).hasSize(4);
        assertThat(entries).extracting(InspirationOpmlService.ParsedEntry::valid).containsExactly(true, true, false, false);
        assertThat(entries.getFirst().folderPath()).isEqualTo("Technology");
        assertThat(entries.getFirst().inspirationType()).isEqualTo("audio");
        assertThat(entries.getFirst().isPrivate()).isTrue();
        assertThat(entries.getFirst().hideFromTimeline()).isTrue();
    }

    @Test
    void acceptsFoloNumericViewsWithoutConfusingAudioAndVideo() {
        var service = new InspirationOpmlService(mock(TbInspirationChannelMapper.class), identity, null,
                null, null, new InspirationSubscriptionSourceScopePolicy());
        var file = new MockMultipartFile("file", "folo.opml", "text/xml", """
                <opml version="2.0"><body>
                <outline xmlUrl="rsshub://example/a" view="0"/>
                <outline xmlUrl="rsshub://example/b" view="1"/>
                <outline xmlUrl="rsshub://example/c" view="2"/>
                <outline xmlUrl="rsshub://example/d" view="3"/>
                <outline xmlUrl="rsshub://example/e" view="4"/>
                <outline xmlUrl="rsshub://example/f" view="5"/>
                </body></opml>
                """.getBytes(StandardCharsets.UTF_8));
        assertThat(service.parse(file)).extracting(InspirationOpmlService.ParsedEntry::inspirationType)
                .containsExactly("article", "social", "image", "video", "audio", null);
    }
}
