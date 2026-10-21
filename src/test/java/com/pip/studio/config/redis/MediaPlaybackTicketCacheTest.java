package com.pip.studio.config.redis;

import com.pip.studio.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class MediaPlaybackTicketCacheTest {
    @Test
    @SuppressWarnings("unchecked")
    void usesSharedFixedTtlAndRejectsMissingOrMalformedTicket() {
        var provider = (ObjectProvider<RedissonClient>) mock(ObjectProvider.class);
        var redis = mock(RedissonClient.class);
        var bucket = (RBucket<MediaPlaybackTicketCache.Grant>) mock(RBucket.class);
        when(provider.getIfAvailable()).thenReturn(redis);
        when(redis.<MediaPlaybackTicketCache.Grant>getBucket(anyString(), eq(MediaPlaybackTicketCache.CODEC))).thenReturn(bucket);
        var cache = new MediaPlaybackTicketCache(provider);
        var grant = new MediaPlaybackTicketCache.Grant(10L, 20L, 30L, "video");
        String ticket = cache.issue(grant);
        verify(redis).getBucket(RedisConstant.INSPIRATION_MEDIA_TICKET + ticket, MediaPlaybackTicketCache.CODEC);
        verify(bucket).set(grant, MediaPlaybackTicketCache.TTL);
        when(bucket.get()).thenReturn(grant, null);
        assertThat(cache.require(ticket)).isEqualTo(grant);
        assertThatThrownBy(() -> cache.require(ticket)).isInstanceOf(BusinessException.class);
        clearInvocations(redis);
        assertThatThrownBy(() -> cache.require("../../any-key")).isInstanceOf(BusinessException.class);
        verifyNoInteractions(redis);
    }

    @Test
    void grantRoundTripsThroughProjectRedisCodec() throws Exception {
        var codec = MediaPlaybackTicketCache.CODEC;
        var grant = new MediaPlaybackTicketCache.Grant(10L, 20L, 30L, "video");
        var buffer = codec.getValueEncoder().encode(grant);
        try {
            assertThat(codec.getValueDecoder().decode(buffer, null)).isEqualTo(grant);
        } finally {
            buffer.release();
        }
    }
}
