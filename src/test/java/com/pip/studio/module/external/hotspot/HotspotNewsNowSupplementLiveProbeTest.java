package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.config.HotspotFetchProperties;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * NewsNow 补充来源真实联网验证。默认跳过，仅在显式开启时读取开发数据库并调用生产采集链路。
 */
class HotspotNewsNowSupplementLiveProbeTest {

    private static final long FIRST_CHANNEL_ID = 1101000000003110L;
    private static final long LAST_CHANNEL_ID = 1101000000003124L;
    private static final int EXPECTED_CHANNEL_COUNT = 15;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Test
    void verifiesNewsNowSupplementChannelsThroughProductionFetchRuntime() throws Exception {
        Assumptions.assumeTrue(
                Boolean.getBoolean("hotspot.newsNowSupplementLiveProbe"),
                "set -Dhotspot.newsNowSupplementLiveProbe=true to run the bounded live probe"
        );

        List<HotspotInventoryLiveProbeRunner.DatabaseChannelConfig> channels = loadChannels();
        assertThat(channels).hasSize(EXPECTED_CHANNEL_COUNT);

        HotspotFetchProperties properties = new HotspotFetchProperties();
        properties.setProxyHost(propertyOrEnvironment(
                "hotspot.newsNowSupplementLiveProbe.proxyHost",
                "HOTSPOT_FETCH_PROXY_HOST",
                ""
        ));
        properties.setProxyPort(parseInt(propertyOrEnvironment(
                "hotspot.newsNowSupplementLiveProbe.proxyPort",
                "HOTSPOT_FETCH_PROXY_PORT",
                "0"
        )));
        properties.setAllowFakeIpNetwork(Boolean.parseBoolean(propertyOrEnvironment(
                "hotspot.newsNowSupplementLiveProbe.allowFakeIpNetwork",
                "HOTSPOT_FETCH_ALLOW_FAKE_IP_NETWORK",
                "true"
        )));

        Map<String, HotspotInventoryLiveProbeRunner.DatabaseChannelConfig> channelMap = new LinkedHashMap<>();
        channels.forEach(channel -> channelMap.put(channel.channelKey(), channel));
        List<ProbeOutcome> outcomes = new ArrayList<>(channels.size());
        try (HotspotInventoryLiveProbeRunner.ProductionProbeFetcher fetcher =
                     new HotspotInventoryLiveProbeRunner.ProductionProbeFetcher(
                             new HotspotFetchClient(properties),
                             channelMap
                     )) {
            for (HotspotInventoryLiveProbeRunner.DatabaseChannelConfig channel : channels) {
                outcomes.add(probe(fetcher, channel));
            }
        }

        writeResults(outcomes);
        printResults(outcomes);
        assertThat(outcomes).hasSize(EXPECTED_CHANNEL_COUNT);
    }

    private ProbeOutcome probe(
            HotspotInventoryLiveProbeRunner.ProductionProbeFetcher fetcher,
            HotspotInventoryLiveProbeRunner.DatabaseChannelConfig channel
    ) {
        long startedNanos = System.nanoTime();
        String startedAt = Instant.now().toString();
        try {
            HotspotInventoryLiveProbeRunner.ProbeAttempt attempt = fetcher.fetch(target(channel), 5);
            HotspotInventoryLiveProbeRunner.FailureClassification classification =
                    attempt.itemCount() <= 0
                            && !attempt.notModified()
                            && !attempt.errorCode().isBlank()
                            ? HotspotInventoryLiveProbeRunner.classifyFailure(
                            attempt.statusCode(),
                            parseInt(attempt.errorCode()),
                            attempt.message(),
                            null
                    )
                            : null;
            String status = classification != null
                    ? classification.status()
                    : attempt.itemCount() > 0
                    ? (attempt.partial() ? "PASS_WITH_FALLBACK" : "PASS")
                    : (attempt.notModified() ? "PASS_WITH_FALLBACK" : "UPSTREAM_EMPTY");
            String reasonCode = classification != null
                    ? classification.reasonCode()
                    : attempt.itemCount() > 0
                    ? (attempt.partial() ? "items_parsed_with_fallback" : "items_parsed")
                    : (attempt.notModified() ? "not_modified" : "no_usable_items");
            return outcome(
                    channel,
                    status,
                    reasonCode,
                    attempt.statusCode(),
                    attempt.itemCount(),
                    attempt.errorCode(),
                    attempt.message(),
                    attempt.fieldCoverageJson(),
                    attempt.adapterVersion(),
                    attempt.configVersion(),
                    startedAt,
                    elapsedMillis(startedNanos)
            );
        } catch (HotspotFetchEvidenceException exception) {
            return failedOutcome(
                    channel,
                    exception.statusCode(),
                    exception.codeInt(),
                    exception.getMessage(),
                    exception,
                    startedAt,
                    startedNanos
            );
        } catch (BusinessException exception) {
            return failedOutcome(
                    channel,
                    0,
                    exception.getCodeInt() == null
                            ? Code.HOTSPOT_SOURCE_REQUEST_FAILED.getCode()
                            : exception.getCodeInt(),
                    exception.getMessage(),
                    exception,
                    startedAt,
                    startedNanos
            );
        } catch (Exception exception) {
            return failedOutcome(
                    channel,
                    0,
                    Code.HOTSPOT_REFRESH_FAILED.getCode(),
                    exception.getMessage(),
                    exception,
                    startedAt,
                    startedNanos
            );
        }
    }

    private ProbeOutcome failedOutcome(
            HotspotInventoryLiveProbeRunner.DatabaseChannelConfig channel,
            int statusCode,
            int errorCode,
            String message,
            Throwable error,
            String startedAt,
            long startedNanos
    ) {
        HotspotInventoryLiveProbeRunner.FailureClassification classification =
                HotspotInventoryLiveProbeRunner.classifyFailure(
                        statusCode,
                        errorCode,
                        message,
                        error
                );
        return outcome(
                channel,
                classification.status(),
                classification.reasonCode(),
                statusCode,
                0,
                String.valueOf(errorCode),
                oneLine(message),
                "{}",
                "",
                "",
                startedAt,
                elapsedMillis(startedNanos)
        );
    }

    private ProbeOutcome outcome(
            HotspotInventoryLiveProbeRunner.DatabaseChannelConfig channel,
            String status,
            String reasonCode,
            int statusCode,
            int itemCount,
            String errorCode,
            String message,
            String fieldCoverageJson,
            String adapterVersion,
            String configVersion,
            String startedAt,
            long latencyMillis
    ) {
        return new ProbeOutcome(
                "newsnow-supplement-live-probe-v1",
                channel.channelId(),
                channel.platformKey(),
                channel.channelKey(),
                channel.channelName(),
                channel.collectMode(),
                channel.adapterCode(),
                channel.sourceUrl(),
                status,
                reasonCode,
                Math.max(0, statusCode),
                Math.max(0, itemCount),
                Math.max(0L, latencyMillis),
                JsonPayloads.text(errorCode),
                oneLine(message),
                JsonPayloads.blankDefault(fieldCoverageJson, "{}"),
                JsonPayloads.text(adapterVersion),
                JsonPayloads.text(configVersion),
                "production-fetch-runtime-v2",
                startedAt,
                Instant.now().toString()
        );
    }

    private HotspotInventoryLiveProbeRunner.ProbeTarget target(
            HotspotInventoryLiveProbeRunner.DatabaseChannelConfig channel
    ) {
        return new HotspotInventoryLiveProbeRunner.ProbeTarget(
                "newsnow-supplement",
                channel.channelKey(),
                channel.sourceKind(),
                channel.channelName(),
                channel.collectMode(),
                channel.platformKey(),
                channel.channelKey(),
                channel.sourceUrl(),
                "NOT_TESTED",
                ""
        );
    }

    private List<HotspotInventoryLiveProbeRunner.DatabaseChannelConfig> loadChannels() throws Exception {
        String url = propertyOrEnvironment(
                "hotspot.newsNowSupplementLiveProbe.dbUrl",
                "DB_URL",
                "jdbc:postgresql://localhost:15432/pip_studio"
        );
        String username = propertyOrEnvironment(
                "hotspot.newsNowSupplementLiveProbe.dbUsername",
                "DB_USERNAME",
                "pip_studio"
        );
        String password = propertyOrEnvironment(
                "hotspot.newsNowSupplementLiveProbe.dbPassword",
                "DB_PASSWORD",
                "pip_studio_dev"
        );
        String sql = """
                SELECT c.f_channel_key AS inventory_key,
                       c.f_id AS channel_id,
                       p.f_platform_key AS platform_key,
                       c.f_channel_key AS channel_key,
                       c.f_channel_name AS channel_name,
                       c.f_collect_mode AS collect_mode,
                       c.f_adapter_code AS adapter_code,
                       c.f_source_url AS source_url,
                       c.f_home_url AS home_url,
                       c.f_config_hash AS config_hash,
                       c.f_config_json::text AS config_json,
                       c.f_source_kind AS source_kind,
                       c.f_hotlist_enabled AS hotlist_enabled,
                       c.f_subscription_enabled AS subscription_enabled,
                       COALESCE(NULLIF(c.f_region_override, ''), p.f_default_region, 'global') AS region,
                       COALESCE(NULLIF(c.f_language_override, ''), p.f_default_language, 'und') AS language,
                       COALESCE(NULLIF(c.f_timezone_override, ''), p.f_default_timezone, 'UTC') AS timezone
                FROM tb_inspiration_channel c
                JOIN tb_inspiration_platform p
                  ON p.f_id = c.f_platform_id
                 AND p.f_deleted = 0
                WHERE c.f_deleted = 0
                  AND c.f_id BETWEEN %d AND %d
                ORDER BY c.f_id
                """.formatted(FIRST_CHANNEL_ID, LAST_CHANNEL_ID);
        List<HotspotInventoryLiveProbeRunner.DatabaseChannelConfig> result = new ArrayList<>();
        Class.forName("org.postgresql.Driver");
        try (Connection connection = DriverManager.getConnection(url, username, password);
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(sql)) {
            while (rows.next()) {
                result.add(HotspotInventoryLiveProbeRunner.DatabaseChannelConfig.from(rows));
            }
        }
        return List.copyOf(result);
    }

    private void writeResults(List<ProbeOutcome> outcomes) throws Exception {
        String configuredOutput = System.getProperty(
                "hotspot.newsNowSupplementLiveProbe.output",
                ""
        ).strip();
        Path output = configuredOutput.isBlank()
                ? Path.of("target/hotspot-newsnow-supplement-live-probe.jsonl")
                : Path.of(configuredOutput).toAbsolutePath().normalize();
        Files.createDirectories(output.toAbsolutePath().getParent());
        List<String> lines = outcomes.stream()
                .map(this::toJson)
                .toList();
        Files.write(output, lines, StandardCharsets.UTF_8);
        System.out.println("newsnowLiveProbeOutput=" + output.toAbsolutePath().normalize());
    }

    private String toJson(ProbeOutcome outcome) {
        try {
            return OBJECT_MAPPER.writeValueAsString(outcome);
        } catch (Exception exception) {
            throw new IllegalStateException("cannot serialize NewsNow live probe outcome", exception);
        }
    }

    private void printResults(List<ProbeOutcome> outcomes) {
        System.out.println(
                "channelKey|mode|status|httpStatus|itemCount|latencyMillis|fieldCoverageJson|reasonCode|message"
        );
        outcomes.forEach(outcome -> System.out.println(String.join(
                "|",
                outcome.channelKey(),
                outcome.collectMode(),
                outcome.status(),
                String.valueOf(outcome.statusCode()),
                String.valueOf(outcome.itemCount()),
                String.valueOf(outcome.latencyMillis()),
                oneLine(outcome.fieldCoverageJson()),
                outcome.reasonCode(),
                oneLine(outcome.message())
        )));
    }

    private String propertyOrEnvironment(String propertyKey, String environmentKey, String fallback) {
        String value = System.getProperty(propertyKey, "");
        if (value.isBlank()) {
            value = System.getenv(environmentKey);
        }
        return value == null || value.isBlank() ? fallback : value.strip();
    }

    private int parseInt(String value) {
        try {
            return Integer.parseInt(JsonPayloads.text(value));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private long elapsedMillis(long startedNanos) {
        return Math.max(0L, (System.nanoTime() - startedNanos) / 1_000_000L);
    }

    private String oneLine(String value) {
        return JsonPayloads.text(value)
                .replace('\n', ' ')
                .replace('\r', ' ')
                .replace('\t', ' ')
                .replace('|', '/');
    }

    private record ProbeOutcome(
            String schemaVersion,
            long channelId,
            String platformKey,
            String channelKey,
            String channelName,
            String collectMode,
            String adapterCode,
            String sourceUrl,
            String status,
            String reasonCode,
            int statusCode,
            int itemCount,
            long latencyMillis,
            String errorCode,
            String message,
            String fieldCoverageJson,
            String adapterVersion,
            String configVersion,
            String validationEnvironment,
            String startedAt,
            String completedAt
    ) {
    }
}
