package com.pip.studio.module.inspiration.service.websub;

import com.pip.studio.module.external.hotspot.HotspotWebSubHubClient;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationWebSubSubscription;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationUserFollowMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationWebSubSubscriptionMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HotspotWebSubLifecycleServiceTest {

    @Test
    void dualCapabilityRssAdapterPersistsDiscoveredHubWithoutPlaintextSecret() {
        Fixture fixture = fixture();
        TbInspirationChannel channel = channel();
        when(fixture.secretProvider.operational()).thenReturn(true);
        when(fixture.secretProvider.secretReference(anyString()))
                .thenAnswer(invocation -> "derived-ref:" + invocation.getArgument(0));
        when(fixture.subscriptionMapper.selectOne(any())).thenReturn(null);

        fixture.service.synchronizeDiscovery(channel, fetchResult("""
                {
                  "webSub": {
                    "available": true,
                    "hubUrls": ["https://hub.example.com/"],
                    "topicUrl": "https://source.example.com/feed",
                    "discoveryComplete": true
                  }
                }
                """));

        ArgumentCaptor<TbInspirationWebSubSubscription> captor =
                ArgumentCaptor.forClass(TbInspirationWebSubSubscription.class);
        verify(fixture.subscriptionMapper).insert(captor.capture());
        TbInspirationWebSubSubscription created = captor.getValue();
        assertThat(created.getChannelId()).isEqualTo(channel.getId());
        assertThat(created.getHubUrl()).isEqualTo("https://hub.example.com/");
        assertThat(created.getTopicUrl()).isEqualTo("https://source.example.com/feed");
        assertThat(created.getStatus()).isEqualTo("discovered");
        assertThat(created.getSecretRef()).startsWith("derived-ref:");
        assertThat(created.getNextActionTime()).isNotNull();
    }

    @Test
    void dueSubscriptionRequestsHubAndWaitsForVerification() {
        Fixture fixture = fixture();
        TbInspirationWebSubSubscription subscription = subscription("discovered");
        TbInspirationChannel channel = channel();
        when(fixture.secretProvider.operational()).thenReturn(true);
        when(fixture.subscriptionMapper.claimDueSubscriptionIds(any(), any(), anyInt()))
                .thenReturn(List.of(subscription.getId()));
        when(fixture.subscriptionMapper.selectById(subscription.getId()))
                .thenReturn(subscription);
        when(fixture.channelMapper.selectById(channel.getId())).thenReturn(channel);
        when(fixture.secretProvider.resolveSecret(subscription.getSecretRef()))
                .thenReturn("derived-secret");
        when(fixture.secretProvider.callbackUrl(subscription.getCallbackKey()))
                .thenReturn(
                        "https://studio.example.com/callback?callbackKey="
                                + subscription.getCallbackKey()
                );
        when(fixture.hubClient.request(
                anyString(),
                anyString(),
                anyString(),
                anyString(),
                anyString(),
                anyInt()
        )).thenReturn(new HotspotWebSubHubClient.HubRequestResult(
                202,
                subscription.getHubUrl(),
                8L
        ));

        int claimed = fixture.service.reconcileDueSubscriptions();

        assertThat(claimed).isEqualTo(1);
        assertThat(subscription.getStatus()).isEqualTo("subscribing");
        assertThat(subscription.getVerificationStatus()).isEqualTo("pending");
        verify(fixture.hubClient).request(
                subscription.getHubUrl(),
                "subscribe",
                subscription.getTopicUrl(),
                "https://studio.example.com/callback?callbackKey="
                        + subscription.getCallbackKey(),
                "derived-secret",
                fixture.properties.getRequestedLeaseSeconds()
        );
        verify(fixture.subscriptionMapper).markRequestAccepted(
                anyLong(),
                anyString(),
                any(),
                any(),
                anyString()
        );
    }

    @Test
    void unsubscribeFailureKeepsDesiredCancellationAction() {
        Fixture fixture = fixture();
        TbInspirationWebSubSubscription subscription = subscription("unsubscribing");
        subscription.setLastRequestTime(java.time.LocalDateTime.of(2026, 7, 15, 1, 0));
        TbInspirationChannel channel = channel();
        when(fixture.secretProvider.operational()).thenReturn(true);
        when(fixture.subscriptionMapper.claimDueSubscriptionIds(any(), any(), anyInt()))
                .thenReturn(List.of(subscription.getId()));
        when(fixture.subscriptionMapper.selectById(subscription.getId()))
                .thenReturn(subscription);
        when(fixture.channelMapper.selectById(channel.getId())).thenReturn(channel);
        when(fixture.secretProvider.resolveSecret(subscription.getSecretRef()))
                .thenReturn("derived-secret");
        when(fixture.secretProvider.callbackUrl(subscription.getCallbackKey()))
                .thenReturn(
                        "https://studio.example.com/callback?callbackKey="
                                + subscription.getCallbackKey()
                );
        when(fixture.hubClient.request(
                anyString(),
                anyString(),
                anyString(),
                anyString(),
                anyString(),
                anyInt()
        )).thenThrow(new IllegalStateException("hub unavailable"));

        fixture.service.reconcileDueSubscriptions();

        assertThat(subscription.getStatus()).isEqualTo("unsubscribing");
        assertThat(subscription.getVerificationStatus()).isEqualTo("failed");
        assertThat(subscription.getLastErrorCode()).isEqualTo("hub_request_failed");
    }

    @Test
    void onFollowChannelWithoutActiveFollowerStopsBeforeFirstHubRequest() {
        Fixture fixture = fixture();
        TbInspirationWebSubSubscription subscription = subscription("discovered");
        TbInspirationChannel channel = channel();
        channel.setSourceKind("rss");
        channel.setHotlistEnabled(false);
        channel.setSubscriptionEnabled(true);
        channel.setCollectPolicy("on_follow");
        when(fixture.secretProvider.operational()).thenReturn(true);
        when(fixture.subscriptionMapper.claimDueSubscriptionIds(any(), any(), anyInt()))
                .thenReturn(List.of(subscription.getId()));
        when(fixture.subscriptionMapper.selectById(subscription.getId()))
                .thenReturn(subscription);
        when(fixture.channelMapper.selectById(channel.getId())).thenReturn(channel);
        when(fixture.followMapper.selectCount(any())).thenReturn(0L);

        int claimed = fixture.service.reconcileDueSubscriptions();

        assertThat(claimed).isEqualTo(1);
        assertThat(subscription.getStatus()).isEqualTo("unsubscribed");
        assertThat(subscription.getVerificationStatus()).isEqualTo("verified");
        verify(fixture.subscriptionMapper).updateById(subscription);
        verify(fixture.hubClient, org.mockito.Mockito.never()).request(
                anyString(),
                anyString(),
                anyString(),
                anyString(),
                anyString(),
                anyInt()
        );
    }

    private Fixture fixture() {
        TbInspirationWebSubSubscriptionMapper subscriptionMapper =
                mock(TbInspirationWebSubSubscriptionMapper.class);
        TbInspirationChannelMapper channelMapper = mock(TbInspirationChannelMapper.class);
        TbInspirationUserFollowMapper followMapper =
                mock(TbInspirationUserFollowMapper.class);
        HotspotWebSubSecretProvider secretProvider = mock(HotspotWebSubSecretProvider.class);
        HotspotWebSubHubClient hubClient = mock(HotspotWebSubHubClient.class);
        HotspotWebSubProperties properties = new HotspotWebSubProperties();
        properties.setRequestedLeaseSeconds(86400);
        properties.setVerificationTimeoutSeconds(300);
        properties.setReconcileBatchSize(100);
        properties.setActionClaimSeconds(60);
        return new Fixture(
                subscriptionMapper,
                channelMapper,
                followMapper,
                secretProvider,
                hubClient,
                properties,
                new HotspotWebSubLifecycleService(
                        subscriptionMapper,
                        channelMapper,
                        followMapper,
                        secretProvider,
                        hubClient,
                        properties
                )
        );
    }

    private TbInspirationChannel channel() {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(71L);
        channel.setChannelKey("feed-channel");
        channel.setSourceKind("rss");
        channel.setHotlistEnabled(true);
        channel.setSubscriptionEnabled(true);
        channel.setCollectMode("adapter");
        channel.setAdapterCode("rss_hotlist_adapter");
        channel.setEntryType("executable_channel");
        channel.setLifecycleStatus("active");
        channel.setConfigStatus("ready");
        channel.setComplianceStatus("allowed");
        channel.setCollectPolicy("always");
        channel.setManualRequired(false);
        return channel;
    }

    private TbInspirationWebSubSubscription subscription(String status) {
        TbInspirationWebSubSubscription subscription = new TbInspirationWebSubSubscription();
        subscription.setId(81L);
        subscription.setChannelId(71L);
        subscription.setHubUrl("https://hub.example.com/");
        subscription.setTopicUrl("https://source.example.com/feed");
        subscription.setCallbackKey("0123456789abcdef0123456789abcdef");
        subscription.setSecretRef("derived-hmac-sha256:v1:0123456789abcdef0123456789abcdef");
        subscription.setStatus(status);
        subscription.setVerificationStatus("unverified");
        subscription.setFailureCount(0);
        return subscription;
    }

    private HotspotFetchResult fetchResult(String diagnosticJson) {
        return new HotspotFetchResult(
                "feed-channel",
                "Feed Channel",
                Instant.now().toString(),
                List.of(),
                "java-adapter-v2",
                "v1",
                "",
                "{}",
                "{}",
                false,
                false,
                "",
                "",
                "",
                "",
                diagnosticJson
        );
    }

    private record Fixture(
            TbInspirationWebSubSubscriptionMapper subscriptionMapper,
            TbInspirationChannelMapper channelMapper,
            TbInspirationUserFollowMapper followMapper,
            HotspotWebSubSecretProvider secretProvider,
            HotspotWebSubHubClient hubClient,
            HotspotWebSubProperties properties,
            HotspotWebSubLifecycleService service
    ) {
    }
}
