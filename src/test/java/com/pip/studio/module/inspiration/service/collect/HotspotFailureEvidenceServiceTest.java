package com.pip.studio.module.inspiration.service.collect;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.config.HotspotFetchProperties;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.material.service.ObjectStorageService;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 热点失败证据脱敏、加密和私有来源隔离测试。
 */
class HotspotFailureEvidenceServiceTest {

    @Test
    void publicFailureEvidenceIsRedactedEncryptedAndReplayable() {
        ObjectStorageService storageService = mock(ObjectStorageService.class);
        HotspotFetchProperties properties = enabledProperties();
        AtomicReference<byte[]> encryptedBytes = new AtomicReference<>();
        when(storageService.uploadDeduplicatedBytes(
                eq(BasicConstant.SYSTEM_WORKSPACE_ID),
                eq("hotspot/failure-evidence"),
                any(),
                eq(".evidence"),
                eq("application/octet-stream"),
                any()
        )).thenAnswer(invocation -> {
            byte[] bytes = invocation.getArgument(5);
            encryptedBytes.set(bytes.clone());
            String hash = invocation.getArgument(2);
            return new ObjectStorageService.StoredObject(
                    ObjectStorageService.STORAGE_KIND,
                    "pipfile/" + BasicConstant.SYSTEM_WORKSPACE_ID
                            + "/hotspot/failure-evidence/2026/07/15/" + hash + ".evidence",
                    "",
                    hash + ".evidence",
                    "application/octet-stream",
                    (long) bytes.length,
                    "encrypted-checksum"
            );
        });
        Clock clock = Clock.fixed(Instant.parse("2026-07-15T00:00:00Z"), ZoneOffset.UTC);
        HotspotFailureEvidenceService service = new HotspotFailureEvidenceService(
                storageService,
                properties,
                clock
        );
        byte[] payload = """
                {
                  "title": "Public failed payload",
                  "token": "secret-token-value",
                  "nested": {
                    "password": "secret-password"
                  },
                  "url": "https://fixture.example/item?access_token=query-secret"
                }
                """.getBytes(StandardCharsets.UTF_8);

        HotspotFailureEvidenceService.EvidenceMetadata metadata = service.capture(
                publicChannel(),
                payload,
                "application/json; charset=UTF-8"
        );

        assertThat(metadata.available()).isTrue();
        assertThat(metadata.storageKey()).startsWith("pipfile/" + BasicConstant.SYSTEM_WORKSPACE_ID + "/");
        assertThat(metadata.payloadHash()).hasSize(64);
        assertThat(metadata.contentType()).isEqualTo("application/json");
        assertThat(metadata.expiresAt()).isEqualTo("2026-07-16T00:00:00Z");
        assertThat(metadata.diagnosticJson())
                .contains("failureEvidence", "storageKey", "payloadHash", "sizeBytes", "contentType", "expiresAt")
                .doesNotContain("secret-token-value", "secret-password", "query-secret");
        assertThat(encryptedBytes.get()).isNotNull().isNotEqualTo(payload);
        assertThat(new String(encryptedBytes.get(), StandardCharsets.ISO_8859_1))
                .doesNotContain("secret-token-value", "secret-password", "query-secret");

        when(storageService.readTrustedBytes(metadata.storageKey(), 525312L))
                .thenReturn(encryptedBytes.get());
        byte[] decrypted = service.readDecryptedEvidence(metadata.storageKey());
        JsonNode sanitized = JsonPayloads.parseJson(new String(decrypted, StandardCharsets.UTF_8));
        assertThat(sanitized.path("title").asText()).isEqualTo("Public failed payload");
        assertThat(sanitized.path("token").asText()).isEqualTo("[REDACTED]");
        assertThat(sanitized.path("nested").path("password").asText()).isEqualTo("[REDACTED]");
        assertThat(sanitized.path("url").asText()).doesNotContain("query-secret");
    }

    @Test
    void privateOrCredentialedSourcesNeverPersistPayload() {
        ObjectStorageService storageService = mock(ObjectStorageService.class);
        HotspotFailureEvidenceService service = new HotspotFailureEvidenceService(
                storageService,
                enabledProperties(),
                Clock.systemUTC()
        );
        TbInspirationChannel privateChannel = publicChannel();
        privateChannel.setSourceScope("workspace");
        privateChannel.setWorkspaceId(100L);

        HotspotFailureEvidenceService.EvidenceMetadata privateMetadata = service.capture(
                privateChannel,
                "{}".getBytes(StandardCharsets.UTF_8),
                "application/json"
        );
        TbInspirationChannel credentialedChannel = publicChannel();
        credentialedChannel.setAuthMode("token");
        credentialedChannel.setCredentialProfileKey("credential-1");
        HotspotFailureEvidenceService.EvidenceMetadata credentialedMetadata = service.capture(
                credentialedChannel,
                "{}".getBytes(StandardCharsets.UTF_8),
                "application/json"
        );

        assertThat(privateMetadata.available()).isFalse();
        assertThat(credentialedMetadata.available()).isFalse();
        verify(storageService, never()).uploadDeduplicatedBytes(
                anyLong(),
                any(),
                any(),
                any(),
                any(),
                any()
        );
    }

    @Test
    void disabledOrOversizedEvidenceDegradesWithoutStorageWrites() {
        ObjectStorageService storageService = mock(ObjectStorageService.class);
        HotspotFetchProperties disabled = new HotspotFetchProperties();
        disabled.setFailureEvidenceEnabled(false);
        HotspotFailureEvidenceService disabledService = new HotspotFailureEvidenceService(
                storageService,
                disabled,
                Clock.systemUTC()
        );

        assertThat(disabledService.capture(
                publicChannel(),
                "{}".getBytes(StandardCharsets.UTF_8),
                "application/json"
        ).available()).isFalse();

        HotspotFailureEvidenceService enabledService = new HotspotFailureEvidenceService(
                storageService,
                enabledProperties(),
                Clock.systemUTC()
        );
        assertThat(enabledService.capture(
                publicChannel(),
                new byte[512 * 1024 + 1],
                "application/json"
        ).available()).isFalse();
        verify(storageService, never()).uploadDeduplicatedBytes(
                anyLong(),
                any(),
                any(),
                any(),
                any(),
                any()
        );
    }

    private HotspotFetchProperties enabledProperties() {
        HotspotFetchProperties properties = new HotspotFetchProperties();
        properties.setFailureEvidenceEnabled(true);
        properties.setFailureEvidenceEncryptionKey("fixture-evidence-key-with-sufficient-entropy");
        return properties;
    }

    private TbInspirationChannel publicChannel() {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(1L);
        channel.setSourceScope("system");
        channel.setWorkspaceId(null);
        channel.setAuthMode("none");
        channel.setCredentialProfileKey("");
        channel.setConfigJson("""
                {
                  "feedUrl": "https://fixture.example/feed.xml",
                  "headers": {
                    "Accept": "application/rss+xml"
                  }
                }
                """);
        return channel;
    }
}
