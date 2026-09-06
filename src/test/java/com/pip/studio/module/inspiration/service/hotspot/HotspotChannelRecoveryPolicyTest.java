package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationCollectRecord;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotChannelRecoveryPolicyTest {
    private final HotspotChannelRecoveryPolicy policy = new HotspotChannelRecoveryPolicy();
    private final LocalDateTime now = LocalDateTime.of(2026, 9, 5, 0, 0);

    @Test
    void activeRunKeepsItsFrozenRetryPolicyWhenCurrentSettingsChange() {
        var config = org.mockito.Mockito.mock(com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService.class);
        policy.setConfigService(config);
        var channel = channel();
        var run = run(1L);
        run.setExecutionSnapshotJson("""
                {"profiles":{"collection":{"config":{"channelRecovery":{"retryDelaysSeconds":[120]}}}}}
                """);
        assertThat(policy.failed(channel, run, now, 0)).isBetween(120, 132);
        policy.failed(channel, run, now.plusMinutes(3), 0);
        assertThat(channel.getRecoveryStatus()).isEqualTo("pending_operator");
        org.mockito.Mockito.verifyNoInteractions(config);
    }

    @Test
    void boundedHealingEscalatesThenOnlyAssociatedRepairCanRecover() {
        var channel = channel();
        var run = run(1L);
        for (int attempt = 0; attempt < 4; attempt++) {
            int delay = policy.failed(channel, run, now, 0);
            int base = HotspotChannelRecoveryPolicy.DEFAULT_DELAYS.get(attempt);
            assertThat(delay).isBetween(base, base + base / 10);
            assertThat(channel.getRecoveryStatus()).isEqualTo("self_healing");
            assertThat(channel.getManualRequired()).isFalse();
        }
        String incident = channel.getRecoveryIncidentId();
        policy.failed(channel, run, now, 0);
        assertThat(channel.getRecoveryStatus()).isEqualTo("pending_operator");
        assertThat(channel.getManualRequired()).isTrue();
        assertThat(channel.getLifecycleStatus()).isEqualTo("active");
        policy.succeeded(channel, run);
        assertThat(channel.getManualRequired()).isTrue();
        associateRepair(channel, 2L);
        policy.failed(channel, run(2L), now, 0);
        assertThat(channel.getRecoveryStatus()).isEqualTo("pending_it");
        policy.succeeded(channel, run(2L));
        assertThat(channel.getRecoveryStatus()).isEqualTo("observing");
        assertThat(channel.getManualRequired()).isFalse();
        policy.failed(channel, run(3L), now, 0);
        assertThat(channel.getRecoveryStatus()).isEqualTo("pending_it");
        assertThat(channel.getRecoveryIncidentId()).isEqualTo(incident);
        associateRepair(channel, 4L);
        policy.succeeded(channel, run(4L));
        policy.succeeded(channel, run(5L));
        assertThat(channel.getRecoveryStatus()).isEqualTo("healthy");
        policy.failed(channel, run(6L), now.plusDays(1), 0);
        assertThat(channel.getRecoveryIncidentId()).isNotEqualTo(incident);
        assertThat(channel.getRecoveryRepairJobId()).isNull();
        assertThat(channel.getRecoveryFailureCount()).isEqualTo(1);
    }

    @Test
    void transientHealingObservesAndHonorsRetryAfterButPermanentFailuresDoNotLoop() {
        var channel = channel();
        var run = run(1L);
        assertThat(policy.failed(channel, run, now, 7200)).isBetween(7200, 7920);
        policy.succeeded(channel, run);
        assertThat(channel.getRecoveryStatus()).isEqualTo("observing");
        policy.succeeded(channel, run(2L));
        assertThat(channel.getRecoveryStatus()).isEqualTo("healthy");
        run.setDiagnosticJson("{\"statusCode\":403}");
        policy.failed(channel, run, now, 0);
        assertThat(channel.getRecoveryStatus()).isEqualTo("pending_operator");
    }

    @Test
    void repairNeverOverridesPauseComplianceOrChangedConfiguration() {
        for (String condition : new String[]{"paused", "blocked", "changed"}) {
            var channel = channel();
            channel.setManualRequired(true);
            channel.setRecoveryStatus("pending_it");
            associateRepair(channel, 1L);
            switch (condition) {
                case "paused" -> channel.setLifecycleStatus("paused");
                case "blocked" -> channel.setComplianceStatus("blocked");
                default -> channel.setSourceUrl("https://example.com/new.xml");
            }
            policy.succeeded(channel, run(1L));
            assertThat(channel.getRecoveryStatus()).isEqualTo("pending_it");
            assertThat(channel.getManualRequired()).isTrue();
        }
        var manual = channel();
        manual.setCollectPolicy("manual");
        policy.failed(manual, run(1L), now, 0);
        assertThat(manual.getRecoveryStatus()).isEqualTo("pending_operator");
    }

    private void associateRepair(TbInspirationChannel channel, long jobId) {
        channel.setRecoveryRepairJobId(jobId);
        channel.setRecoveryRepairConfigHash(HotspotChannelRecoveryPolicy.configFingerprint(channel));
    }

    private TbInspirationChannel channel() {
        var channel = new TbInspirationChannel();
        channel.setRecoveryStatus("healthy");
        channel.setLifecycleStatus("active");
        channel.setConfigStatus("ready");
        channel.setComplianceStatus("allowed");
        channel.setCollectPolicy("always");
        channel.setManualRequired(false);
        return channel;
    }

    private TbInspirationCollectRecord run(long jobId) {
        var run = new TbInspirationCollectRecord();
        run.setJobId(jobId);
        return run;
    }
}
