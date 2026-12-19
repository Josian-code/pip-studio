package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.inspiration.model.form.InspirationTemplateSubscriptionForm;
import com.pip.studio.module.inspiration.model.vo.InspirationSourceRecognitionVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotIdentityService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotSourceFetchService;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import com.pip.studio.module.inspiration.service.ops.HotspotSubscriptionProviderProperties;
import com.pip.studio.module.inspiration.service.subscription.InspirationCustomSubscriptionPersistenceService;
import com.pip.studio.module.inspiration.service.subscription.InspirationTemplateSubscriptionService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/** 运行真实 Feed 解析、预览校验和缓存序列化，隔离外部 HTTP、Redis 与持久化。 */
class XTimelinePreviewTest {
    private int primaryCalls;
    private int secondaryCalls;
    private int failures;
    private int primaryStatus = 500;
    private String secondaryError = "Twitter API error: 403";
    private final HotspotFetchClient client = new HotspotFetchClient((url, referer) -> {
        if (url.startsWith("http://localhost:1200/")) {
            secondaryCalls++;
            throw failure(503, secondaryError);
        }
        if (++primaryCalls <= failures) throw failure(primaryStatus, "");
        StringBuilder items = new StringBuilder();
        IntStream.range(1, 8).forEach(i -> items.append("<item><title>Post ").append(i)
                .append("</title><link>https://x.com/example/status/100000000000000000").append(i)
                .append("</link></item>"));
        return "<rss version=\"2.0\"><channel><title>Example</title><link>https://x.com/example</link>"
                + "<description>Example</description>" + items + "</channel></rss>";
    });
    private final HotspotSubscriptionProviderProperties providers = new HotspotSubscriptionProviderProperties();
    private final HotspotSourceFetchService source = new HotspotSourceFetchService(client, providers);
    private final InspirationTemplateSubscriptionService service;

    XTimelinePreviewTest() {
        providers.setRsshubBaseUrl("http://localhost:1200");
        TbInspirationChannel template = new TbInspirationChannel();
        template.setId(10L);
        template.setPlatformId(20L);
        template.setSourceScope("system");
        template.setSourceKind("rss");
        template.setSubscriptionEnabled(true);
        template.setEntryType("route_template");
        template.setSubscriptionCatalogVisible(true);
        template.setFollowable(false);
        template.setCollectPolicy("manual");
        template.setCollectMode("rss");
        template.setComplianceStatus("allowed");
        template.setLifecycleStatus("paused");
        template.setConfigStatus("ready");
        template.setManualRequired(false);
        template.setChannelName("User timeline");
        template.setRecommendedInspirationType("social");
        template.setTemplateSchemaJson("""
                {"type":"object","required":["id"],"properties":{"id":{"type":"string"}}}
                """);
        template.setConfigJson("""
                {"providerType":"rsshub","routeTemplate":"/twitter/user/:id/:routeParams?"}
                """);
        var mapper = mock(TbInspirationChannelMapper.class);
        when(mapper.selectById(10L)).thenReturn(template);
        var workspace = mock(WorkspaceService.class);
        when(workspace.isActiveMember(anyLong(), anyLong())).thenReturn(true);
        service = new InspirationTemplateSubscriptionService(mapper, source, new HotspotIdentityService(),
                mock(InspirationCustomSubscriptionPersistenceService.class), workspace, sampleCache());
    }

    @AfterEach
    void close() {
        client.closeHttpRuntime();
    }

    @Test
    void transientEmpty500RecoversBeforeFailover() {
        failures = 1;
        var result = preview(1, 1, "example");
        assertThat(result.getStatus()).isEqualTo("feed_ready");
        assertThat(result.getSamples()).hasSize(7);
        assertThat(primaryCalls).isEqualTo(2);
        assertThat(secondaryCalls).isZero();
    }

    @Test
    void outageOnlyShowsRecentSamplesToSameMemberInSameWorkspaceAndNeverToCollector() {
        var first = preview(1, 1, "example");
        failures = Integer.MAX_VALUE;
        var cached = preview(1, 1, "example");
        assertThat(primaryCalls).isEqualTo(3);
        assertThat(secondaryCalls).isOne();
        assertThat(cached.getStatus()).isEqualTo("feed_pending");
        assertThat(cached.getMessage()).contains("过去一小时");
        assertThat(cached.getSamples()).containsExactlyElementsOf(first.getSamples().subList(0, 5));
        assertThat(preview(2, 1, "example").getSamples()).isEmpty();
        assertThat(preview(1, 2, "example").getSamples()).isEmpty();
        assertThat(preview(1, 1, "other").getSamples()).isEmpty();
        var config = HotspotSubscriptionProviderProperties.sourceConfig(first.getNormalizedUrl(), "example");
        var channel = new HotspotFetchChannelDTO("collect", "example", "rss", "", config.toString());
        assertThatThrownBy(() -> source.fetchResult(channel, 0)).isInstanceOf(HotspotFetchEvidenceException.class);
        secondaryError = "No valid Twitter token found";
        var auth = preview(1, 1, "example");
        assertThat(auth.getSamples()).isEmpty();
        assertThat(auth.getMessage()).contains("授权");
    }

    @Test
    void forbiddenIsNeitherRetriedNorRoutedToAnotherProvider() {
        failures = 1;
        primaryStatus = 403;
        assertThatThrownBy(() -> preview(1, 1, "example")).isInstanceOf(com.pip.studio.common.exception.BusinessException.class);
        assertThat(primaryCalls).isOne();
        assertThat(secondaryCalls).isZero();
    }

    private InspirationSourceRecognitionVO preview(long workspace, long user, String account) {
        var context = WorkspaceRequestContext.builder().workspaceId(workspace).operatorUserId(user).build();
        var form = new InspirationTemplateSubscriptionForm();
        form.setTemplateChannelId(10L);
        form.setInspirationType("social");
        form.setParameters(Map.of("id", account));
        return service.preview(context, form);
    }

    private static HotspotFetchEvidenceException failure(int status, String message) {
        return new HotspotFetchEvidenceException(null,
                new HotspotFailureEvidencePayload(message.getBytes(StandardCharsets.UTF_8), "text/plain"), status);
    }

    @SuppressWarnings("unchecked")
    private static HotspotCacheService sampleCache() {
        var data = new HashMap<String, String>();
        var redis = mock(RedissonClient.class);
        when(redis.<String>getBucket(anyString())).thenAnswer(call -> {
            String key = call.getArgument(0);
            RBucket<String> bucket = mock(RBucket.class);
            when(bucket.get()).thenAnswer(ignored -> data.get(key));
            doAnswer(write -> {
                assertThat((long) write.getArgument(1)).isBetween(1L, 3600L);
                data.put(key, write.getArgument(0));
                return null;
            }).when(bucket).set(anyString(), anyLong(), eq(TimeUnit.SECONDS));
            return bucket;
        });
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("redisson", redis);
        return new HotspotCacheService(new ObjectMapper(), beans.getBeanProvider(RedissonClient.class), null);
    }
}
