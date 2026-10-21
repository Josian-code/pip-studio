package com.pip.studio.module.inspiration.service.ops;

import org.junit.jupiter.api.Test;
import org.redisson.api.BatchOptions;
import org.redisson.api.RBatch;
import org.redisson.api.RBucketAsync;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class InspirationExpiredItemMarkerServiceTest {
    @Test
    @SuppressWarnings("unchecked")
    void boundsPipelineAndKeepsTtlWhileAFailedBatchDoesNotStopLaterMarkers() {
        ObjectProvider<RedissonClient> provider = mock(ObjectProvider.class);
        RedissonClient client = mock(RedissonClient.class);
        when(provider.getIfAvailable()).thenReturn(client);
        List<RBatch> batches = new ArrayList<>();
        List<RBucketAsync<Object>> buckets = new ArrayList<>();
        when(client.createBatch(any(BatchOptions.class))).thenAnswer(call -> {
            RBatch batch = mock(RBatch.class);
            RBucketAsync<Object> bucket = mock(RBucketAsync.class);
            when(batch.getBucket(anyString())).thenReturn(bucket);
            if (batches.isEmpty()) when(batch.execute()).thenThrow(new IllegalStateException("redis unavailable"));
            batches.add(batch);
            buckets.add(bucket);
            return batch;
        });
        var ids = new ArrayList<>(LongStream.rangeClosed(1, 501).boxed().toList());
        ids.add(null);
        assertThatCode(() -> new InspirationExpiredItemMarkerService(provider).markExpired(ids)).doesNotThrowAnyException();
        verify(client, times(3)).createBatch(any(BatchOptions.class));
        for (int index = 0; index < 3; index++) {
            verify(buckets.get(index), times(index < 2 ? 200 : 101)).setAsync("expired", Duration.ofDays(7));
            verify(batches.get(index)).execute();
        }
        verify(client, never()).getBucket(anyString());
    }
}
