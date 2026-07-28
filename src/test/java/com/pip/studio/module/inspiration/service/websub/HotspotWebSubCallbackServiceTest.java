package com.pip.studio.module.inspiration.service.websub;

import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationWebSubSubscription;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationUserFollowMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationWebSubSubscriptionMapper;
import com.pip.studio.module.inspiration.model.vo.HotspotRefreshVO;
import com.pip.studio.module.inspiration.service.collect.HotspotRefreshOrchestrationService;
import org.junit.jupiter.api.Test;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HotspotWebSubCallbackServiceTest {

    @Test
    void validSignedNotificationIsRateLimitedReplayProtectedAndSubmittedAsWebSubJob() throws Exception {
        Fixture fixture = fixture();
        byte[] body = "<feed><entry><title>changed</title></entry></feed>"
                .getBytes(StandardCharsets.UTF_8);
        String signature = hmacSignature(
                fixture.secretProvider.resolveSecret(fixture.subscription.getSecretRef()),
                body
        );

        HotspotWebSubCallbackService.CallbackResult result = fixture.service.acceptNotification(
                fixture.subscription.getCallbackKey(),
                body,
                signature,
                ""
        );

        assertThat(result.statusCode()).isEqualTo(204);
        verify(fixture.refreshService).submitWebSubSourceRefreshJob(
                eq(fixture.channel.getChannelKey()),
                anyString()
        );
        verify(fixture.subscriptionMapper).markCallbackAccepted(
                eq(fixture.subscription.getId()),
                any(),
                anyString()
        );
        verify(fixture.replayBucket).trySet(
                "processing",
                600L,
                java.util.concurrent.TimeUnit.SECONDS
        );
    }

    @Test
    void invalidSignatureDoesNotTouchJobOrReplayState() {
        Fixture fixture = fixture();

        HotspotWebSubCallbackService.CallbackResult result = fixture.service.acceptNotification(
                fixture.subscription.getCallbackKey(),
                "body".getBytes(StandardCharsets.UTF_8),
                "sha256=deadbeef",
                ""
        );

        assertThat(result.statusCode()).isEqualTo(401);
        verify(fixture.refreshService, never()).submitWebSubSourceRefreshJob(anyString(), anyString());
        verify(fixture.replayBucket, never()).trySet(
                anyString(),
                anyLong(),
                any(java.util.concurrent.TimeUnit.class)
        );
    }

    @Test
    void duplicatePayloadReturnsSuccessWithoutSubmittingAnotherJob() throws Exception {
        Fixture fixture = fixture();
        when(fixture.replayBucket.trySet(
                anyString(),
                anyLong(),
                any(java.util.concurrent.TimeUnit.class)
        )).thenReturn(false);
        byte[] body = "same".getBytes(StandardCharsets.UTF_8);
        String signature = hmacSignature(
                fixture.secretProvider.resolveSecret(fixture.subscription.getSecretRef()),
                body
        );

        HotspotWebSubCallbackService.CallbackResult result = fixture.service.acceptNotification(
                fixture.subscription.getCallbackKey(),
                body,
                signature,
                ""
        );

        assertThat(result.statusCode()).isEqualTo(204);
        verify(fixture.refreshService, never()).submitWebSubSourceRefreshJob(anyString(), anyString());
    }

    @Test
    void subscribeVerificationPersistsLeaseAndEchoesChallenge() {
        Fixture fixture = fixture();
        fixture.subscription.setStatus("subscribing");
        fixture.subscription.setVerificationStatus("pending");
        when(fixture.subscriptionMapper.confirmSubscription(
                eq(fixture.subscription.getId()),
                eq(fixture.subscription.getTopicUrl()),
                eq(3600),
                any(LocalDateTime.class),
                any(LocalDateTime.class),
                any(LocalDateTime.class),
                anyString()
        )).thenReturn(1);

        HotspotWebSubCallbackService.VerificationResult result = fixture.service.verify(
                fixture.subscription.getCallbackKey(),
                "subscribe",
                fixture.subscription.getTopicUrl(),
                "challenge-token",
                3600,
                ""
        );

        assertThat(result.statusCode()).isEqualTo(200);
        assertThat(result.responseBody()).isEqualTo("challenge-token");
        verify(fixture.subscriptionMapper).confirmSubscription(
                eq(fixture.subscription.getId()),
                eq(fixture.subscription.getTopicUrl()),
                eq(3600),
                any(LocalDateTime.class),
                any(LocalDateTime.class),
                any(LocalDateTime.class),
                anyString()
        );
    }

    @Test
    void validNotificationOverRateLimitDoesNotReserveReplayOrSubmitJob() throws Exception {
        Fixture fixture = fixture();
        when(fixture.rateCounter.incrementAndGet()).thenReturn(121L);
        byte[] body = "rate-limited".getBytes(StandardCharsets.UTF_8);
        String signature = hmacSignature(
                fixture.secretProvider.resolveSecret(fixture.subscription.getSecretRef()),
                body
        );

        HotspotWebSubCallbackService.CallbackResult result = fixture.service.acceptNotification(
                fixture.subscription.getCallbackKey(),
                body,
                signature,
                ""
        );

        assertThat(result.statusCode()).isEqualTo(429);
        verify(fixture.replayBucket, never()).trySet(
                anyString(),
                anyLong(),
                any(java.util.concurrent.TimeUnit.class)
        );
        verify(fixture.refreshService, never()).submitWebSubSourceRefreshJob(anyString(), anyString());
    }

    private Fixture fixture() {
        HotspotWebSubProperties properties = new HotspotWebSubProperties();
        properties.setEnabled(true);
        properties.setCallbackBaseUrl("https://studio.example.com/pip");
        properties.setSecretKeyId("v1");
        properties.setSecretMasterKey("websub-master-key-12345678901234567890");
        properties.setReplayWindowSeconds(600);
        properties.setCallbackRateLimitPerMinute(120);
        HotspotWebSubSecretProvider secretProvider = new HotspotWebSubSecretProvider(properties);
        TbInspirationWebSubSubscriptionMapper subscriptionMapper =
                mock(TbInspirationWebSubSubscriptionMapper.class);
        TbInspirationChannelMapper channelMapper = mock(TbInspirationChannelMapper.class);
        TbInspirationUserFollowMapper followMapper =
                mock(TbInspirationUserFollowMapper.class);
        HotspotWebSubLifecycleService lifecycleService = mock(HotspotWebSubLifecycleService.class);
        HotspotRefreshOrchestrationService refreshService = mock(HotspotRefreshOrchestrationService.class);
        ObjectProvider<RedissonClient> provider = mock(ObjectProvider.class);
        RedissonClient redisson = mock(RedissonClient.class);
        RAtomicLong rateCounter = mock(RAtomicLong.class);
        RBucket<String> replayBucket = mock(RBucket.class);
        TbInspirationWebSubSubscription subscription = subscription();
        TbInspirationChannel channel = channel();

        when(subscriptionMapper.selectOne(any())).thenReturn(subscription);
        when(channelMapper.selectById(channel.getId())).thenReturn(channel);
        when(provider.getIfAvailable()).thenReturn(redisson);
        when(redisson.getAtomicLong(anyString())).thenReturn(rateCounter);
        when(rateCounter.incrementAndGet()).thenReturn(1L);
        when(redisson.<String>getBucket(anyString())).thenReturn(replayBucket);
        when(replayBucket.trySet(
                anyString(),
                anyLong(),
                any(java.util.concurrent.TimeUnit.class)
        )).thenReturn(true);
        when(refreshService.submitWebSubSourceRefreshJob(anyString(), anyString()))
                .thenReturn(HotspotRefreshVO.builder()
                        .ok(true)
                        .jobId(201L)
                        .jobStatus("queued")
                        .build());

        HotspotWebSubCallbackService service = new HotspotWebSubCallbackService(
                subscriptionMapper,
                channelMapper,
                followMapper,
                secretProvider,
                lifecycleService,
                properties,
                refreshService,
                provider
        );
        return new Fixture(
                service,
                secretProvider,
                subscriptionMapper,
                refreshService,
                rateCounter,
                replayBucket,
                subscription,
                channel
        );
    }

    private TbInspirationWebSubSubscription subscription() {
        TbInspirationWebSubSubscription subscription = new TbInspirationWebSubSubscription();
        subscription.setId(81L);
        subscription.setChannelId(71L);
        subscription.setCallbackKey("0123456789abcdef0123456789abcdef");
        subscription.setSecretRef(
                "derived-hmac-sha256:v1:0123456789abcdef0123456789abcdef"
        );
        subscription.setHubUrl("https://hub.example.com/");
        subscription.setTopicUrl("https://source.example.com/feed");
        subscription.setStatus("subscribed");
        subscription.setVerificationStatus("verified");
        return subscription;
    }

    private TbInspirationChannel channel() {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(71L);
        channel.setChannelKey("feed-channel");
        channel.setSourceKind("rss");
        channel.setSubscriptionEnabled(true);
        channel.setCollectMode("rss");
        channel.setEntryType("executable_channel");
        channel.setLifecycleStatus("active");
        channel.setConfigStatus("ready");
        channel.setComplianceStatus("allowed");
        channel.setCollectPolicy("always");
        channel.setManualRequired(false);
        return channel;
    }

    private String hmacSignature(String secret, byte[] body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(body));
    }

    private record Fixture(
            HotspotWebSubCallbackService service,
            HotspotWebSubSecretProvider secretProvider,
            TbInspirationWebSubSubscriptionMapper subscriptionMapper,
            HotspotRefreshOrchestrationService refreshService,
            RAtomicLong rateCounter,
            RBucket<String> replayBucket,
            TbInspirationWebSubSubscription subscription,
            TbInspirationChannel channel
    ) {
    }
}
