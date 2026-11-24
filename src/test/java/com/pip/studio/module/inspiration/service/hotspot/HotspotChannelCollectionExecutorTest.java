package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationCollectRecord;
import com.pip.studio.module.inspiration.model.dto.HotspotCollectExecutionContext;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.inspiration.service.ops.HotspotRealtimeCacheWriter;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class HotspotChannelCollectionExecutorTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void failureAndCancellationResponsesIncludeCommittedBatches(boolean cancel) {
        var channel = new TbInspirationChannel();
        channel.setId(71L);
        channel.setChannelKey("feed");
        channel.setHotlistEnabled(false);
        var run = new TbInspirationCollectRecord();
        run.setId(81L);
        var persistence = mock(HotspotPersistenceService.class);
        var fetch = mock(HotspotChannelFetchService.class);
        var locks = mock(HotspotCollectLockService.class);
        var cache = mock(HotspotRealtimeCacheWriter.class);
        var canceled = new AtomicBoolean();
        var committed = new HotspotPersistenceService.PersistResult(200, 200, 0, 200, 0, 0, 0, 0, 0, 200, 1200L);
        when(locks.acquire(eq(channel), anyInt())).thenReturn(new HotspotCollectLockService.LockHandle(true, null));
        when(persistence.startRun(eq(channel), any())).thenReturn(run);
        when(fetch.fetch(channel)).thenReturn(new HotspotFetchResult("feed", "Feed", "", List.of(),
                false, false, "", "", "", "digest", "{}"));
        when(persistence.persistFetchedItems(eq(channel), eq(run), anyList(), eq(false))).thenAnswer(invocation -> {
            canceled.set(cancel);
            throw new IllegalStateException("second batch failed");
        });
        if (cancel) {
            when(persistence.markRunCanceled(eq(run), any(), isNull(), anyString())).thenReturn(committed);
        } else {
            when(persistence.markRunFailed(eq(run), anyString(), anyString(), eq(0), eq("{}"), any(HotspotFetchResult.class)))
                    .thenReturn(committed);
            when(cache.channelRefreshIssue(any(), anyString(), anyString())).thenReturn(Map.of());
        }
        var executor = new HotspotChannelCollectionExecutor(persistence, fetch, mock(HotspotChannelConfigGuard.class),
                locks, new HotspotCollectStageExecutor(), new HotspotCollectResultAssembler(), cache);

        var result = executor.execute(channel, new HotspotCollectExecutionContext(100L, 200L, 300L, "schedule"), canceled::get);

        assertThat(result.getCount()).isEqualTo(200);
        assertThat(result.getRefreshedCount()).isEqualTo(200);
        assertThat(result.getTrendPointCount()).isEqualTo(200);
        assertThat(result.getCanceled()).isEqualTo(cancel);
        assertThat(result.getPartial()).isTrue();
        assertThat(result.getFailedCount()).isEqualTo(cancel ? 0 : 1);
        verify(persistence, never()).markRunSuccess(any(), any(), anyBoolean(), any());
    }
}
