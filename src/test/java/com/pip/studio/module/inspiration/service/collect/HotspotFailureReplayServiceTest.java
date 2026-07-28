package com.pip.studio.module.inspiration.service.collect;

import com.pip.studio.module.external.hotspot.HotspotOfflineReplayEngine;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationCollectRecord;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotFailureReplayDTO;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 热点失败证据按采集记录离线回放测试。
 */
class HotspotFailureReplayServiceTest {

    @Test
    void replayCollectRecordUsesStoredSnapshotWithoutNetworkAccess() {
        TbInspirationCollectRecord record = new TbInspirationCollectRecord();
        record.setId(7001L);
        record.setChannelId(71L);
        record.setCollectMode("rss");
        record.setDiagnosticJson("""
                {
                  "failureEvidence": {
                    "storageKey": "pipfile/1/hotspot/failure-evidence/evidence.evidence",
                    "contentType": "application/rss+xml"
                  }
                }
                """);
        record.setExecutionSnapshotJson("""
                {
                  "channel": {
                    "config": {
                      "feedUrl": "https://fixture.example/feed.xml",
                      "sourceName": "Fixture Feed",
                      "sourceTopN": 20
                    }
                  }
                }
                """);

        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(71L);
        channel.setChannelKey("fixture-feed");
        channel.setChannelName("Fixture Feed");
        channel.setCollectMode("rss");
        channel.setHomeUrl("https://fixture.example/");
        channel.setSourceUrl("https://fixture.example/feed.xml");
        channel.setConfigJson("{}");

        HotspotFailureEvidenceService evidenceService = mock(HotspotFailureEvidenceService.class);
        TbInspirationCollectRecordMapper collectRecordMapper = mock(TbInspirationCollectRecordMapper.class);
        TbInspirationChannelMapper channelMapper = mock(TbInspirationChannelMapper.class);
        when(collectRecordMapper.selectById(7001L)).thenReturn(record);
        when(channelMapper.selectById(71L)).thenReturn(channel);
        when(evidenceService.readDecryptedEvidence(
                "pipfile/1/hotspot/failure-evidence/evidence.evidence"
        )).thenReturn("""
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <title>Fixture Feed</title>
                    <link>https://fixture.example/</link>
                    <description>Fixture</description>
                    <item>
                      <guid>fixture-1</guid>
                      <title>Recovered fixture title</title>
                      <link>https://fixture.example/posts/1</link>
                      <pubDate>Wed, 15 Jul 2026 06:00:00 GMT</pubDate>
                    </item>
                  </channel>
                </rss>
                """.getBytes(StandardCharsets.UTF_8));

        HotspotFailureReplayService service = new HotspotFailureReplayService(
                evidenceService,
                new HotspotOfflineReplayEngine(),
                collectRecordMapper,
                channelMapper
        );

        HotspotFailureReplayDTO result = service.replayCollectRecord(7001L, "current");

        assertThat(result.getSuccess()).isTrue();
        assertThat(result.getNetworkAccessed()).isFalse();
        assertThat(result.getItemCount()).isEqualTo(1);
        assertThat(result.getSampleTitles()).containsExactly("Recovered fixture title");
        assertThat(result.getDiagnosticJson())
                .contains("\"offline\":true")
                .contains("\"networkAccessed\":false");
        verify(evidenceService).readDecryptedEvidence(
                "pipfile/1/hotspot/failure-evidence/evidence.evidence"
        );
    }
}
